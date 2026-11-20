package pixelarena.client;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.EventType;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 대전 화면: 내가 항상 아래쪽에 보이는 탑다운 화면 하나.
// 서버 상태(월드 좌표)를 받아 그리기만 한다. 슬롯 1은 전장을 180도 돌려서 본다.
// 매 프레임 키 상태를 서버로 보낸다(바뀌었을 때, 그리고 0.1초마다 한 번).
final class BattleScreen extends JPanel {
    // 화면 명세(임시): 384×720 게임 px 캔버스 = 전장 384×624(벽 포함) + HUD 96. 화면에 맞게 확대해서 띄운다(pixelScale).
    static final int VIEW_W = 384;
    static final int VIEW_H = 720;
    static final int HUD_HEIGHT = 96;
    static final int ARENA_H = VIEW_H - HUD_HEIGHT;
    static final int WALL_X = (VIEW_W - Game.FIELD_WIDTH) / 2;  // 24
    static final int WALL_Y = (ARENA_H - Game.FIELD_HEIGHT) / 2; // 24
    private BufferedImage canvas;
    private BufferedImage background;
    private BufferedImage upscaled; // 소수배 확대용 중간 이미지
    private static final long FLASH_NANOS = 350_000_000L;

    private record Flash(double x, double y, boolean big, boolean onMe, long start) {
    }

    // 캐릭터 동작 상태(슬롯별). 이동은 화면 위치 변화로, 공격·피격·쓰러짐은 서버 이벤트로 정한다.
    private static final class Motion {
        double x = Double.NaN;
        double y;
        long movedAt = Long.MIN_VALUE / 2;
        boolean left;
        String action;   // "attack" / "hit"
        long actionAt;
        boolean down;
        long downAt;
        String syncedAim; // 노바: 공격 동작을 이미 맞춘 조준선
        long hitAt = Long.MIN_VALUE / 2; // 마지막으로 맞은 시각(피격 동작·붉은 번쩍임)
    }

    private static final long WALK_HOLD_MS = 100; // 마지막 이동 후 이만큼은 걷는 동작 유지
    private static final long HIT_FLASH_MS = 180; // 피격 시 붉은 번쩍임 시간, 임시값

    private final ClientMain app;
    private final Timer timer = new Timer(1000 / 60, e -> frame());
    private final List<Flash> flashes = new ArrayList<>();
    private final Motion[] motions = {new Motion(), new Motion()};
    private int lastMask = -1;
    private long lastSentAt;

    BattleScreen(ClientMain app) {
        this.app = app;
        setBackground(Color.BLACK);
        timer.setCoalesce(true);
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "surrender");
        getActionMap().put("surrender", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!timer.isRunning()) {
                    return;
                }
                app.keys.clearHeld();
                int answer = JOptionPane.showConfirmDialog(BattleScreen.this, "기권하면 패배합니다. 나갈까요?",
                        "기권", JOptionPane.YES_NO_OPTION);
                if (answer == JOptionPane.YES_OPTION) {
                    app.send(new Net.Surrender());
                }
            }
        });
    }

    void start() {
        app.keys.clearHeld();
        flashes.clear();
        motions[0] = new Motion();
        motions[1] = new Motion();
        lastMask = -1;
        timer.start();
    }

    void stop() {
        timer.stop();
    }

    private void frame() {
        int mask = app.keys.poll();
        long now = System.nanoTime();
        if (mask != lastMask || now - lastSentAt > 100_000_000L) {
            lastMask = mask;
            lastSentAt = now;
            app.send(new Net.Input(mask));
        }
        repaint();
    }

    // ===== 시점 변환: 그릴 때만 쓴다. 서버 좌표는 바꾸지 않는다. =====

    static double viewX(int mySlot, double worldX) {
        return mySlot == 0 ? worldX : Game.FIELD_WIDTH - worldX;
    }

    static double viewY(int mySlot, double worldY) {
        return mySlot == 0 ? worldY : Game.FIELD_HEIGHT - worldY;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Game.Snapshot snap = app.snapshot;
        int me = app.mySlot;
        if (snap == null) {
            text(g, "서버 상태를 기다리는 중...", getWidth() / 2, getHeight() / 2, Color.LIGHT_GRAY, 16);
            g.dispose();
            return;
        }
        // 1) 전장(벽 포함)을 VIEW_W×ARENA_H 캔버스에 1배로 그린다.
        if (canvas == null) {
            canvas = new BufferedImage(VIEW_W, ARENA_H, BufferedImage.TYPE_INT_ARGB);
            BufferedImage skin = app.image("arenas/default.png"); // 있으면 전장 이미지, 없으면 임시 도트 배경
            background = skin != null ? skin
                    : ArenaArt.render(VIEW_W, ARENA_H, WALL_X, WALL_Y, Game.FIELD_WIDTH, Game.FIELD_HEIGHT);
        }
        tickClock(snap.freezeLeftMs() > 0);
        Graphics2D f = canvas.createGraphics();
        f.drawImage(background, 0, 0, VIEW_W, ARENA_H, null);
        f.translate(WALL_X, WALL_Y); // 이하 월드 좌표 = 활동 영역
        collectFlashes(me);
        int sign = Game.viewSign(me);
        drawEffects(f, snap, me, true); // 바닥: 피격선, 박힌 비도
        for (Game.ProjectileView p : snap.projectiles()) {
            drawProjectile(f, p, viewX(me, p.x()), viewY(me, p.y()), p.vx() * sign, p.vy() * sign, p.ownerSlot() == me);
        }
        // 숨은 상대(류헌 궁극기)는 서버가 보내지 않으므로 목록에 없다.
        for (Game.PlayerView p : snap.players()) {
            drawPlayer(f, p, viewX(me, p.x()), viewY(me, p.y()), p.facingX() * sign, p.facingY() * sign,
                    p.slot() == me);
        }
        drawEffects(f, snap, me, false); // 캐릭터 위: 조준선, 레이저, 타격, 비도
        drawFlashes(f);
        f.dispose();

        // 2) 물리 픽셀 기준으로 확대해서 화면 가운데에 놓는다(Windows 배율 무시).
        AffineTransform t = g.getTransform();
        double dpi = t.getScaleX();
        int physW = (int) Math.floor(getWidth() * dpi);
        int physH = (int) Math.floor(getHeight() * dpi);
        double s = pixelScale(physW, physH);
        int w = (int) Math.round(VIEW_W * s);
        int arenaH = (int) Math.round(ARENA_H * s);
        int px = (physW - w) / 2;
        int py = (physH - (int) Math.round(VIEW_H * s)) / 2;
        Graphics2D p = (Graphics2D) g0.create();
        p.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX(), t.getTranslateY()));
        drawScaled(p, px, py, w, arenaH, s);

        // 3) HUD는 글자가 선명하도록 확대 이미지가 아니라 같은 배율로 직접 그린다.
        Game.PlayerView mine = snap.player(me);
        if (mine != null) {
            p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            p.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            p.translate(px, py + arenaH);
            p.scale(s, s);
            drawHud(p, mine, snap.timeLeftMs(), 0, 0, VIEW_W);
        }
        p.dispose();

        // 4) 궁극기 컷신: 캔버스 전체(384×720) 기준으로 위에 덮어 그린다.
        if (!snap.cutins().isEmpty()) {
            Graphics2D c = (Graphics2D) g0.create();
            c.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX() + px, t.getTranslateY() + py));
            c.scale(s, s);
            c.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            c.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            drawCutins(c, snap, me);
            c.dispose();
        }
        g.dispose();
    }

    // ===== 궁극기 컷신 (임시 연출: 그림이 없으면 캐릭터 색 띠 + 이름) =====
    // 화면 세로 가운데 70%(위아래 15% 제외). 혼자 쓰면 30도 기운 띠, 둘 다 쓰면 위(상대)·아래(나) 반씩.

    // 높이는 화면의 70%(504), 중심은 전장 중앙선(캔버스 y = 312)에 맞춘다 → y 60 ~ 564.
    private static final double CUT_CENTER_Y = WALL_Y + Game.FIELD_HEIGHT / 2.0; // 312
    private static final int CUT_TOP = (int) (CUT_CENTER_Y - VIEW_H * 0.35);    // 60
    private static final int CUT_BOTTOM = (int) (CUT_CENTER_Y + VIEW_H * 0.35); // 564
    private static final double CUT_IN_MS = 220;   // 쓸고 들어오는 시간, 임시값
    private static final double CUT_OUT_MS = 220;  // 빠져나가는 시간, 임시값
    private static final double BAND_THICK = 240;  // 기운 띠 두께, 임시값
    private static final double BAND_PAIR_THICK = 200; // 둘 다 쓸 때 띠 하나의 두께, 임시값
    private static final double CUTIN_FRAME_MS = 120; // 컷신 키프레임 한 장 시간, 마지막 장은 끝까지 유지. 임시값
    private final Map<String, List<BufferedImage>> cutinArt = new java.util.HashMap<>();

    private void drawCutins(Graphics2D g, Game.Snapshot snap, int me) {
        List<Game.CutinView> cuts = snap.cutins();
        double out = Math.max(0, 1 - snap.freezeLeftMs() / CUT_OUT_MS); // 0 → 1: 빠져나감
        g.setColor(new Color(0, 0, 0, (int) (120 * (1 - out))));
        g.fillRect(0, 0, VIEW_W, VIEW_H);
        java.awt.Rectangle area = new java.awt.Rectangle(0, CUT_TOP, VIEW_W, CUT_BOTTOM - CUT_TOP);
        int newest = cuts.get(cuts.size() - 1).ageMs();
        if (cuts.size() == 1) {
            Game.CutinView c = cuts.get(0);
            boolean mine = c.slot() == me;
            // 내 컷신은 왼쪽 아래 → 오른쪽 위로, 상대 컷신은 반대로 기운다.
            double angle = Math.toRadians(mine ? -30 : 30);
            drawCutin(g, c, area, VIEW_W / 2.0, CUT_CENTER_Y, angle, BAND_THICK, mine ? 1 : -1, out);
        } else {
            // 둘 다 쓰면 나란히 기운 띠 두 개: 위(상대) · 아래(나). 띠 사이를 비스듬한 흰 선으로 가른다.
            double angle = Math.toRadians(-30);
            double offset = (BAND_PAIR_THICK + 6) / 2 / Math.cos(Math.toRadians(30)); // 띠 중심 사이 세로 거리의 절반
            for (Game.CutinView c : cuts.subList(cuts.size() - 2, cuts.size())) {
                boolean mine = c.slot() == me;
                double cy = CUT_CENTER_Y + (mine ? offset : -offset);
                drawCutin(g, c, area, VIEW_W / 2.0, cy, angle, BAND_PAIR_THICK, mine ? 1 : -1, out);
            }
            Graphics2D d = (Graphics2D) g.create();
            d.clip(area);
            d.translate(VIEW_W / 2.0, CUT_CENTER_Y);
            d.rotate(angle);
            d.setColor(new Color(255, 255, 255, (int) (255 * (1 - out))));
            d.fillRect(-500, -2, 1000, 4);
            d.dispose();
        }
        if (newest < CUT_IN_MS) { // 새 컷신이 뜰 때 번쩍
            g.setColor(new Color(255, 255, 255, (int) (160 * (1 - newest / CUT_IN_MS))));
            g.fill(area);
        }
    }

    // 컷신 하나: (cx, cy) 중심, angle 만큼 기운 두께 thick 의 띠를 clip 안에 그린다. side = 들어오는 방향(+1 왼쪽에서).
    private void drawCutin(Graphics2D g0, Game.CutinView c, java.awt.Rectangle clip, double cx, double cy,
                           double angle, double thick, int side, double out) {
        double in = Math.min(1, c.ageMs() / CUT_IN_MS);
        double ease = 1 - Math.pow(1 - in, 3);
        double slide = (1 - ease) * -side * 520 + out * side * 520; // 띠 방향으로 쓸고 들어와서 반대쪽으로 빠진다
        Graphics2D g = (Graphics2D) g0.create();
        g.clip(clip);
        g.translate(cx, cy);
        g.rotate(angle);
        g.translate(slide, 0);
        double len = 1000;
        java.awt.geom.Rectangle2D band = new java.awt.geom.Rectangle2D.Double(-len / 2, -thick / 2, len, thick);
        g.clip(band);
        Color base = cutinColor(c.characterId(), side > 0);
        // 배경: 캐릭터 색 그라데이션
        g.setPaint(new GradientPaint(0, (float) (-thick / 2), base.darker().darker(), 0, (float) (thick / 2),
                base));
        g.fill(band);
        // 집중선: 띠 방향으로 흐르는 가는 줄
        g.setStroke(new BasicStroke(2f));
        java.util.Random rnd = new java.util.Random(c.slot() * 31L + 7);
        for (int i = 0; i < 26; i++) {
            double ly = -thick / 2 + rnd.nextDouble() * thick;
            double speed = 0.6 + rnd.nextDouble();
            double lx = ((rnd.nextDouble() * len + c.ageMs() * speed * side) % len + len) % len - len / 2;
            g.setColor(new Color(255, 255, 255, 40 + rnd.nextInt(80)));
            g.draw(new java.awt.geom.Line2D.Double(lx, ly, lx + 60 + rnd.nextInt(80), ly));
        }
        // 일러스트(있으면): 키프레임을 차례로 보여 주고 마지막 장에서 멈춘다.
        // 얼굴(가로 50%, 세로 420/1080)이 띠 가운데 조금 위에 오도록, 띠 두께에 맞춰 줄인다.
        List<BufferedImage> frames = cutinArt(c.characterId());
        GameData.Character ch = app.data.character(c.characterId());
        if (!frames.isEmpty()) {
            BufferedImage art = frames.get(Math.min(frames.size() - 1, (int) (c.ageMs() / CUTIN_FRAME_MS)));
            double scale = thick * 1.45 / art.getHeight();
            int w = (int) (art.getWidth() * scale);
            int h = (int) (art.getHeight() * scale);
            g.drawImage(art, -w / 2, (int) (-h * 420.0 / 1080 - thick * 0.05), w, h, null);
        } else if (ch != null) { // 임시: 이름 + 궁극기 이름
            g.setColor(new Color(255, 255, 255, 230));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.min(44, thick * 0.2)));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(ch.name(), (float) (-fm.stringWidth(ch.name()) / 2.0), (float) (-thick * 0.04));
            String ult = app.data.skill(ch.ultimateId()).name();
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.min(20, thick * 0.09)));
            fm = g.getFontMetrics();
            g.drawString(ult, (float) (-fm.stringWidth(ult) / 2.0), (float) (thick * 0.18));
        }
        // 띠 가장자리
        g.setColor(Color.WHITE);
        g.fillRect((int) (-len / 2), (int) (-thick / 2), (int) len, 3);
        g.fillRect((int) (-len / 2), (int) (thick / 2) - 3, (int) len, 3);
        g.dispose();
    }

    private static Color cutinColor(String characterId, boolean mine) {
        return switch (characterId) {
            case "nova" -> new Color(120, 70, 230);
            case "ryuheon" -> new Color(190, 25, 45);
            default -> mine ? Ui.MINE : Ui.ENEMY;
        };
    }

    // 컷신 그림(assets/ui/cutin/). 찾는 순서:
    //  1) <id>_1.png, <id>_2.png ... (키프레임 한 장씩, 16:9)
    //  2) <id>_sheet.png (2×2 격자, 왼쪽 위 → 오른쪽 위 → 왼쪽 아래 → 오른쪽 아래)
    //  3) <id>.png (한 장)
    // 배경이 순수 초록(#00FF00)이면 투명으로 바꾼다. 없으면 빈 목록.
    private List<BufferedImage> cutinArt(String characterId) {
        return cutinArt.computeIfAbsent(characterId, id -> {
            List<BufferedImage> frames = new ArrayList<>();
            for (int i = 1; app.image("ui/cutin/" + id + "_" + i + ".png") != null; i++) {
                frames.add(keyGreen(app.image("ui/cutin/" + id + "_" + i + ".png")));
            }
            BufferedImage sheet = frames.isEmpty() ? app.image("ui/cutin/" + id + "_sheet.png") : null;
            if (sheet != null) {
                int w = sheet.getWidth() / 2;
                int h = sheet.getHeight() / 2;
                for (int i = 0; i < 4; i++) {
                    frames.add(keyGreen(sheet.getSubimage(i % 2 * w, i / 2 * h, w, h)));
                }
            }
            BufferedImage single = frames.isEmpty() ? app.image("ui/cutin/" + id + ".png") : null;
            if (single != null) {
                frames.add(keyGreen(single));
            }
            return frames;
        });
    }

    private static BufferedImage keyGreen(BufferedImage src) {
        if (src.getRGB(0, 0) >>> 24 < 255) {
            return src; // 이미 투명 배경이면 그대로(옷의 초록이 지워지지 않게)
        }
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                int argb = src.getRGB(x, y);
                int r = argb >> 16 & 255;
                int gr = argb >> 8 & 255;
                int b = argb & 255;
                out.setRGB(x, y, gr > 200 && r < 90 && b < 90 ? 0 : argb);
            }
        }
        return out;
    }

    // 정수배면 nearest 그대로. 소수배면 '선명한 확대': nearest로 한 단계 위 정수배까지 키운 뒤 부드럽게 줄인다.
    // (도트 경계만 1px 정도 섞이고, 픽셀 굵기가 들쭉날쭉해지지 않는다.)
    private void drawScaled(Graphics2D p, int x, int y, int w, int h, double s) {
        int m = (int) Math.ceil(s - 1e-9);
        if (Math.abs(s - m) < 1e-9) {
            p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            p.drawImage(canvas, x, y, w, h, null);
            return;
        }
        if (upscaled == null || upscaled.getWidth() != VIEW_W * m) {
            upscaled = new BufferedImage(VIEW_W * m, ARENA_H * m, BufferedImage.TYPE_INT_ARGB);
        }
        Graphics2D u = upscaled.createGraphics();
        u.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        u.drawImage(canvas, 0, 0, upscaled.getWidth(), upscaled.getHeight(), null);
        u.dispose();
        p.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        p.drawImage(upscaled, x, y, w, h, null);
    }

    // 캔버스 VIEW_W×VIEW_H를 물리 픽셀 영역에 맞추는 배율.
    // 정수배로 화면의 90% 이상을 채우면 정수배(가장 선명), 아니면 꽉 차는 소수배. 1배보다 작아지면 작은 소수배 그대로.
    static double pixelScale(int physW, int physH) {
        double fit = Math.min(physW / (double) VIEW_W, physH / (double) VIEW_H);
        int k = (int) Math.floor(fit);
        return k >= 1 && k / fit >= 0.9 ? k : fit;
    }

    // 창 크기: 사용 가능한 화면(작업표시줄 제외)에 맞춘 배율로 캔버스를 띄우는 크기.
    static java.awt.Dimension preferredWindowContent(java.awt.GraphicsConfiguration gc) {
        double dpi = gc.getDefaultTransform().getScaleX();
        java.awt.Rectangle usable = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        double s = pixelScale((int) (usable.width * dpi), (int) ((usable.height - 40) * dpi)); // 40: 제목 표시줄
        return new java.awt.Dimension((int) Math.ceil(VIEW_W * s / dpi), (int) Math.ceil(VIEW_H * s / dpi));
    }

    private void drawPlayer(Graphics2D g, Game.PlayerView p, double x, double y, double fx, double fy, boolean mine) {
        GameData.Character ch = app.data.character(p.characterId());
        int hw = Game.BODY_HALF_W;
        int hh = Game.BODY_HALF_H;
        double r = hh;
        // 내 캐릭터는 뒷모습, 상대는 정면. 동작(대기·이동·공격·피격·쓰러짐)은 시트에서 고른다.
        // 판정: 몸통 사각형 24×38(위치 = 사각형 중심), 발밑 = 사각형 아래 변.
        Sprites sprites = ch != null ? app.sprites(ch.id()) : null;
        Color color = mine ? Ui.MINE : Ui.ENEMY;
        if (sprites != null) {
            BufferedImage img = pose(sprites, p.slot(), x, y, mine);
            int left = (int) Math.round(x - Sprites.CELL / 2.0);
            int top = (int) Math.round(y + hh - Sprites.FOOT_Y); // 칸의 발바닥 y = 60, 그림자는 그림에 들어 있다
            Composite saved = g.getComposite();
            if (p.hidden()) { // 류헌 궁극기: 내 화면에서만 반투명하게 보인다
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.4f));
            }
            g.drawImage(img, left, top, null);
            long sinceHit = nowMs() - motions[p.slot()].hitAt;
            if (sinceHit < HIT_FLASH_MS) { // 피격: 캐릭터가 붉게 번쩍인다
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,
                        0.75f * (1 - sinceHit / (float) HIT_FLASH_MS)));
                g.drawImage(silhouette(img), left, top, null);
            }
            if (p.empowered()) { // 노바 궁극기 오라: 4열 8행 / 5열 8행 번갈아, 캐릭터 위에 반투명하게
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f)); // 임시값
                g.drawImage(sprites.spec(nowMs() / 120 % 2 == 0 ? 4 : 5, 8), left, top, null);
            }
            g.setComposite(saved);
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 150)); // 판정 사각형(확인용)
            g.drawRect((int) Math.round(x - hw), (int) Math.round(y - hh), hw * 2 - 1, hh * 2 - 1);
            r = 50 - hh; // 이름·체력바를 머리 위로 (64칸 캐릭터 키 50)
        } else {
            // 그림이 없으면 판정 사각형을 그대로 그린다.
            g.setColor(color);
            g.fillRect((int) Math.round(x - hw), (int) Math.round(y - hh), hw * 2, hh * 2);
            g.setColor(Color.WHITE);
            g.drawRect((int) Math.round(x - hw), (int) Math.round(y - hh), hw * 2 - 1, hh * 2 - 1);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine((int) x, (int) y, (int) (x + fx * (r + 10)), (int) (y + fy * (r + 10)));
            g.setStroke(new BasicStroke(1f));
        }
        text(g, app.names.get(p.slot()), (int) x, (int) (y - r - 9), Color.WHITE, 11);
        if (!mine) { // 상대 체력은 머리 위, 내 체력은 HUD
            int bw = (int) (r * 2.6);
            int bx = (int) (x - bw / 2.0);
            int by = (int) (y - r - 6);
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRect(bx, by, bw, 3);
            g.setColor(Ui.ENEMY);
            g.fillRect(bx, by, (int) (bw * hpRatio(p)), 3);
        }
    }

    // 이번 프레임에 그릴 동작. 우선순위: 쓰러짐 > 피격 > 이동 > 공격 > 대기.
    // 기본 공격이 자동으로 자주 나가서, 공격을 이동보다 앞에 두면 걷는 동작이 거의 안 보인다.
    private BufferedImage pose(Sprites sprites, int slot, double x, double y, boolean mine) {
        Motion m = motions[slot];
        long now = nowMs();
        if (!Double.isNaN(m.x) && (Math.abs(x - m.x) > 0.01 || Math.abs(y - m.y) > 0.01)) {
            m.movedAt = now;
            if (Math.abs(x - m.x) > 0.01) {
                m.left = x < m.x; // 화면 기준 왼쪽/오른쪽
            }
        }
        m.x = x;
        m.y = y;
        String face = mine ? "back_" : "front_";
        if (m.down) {
            return sprites.frame(face + "down", now - m.downAt, false);
        }
        if (now - m.hitAt < sprites.length(face + "hit")) {
            return sprites.frame(face + "hit", now - m.hitAt, false);
        }
        if (now - m.movedAt < WALK_HOLD_MS) {
            return sprites.frame(face + (m.left ? "walk_left" : "walk_right"), now, true);
        }
        if (m.action != null && now - m.actionAt < sprites.length(face + m.action)) {
            return sprites.frame(face + m.action, now - m.actionAt, false);
        }
        return sprites.frame(face + "idle", now, true);
    }

    // 동작·이펙트용 시계. 궁극기 정지 중에는 흐르지 않는다.
    private long animClock;
    private long lastRealMs = -1;

    private void tickClock(boolean frozen) {
        long real = System.nanoTime() / 1_000_000L;
        if (lastRealMs >= 0 && !frozen) {
            animClock += real - lastRealMs;
        }
        lastRealMs = real;
    }

    private long nowMs() {
        return animClock;
    }

    // ===== 노바·류헌 기술 표시 (칸 위치는 명세 5.1의 N열 M행) =====

    // 노바 시트 공격 동작 발사 프레임(6번째 칸)의 총구 반짝임 위치(칸 안 좌표). 뒷모습 2행, 정면 5행.
    private static final int[] NOVA_MUZZLE_BACK = {45, 9};
    private static final int[] NOVA_MUZZLE_FRONT = {51, 49};

    private void drawEffects(Graphics2D g, Game.Snapshot snap, int me, boolean ground) {
        Sprites nova = app.sprites("nova");
        Sprites ryuheon = app.sprites("ryuheon");
        for (Game.EffectView e : snap.effects()) {
            EffectKind k = e.kind();
            boolean onGround = k == EffectKind.RYUHEON_LINE || k == EffectKind.RYUHEON_STUCK;
            if (onGround != ground) {
                continue;
            }
            double x = viewX(me, e.x());
            double y = viewY(me, e.y());
            double x2 = viewX(me, e.x2());
            double y2 = viewY(me, e.y2());
            float t = e.progress();
            Color team = team(e.ownerSlot(), me); // 내 것 파랑 / 상대 것 빨강 테두리
            switch (k) {
                case NOVA_AIM -> {
                    // 조준선은 캐릭터 위에. 격발이 가까울수록 진해진다.
                    drawCell(g, fx(nova, 1, 7, team), x, y, e.size() * 2.4, 0, 0, 0.6f + 0.4f * t, team);
                    syncNovaShot(e, me, t);
                }
                case NOVA_LASER -> { // 레이저는 공격 동작 발사 프레임의 총구 반짝임 자리에서 나간다
                    Game.PlayerView owner = snap.player(e.ownerSlot());
                    if (owner != null) {
                        boolean mine = owner.slot() == me;
                        double left = viewX(me, owner.x()) - Sprites.CELL / 2.0;
                        double top = viewY(me, owner.y()) + Game.BODY_HALF_H - Sprites.FOOT_Y;
                        x = left + (mine ? NOVA_MUZZLE_BACK[0] : NOVA_MUZZLE_FRONT[0]);
                        y = top + (mine ? NOVA_MUZZLE_BACK[1] : NOVA_MUZZLE_FRONT[1]);
                    }
                    drawBeam(g, fx(nova, 5, 7, team), x, y, x2, y2, 1 - t * t);
                }
                case NOVA_BLAST -> drawCell(g, fx(nova, 8, 7, team), x, y, e.size() * 2.6, 0, 0, 1 - t * 0.7f, team);
                case NOVA_BLAST_EMPOWERED ->
                        drawCell(g, fx(nova, 10, 7, team), x, y, e.size() * 2.6, 0, 0, 1 - t * 0.7f, team);
                case RYUHEON_DAGGER -> drawDagger(g, ryuheon, x, y, x2 - x, y2 - y, team);
                case RYUHEON_STUCK ->
                        drawCell(g, fx(ryuheon, 6, 7, team), x, y, Sprites.CELL, x2 - x, y2 - y, 1, team);
                case RYUHEON_LINE -> drawLine(g, x, y, x2, y2, e.size(), 0.35f + 0.45f * t, team);
                case RYUHEON_RETURN -> drawDagger(g, ryuheon, x, y, x2 - x, y2 - y, team); // 갈 때와 같은 모습으로
                case RYUHEON_HIT -> drawCell(g, fx(ryuheon, 9 + Math.min(3, (int) (t * 4)), 8, team), x, y, 48, 0, 0,
                        1, team);
                case RYUHEON_SLASH -> drawCell(g, fx(ryuheon, 5 + Math.min(3, (int) (t * 4)), 8, team), x, y,
                        Sprites.CELL, x2 - x, y2 - y, 1, team);
                case RYUHEON_STRIKE -> drawStrike(g, ryuheon, e, x, y, t, team);
            }
        }
    }

    // 류헌 비도: 9행 1~6열(초록 독 빛·꼬리가 그려진 비도, 반복) + 옅은 잔상. 칸 위쪽(칼끝)이 진행 방향.
    private void drawDagger(Graphics2D g, Sprites ryuheon, double x, double y, double dx, double dy, Color team) {
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return;
        }
        double ux = dx / len;
        double uy = dy / len;
        BufferedImage img = cell(ryuheon, 1 + (int) (nowMs() / 60 % 6), 9);
        drawCell(g, img, x - ux * 14, y - uy * 14, Sprites.CELL, dx, dy, 0.12f, team);
        drawCell(g, img, x - ux * 7, y - uy * 7, Sprites.CELL, dx, dy, 0.25f, team);
        drawCell(g, outlined(img, team), x, y, Sprites.CELL, dx, dy, 1, team);
    }

    // 류헌 궁극기 칸 하나(행 × 3 + 열). 칸마다 그림·방향·반전을 다르게 한다.
    // 수리검(1·3·8번, 12행 1~4열): 오래 남아 1.5바퀴 돌며 가른다.
    // 단검(0·4·6번, 11행 1~6열): 바닥에 꽂힌다. 베기(2·5·7번, 10행 1~6열): 초승달 베기.
    private void drawStrike(Graphics2D g, Sprites ryuheon, Game.EffectView e, double x, double y, float t,
                            Color team) {
        int col = Math.max(0, Math.min(2, (int) (e.x() / (Game.FIELD_WIDTH / 3.0))));
        int row = Math.max(0, Math.min(2, (int) ((e.y() % (Game.FIELD_HEIGHT / 2.0)) / (Game.FIELD_HEIGHT / 6.0))));
        int cell = row * 3 + col;
        int frame = Math.min(5, (int) (t * 6));
        double angle = 0;
        boolean flipX = cell % 2 == 1;
        boolean flipY = false;
        BufferedImage img;
        float alpha = 1;
        if (Game.ryuheonStrikeLingers(cell)) {
            img = fx(ryuheon, 1 + (int) (nowMs() / 60 % 4), 12, team);
            angle = Math.toRadians(cell * 30) + t * Math.PI * 2 * 1.5;
            alpha = t < 0.75f ? 1 : (1 - t) / 0.25f;
        } else if (cell == 0 || cell == 4 || cell == 6) {
            img = fx(ryuheon, 1 + frame, 11, team); // 바닥에 꽂히는 그림이라 돌리지 않고 좌우만 바꾼다
        } else {
            img = fx(ryuheon, 1 + frame, 10, team);
            angle = Math.toRadians((cell * 3 % 4) * 90);
            flipY = cell % 3 == 0;
        }
        double size = e.size() * 2.4;
        if (img == null) {
            drawCell(g, null, x, y, size, 0, 0, alpha, team);
            return;
        }
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        AffineTransform tr = g.getTransform();
        g.translate(x, y);
        g.rotate(angle);
        g.scale(flipX ? -1 : 1, flipY ? -1 : 1);
        g.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        g.setTransform(tr);
        g.setComposite(saved);
    }

    // 노바 공격 동작을 격발에 맞춘다: 발사 프레임(총구 반짝)이 레이저·타격이 뜨는 순간과 겹치도록
    // 격발까지 남은 시간이 '동작 시작 → 발사 프레임' 시간과 같아질 때 공격 동작을 시작한다.
    private void syncNovaShot(Game.EffectView aim, int me, float t) {
        Sprites sprites = app.sprites("nova");
        if (sprites == null) {
            return;
        }
        Motion m = motions[aim.ownerSlot()];
        String face = aim.ownerSlot() == me ? "back_" : "front_";
        double lead = sprites.fireLeadMs(face + "attack");
        double remain = (1 - t) * app.data.skill("nova_basic").param("aimDelayMs");
        String key = aim.x() + "," + aim.y();
        if (remain <= lead && !key.equals(m.syncedAim)) {
            m.syncedAim = key;
            m.action = "attack";
            m.actionAt = nowMs() - (long) (lead - remain);
        }
    }

    private static BufferedImage cell(Sprites sprites, int col, int row) {
        return sprites == null ? null : sprites.spec(col, row);
    }

    // ===== 아군/적 표시: 모든 기술 그림에 주인 색 테두리(내 것 파랑, 상대 것 빨강) =====

    private final Map<BufferedImage, BufferedImage[]> outlines = new IdentityHashMap<>();

    // 피격 번쩍임용: 그림 모양 그대로 붉게 칠한 실루엣.
    private final Map<BufferedImage, BufferedImage> silhouettes = new IdentityHashMap<>();

    private BufferedImage silhouette(BufferedImage src) {
        return silhouettes.computeIfAbsent(src, s -> {
            BufferedImage out = new BufferedImage(s.getWidth(), s.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < s.getHeight(); y++) {
                for (int x = 0; x < s.getWidth(); x++) {
                    int a = s.getRGB(x, y) >>> 24;
                    if (a > 0) {
                        out.setRGB(x, y, a << 24 | 0xFF3030);
                    }
                }
            }
            return out;
        });
    }

    private static Color team(int ownerSlot, int me) {
        return ownerSlot == me ? Ui.MINE : Ui.ENEMY;
    }

    private BufferedImage fx(Sprites sprites, int col, int row, Color team) {
        return outlined(cell(sprites, col, row), team);
    }

    // 그림 둘레에 1px 얇은 테두리(티만 나게). 그림 크기는 그대로(칸 여백 안에 그린다).
    private BufferedImage outlined(BufferedImage src, Color team) {
        if (src == null) {
            return null;
        }
        BufferedImage[] pair = outlines.computeIfAbsent(src, k -> new BufferedImage[2]);
        int i = team == Ui.MINE ? 0 : 1;
        if (pair[i] == null) {
            int w = src.getWidth();
            int h = src.getHeight();
            int[] a = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    a[y * w + x] = src.getRGB(x, y) >>> 24;
                }
            }
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            int rgb = team.getRGB() & 0xFFFFFF;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int own = a[y * w + x];
                    int near = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx;
                            int ny = y + dy;
                            if (nx >= 0 && ny >= 0 && nx < w && ny < h && a[ny * w + nx] >= 110) {
                                near = Math.max(near, dx == 0 || dy == 0 ? 2 : 1); // 상하좌우 = 진하게, 대각선 = 옅게
                            }
                        }
                    }
                    if (own < 60 && near > 0) {
                        out.setRGB(x, y, (near == 2 ? 170 : 70) << 24 | rgb);
                    }
                }
            }
            java.awt.Graphics2D g = out.createGraphics();
            g.drawImage(src, 0, 0, null);
            g.dispose();
            pair[i] = out;
        }
        return pair[i];
    }

    // 칸 하나를 (cx, cy) 중심에 size 크기로. 방향이 있으면 칸 위쪽이 그 방향을 향하게 돌린다. 그림이 없으면 원.
    private static void drawCell(Graphics2D g, BufferedImage img, double cx, double cy, double size, double dirX,
                                 double dirY, float alpha, Color fallback) {
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        if (img != null) {
            drawRotated(g, img, cx, cy, size, dirX, dirY);
        } else {
            g.setColor(fallback);
            g.setStroke(new BasicStroke(2f));
            g.draw(new Ellipse2D.Double(cx - size / 4, cy - size / 4, size / 2, size / 2));
            g.setStroke(new BasicStroke(1f));
        }
        g.setComposite(saved);
    }

    // 레이저: 가로로 그려진 칸(5열 7행)을 (x1, y1) → (x2, y2) 방향으로 돌려 길이만큼 늘린다.
    private static void drawBeam(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2,
                                 float alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (len < 1) {
            return;
        }
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        AffineTransform t = g.getTransform();
        g.translate((x1 + x2) / 2, (y1 + y2) / 2);
        g.rotate(Math.atan2(y2 - y1, x2 - x1));
        if (img != null) {
            int h = Sprites.CELL;
            g.drawImage(img, (int) (-len / 2), -h / 2, (int) Math.ceil(len), h, null);
        } else {
            g.setColor(new Color(170, 120, 255));
            g.fillRect((int) (-len / 2), -1, (int) len, 3);
        }
        g.setTransform(t);
        g.setComposite(saved);
    }

    // 류헌 피격선: 폭 width의 붉은 직사각형.
    private static void drawLine(Graphics2D g, double x1, double y1, double x2, double y2, double width, float alpha,
                                 Color team) {
        int a = (int) (255 * Math.max(0, Math.min(1, alpha)));
        int left = (int) Math.round(Math.min(x1, x2) - width / 2);
        int top = (int) Math.round(Math.min(y1, y2));
        int w = (int) Math.round(Math.abs(x2 - x1) + width);
        int h = (int) Math.round(Math.abs(y2 - y1));
        if (h <= 0) {
            return;
        }
        g.setColor(new Color(220, 40, 40, a / 3));
        g.fillRect(left, top, w, h);
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a)); // 테두리 = 주인 색
        g.drawRect(left, top, w - 1, h - 1);
        g.drawRect(left - 1, top, w + 1, h - 1);
        g.setColor(new Color(255, 70, 60, a));
        g.fillRect((int) Math.round((x1 + x2) / 2) - 1, top, 2, h);
    }

    private void drawProjectile(Graphics2D g, Game.ProjectileView p, double x, double y, double vx, double vy,
                                boolean mine) {
        GameData.Skill skill = app.data.findSkill(p.skillId());
        BufferedImage img = skill != null ? app.image(skill.image()) : null;
        double r = p.radius();
        if (img != null) {
            drawRotated(g, outlined(img, mine ? Ui.MINE : Ui.ENEMY), x, y, r * 2.2, vx, vy);
            return;
        }
        g.setColor(mine ? new Color(140, 220, 255) : new Color(255, 170, 80));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    // 이미지 위쪽이 진행 방향을 향하도록 돌려서 그린다.
    private static void drawRotated(Graphics2D g, BufferedImage img, double cx, double cy, double size,
                                    double dirX, double dirY) {
        AffineTransform saved = g.getTransform();
        g.translate(cx, cy);
        if (dirX != 0 || dirY != 0) {
            g.rotate(Math.atan2(dirY, dirX) + Math.PI / 2);
        }
        g.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        g.setTransform(saved);
    }

    // ===== 피격 효과 =====

    private void collectFlashes(int me) {
        long now = System.nanoTime();
        Net.Event e;
        while ((e = app.events.poll()) != null) {
            Motion m = motions[e.slot()];
            if (e.type() == EventType.ABILITY_USED) {
                if (e.abilityId().equals("nova_basic")) {
                    continue; // 노바 기본 공격 동작은 조준선이 생길 때가 아니라 격발 시점에 맞춘다(syncNovaShot)
                }
                m.action = "attack";
                m.actionAt = nowMs();
                continue;
            }
            if (e.type() == EventType.HIT) {
                m.hitAt = nowMs();
            } else if (!m.down) {
                m.down = true;
                m.downAt = nowMs();
            }
            flashes.add(new Flash(viewX(me, e.x()), viewY(me, e.y()), e.type() == EventType.DEFEATED,
                    e.slot() == me, now));
            app.playSound(e.type() == EventType.DEFEATED ? "defeated" : "hit");
        }
        flashes.removeIf(f -> now - f.start() > FLASH_NANOS);
    }

    private void drawFlashes(Graphics2D g) {
        long now = System.nanoTime();
        g.setStroke(new BasicStroke(3f));
        for (Flash f : flashes) {
            double t = (now - f.start()) / (double) FLASH_NANOS;
            double r = (f.big() ? 60 : 24) * (0.4 + t);
            Color base = f.onMe() ? Ui.ENEMY : Color.WHITE; // 내가 맞으면 붉게
            g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (220 * Math.max(0, 1 - t))));
            g.draw(new Ellipse2D.Double(f.x() - r, f.y() - r, r * 2, r * 2));
        }
        g.setStroke(new BasicStroke(1f));
    }

    // ===== HUD: 체력바 + 남은 시간(위) → 스킬 쿨타임(아래) =====

    private void drawHud(Graphics2D g, Game.PlayerView me, int timeLeftMs, int x, int top, int width) {
        g.setColor(new Color(22, 24, 30));
        g.fillRect(x, top, width, HUD_HEIGHT);
        int pad = 10;
        int hpY = top + 10;
        int hpH = 18;
        int timeW = 40;
        int hpW = width - pad * 2 - timeW - 6;
        long leftSec = Math.max(0, (long) Math.ceil(timeLeftMs / 1000.0)); // 궁극기 정지 중에는 줄지 않는다
        text(g, String.format("%d:%02d", leftSec / 60, leftSec % 60), x + width - pad - timeW / 2, hpY + hpH - 3,
                leftSec <= 30 ? new Color(255, 120, 110) : Color.WHITE, 15);
        g.setColor(new Color(60, 20, 20));
        g.fillRoundRect(x + pad, hpY, hpW, hpH, 8, 8);
        g.setColor(new Color(90, 210, 110));
        g.fillRoundRect(x + pad, hpY, (int) (hpW * hpRatio(me)), hpH, 8, 8);
        g.setColor(Color.WHITE);
        g.drawRoundRect(x + pad, hpY, hpW, hpH, 8, 8);
        text(g, "HP " + me.hp() + " / " + me.maxHp(), x + pad + hpW / 2, hpY + hpH - 4, Color.WHITE, 12);

        Ability[] order = {Ability.SKILL_1, Ability.SKILL_2, Ability.SKILL_3, Ability.ULTIMATE, Ability.BASIC};
        int gap = 6;
        int boxY = hpY + hpH + 10;
        int boxH = top + HUD_HEIGHT - boxY - 8;
        int boxW = (width - pad * 2 - gap * (order.length - 1)) / order.length;
        for (int i = 0; i < order.length; i++) {
            drawAbility(g, me, order[i], x + pad + i * (boxW + gap), boxY, boxW, boxH);
        }
    }

    private void drawAbility(Graphics2D g, Game.PlayerView me, Ability a, int x, int y, int w, int h) {
        GameData.Skill skill = app.data.findSkill(me.abilityIds().get(a.ordinal()));
        boolean ult = a == Ability.ULTIMATE;
        g.setColor(ult ? new Color(70, 50, 20) : new Color(40, 44, 56));
        g.fillRoundRect(x, y, w, h, 10, 10);
        BufferedImage icon = skill != null ? app.image(skill.image()) : null;
        if (icon != null) {
            g.drawImage(icon, x + 4, y + 4, w - 8, h - 8, null);
        }
        int left = me.cooldownLeftMs().get(a.ordinal());
        int total = Math.max(1, me.cooldownTotalMs().get(a.ordinal()));
        if (left > 0) {
            g.setColor(new Color(0, 0, 0, 170));
            Graphics2D clip = (Graphics2D) g.create(x, y, w, h);
            clip.fill(new Arc2D.Double(-w * 0.2, -h * 0.2, w * 1.4, h * 1.4, 90, Math.min(1.0, left / (double) total) * 360,
                    Arc2D.PIE));
            clip.dispose();
            text(g, String.format("%.1f", left / 1000.0), x + w / 2, y + h / 2 + 6, Color.WHITE, 15);
        }
        g.setColor(left == 0 ? (ult ? new Color(255, 200, 80) : new Color(140, 220, 255)) : Color.GRAY);
        g.drawRoundRect(x, y, w, h, 10, 10);
        text(g, a.label, x + w / 2, y + 13, Color.WHITE, 11);
        if (skill != null) {
            drawSkillName(g, skill.name(), x + w / 2, y + h - 18, w - 6);
        }
        String key = a.action == null ? "자동" : app.keys.label(a.action);
        text(g, "[" + key + "]", x + w / 2, y + h - 5, new Color(170, 170, 170), 10);
    }

    // 기술 이름을 칸 너비(maxW) 안에 맞춘다. 한 줄로 들어가면 글자를 조금까지만 줄이고,
    // 그래도 넘치면 가운데에 가까운 띄어쓰기에서 두 줄로 나눈다(두 번째 줄 기준선 = baseline).
    private static void drawSkillName(Graphics2D g, String name, int cx, int baseline, int maxW) {
        Color color = new Color(220, 220, 220);
        for (int size = 10; size >= 8; size--) {
            if (width(g, name, size) <= maxW) {
                text(g, name, cx, baseline, color, size);
                return;
            }
        }
        int split = name.indexOf(' ');
        for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i + 1)) {
            if (Math.abs(i - name.length() / 2) < Math.abs(split - name.length() / 2)) {
                split = i;
            }
        }
        if (split < 0) { // 띄어쓰기가 없으면 한 줄로 최대한 줄인다
            text(g, name, cx, baseline, color, fitSize(g, maxW, 10, name));
            return;
        }
        String first = name.substring(0, split);
        String second = name.substring(split + 1);
        int size = fitSize(g, maxW, 9, first, second);
        text(g, first, cx, baseline - size - 1, color, size);
        text(g, second, cx, baseline, color, size);
    }

    // lines 가 모두 maxW 안에 들어가는 가장 큰 글자 크기(start 이하, 최소 6).
    private static int fitSize(Graphics2D g, int maxW, int start, String... lines) {
        for (int size = start; size > 6; size--) {
            boolean fits = true;
            for (String l : lines) {
                fits &= width(g, l, size) <= maxW;
            }
            if (fits) {
                return size;
            }
        }
        return 6;
    }

    private static int width(Graphics2D g, String s, int size) {
        return g.getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, size)).stringWidth(s);
    }

    private static double hpRatio(Game.PlayerView p) {
        return p.maxHp() <= 0 ? 0 : Math.max(0, Math.min(1, p.hp() / (double) p.maxHp()));
    }

    private static void text(Graphics2D g, String s, int cx, int baseline, Color color, int size) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(new Color(0, 0, 0, 160));
        g.drawString(s, cx - fm.stringWidth(s) / 2 + 1, baseline + 1);
        g.setColor(color);
        g.drawString(s, cx - fm.stringWidth(s) / 2, baseline);
    }
}
