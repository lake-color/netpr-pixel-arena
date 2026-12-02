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
    private BufferedImage background;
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
    private final java.util.Set<Integer> thronedSlots = new java.util.HashSet<>();

    // 경기 종료 연출: 결과를 받아도 바로 넘어가지 않고 마지막 화면을 잠시 보여 준 뒤 어둡게 사라진다.
    // 쓰러짐(체력 0)이면 쓰러지는 동작을 볼 수 있게 더 길게. 임시값.
    static final long KO_HOLD_MS = 3500;
    static final long END_HOLD_MS = 1000; // 시간 종료·기권·연결 끊김
    static final long END_FADE_MS = 800;
    private Runnable onEnded;   // null 이 아니면 종료 연출 중
    private long endingAt;      // System.nanoTime()
    private long endHoldMs;

    BattleScreen(ClientMain app) {
        this.app = app;
        setBackground(Color.BLACK);
        timer.setCoalesce(true);
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "surrender");
        getActionMap().put("surrender", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!timer.isRunning() || onEnded != null) {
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
        onEnded = null;
        java.util.Arrays.fill(seenCharacters, null); // 이번 대전 캐릭터를 다시 확인해 컷신 그림을 준비한다
        timer.start();
    }

    void stop() {
        onEnded = null;
        timer.stop();
    }

    // 경기가 끝났다: 입력은 더 보내지 않고, 잠시 보여 준 뒤 페이드아웃하고 then 을 부른다(화면 스레드).
    void finish(boolean knockedOut, Runnable then) {
        app.keys.clearHeld();
        endingAt = System.nanoTime();
        endHoldMs = knockedOut ? KO_HOLD_MS : END_HOLD_MS;
        onEnded = then;
        if (!timer.isRunning()) {
            timer.start();
        }
    }

    private long endingMs() {
        return (System.nanoTime() - endingAt) / 1_000_000;
    }

    private void frame() {
        if (onEnded != null) {
            if (endingMs() >= endHoldMs + END_FADE_MS) {
                Runnable then = onEnded;
                stop();
                then.run();
                return;
            }
            repaint();
            return;
        }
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
        if (background == null) {
            BufferedImage skin = app.image("arenas/default.png"); // 있으면 전장 이미지, 없으면 임시 도트 배경
            background = skin != null ? skin
                    : ArenaArt.render(VIEW_W, ARENA_H, WALL_X, WALL_Y, Game.FIELD_WIDTH, Game.FIELD_HEIGHT);
        }
        tickClock(snap.freezeLeftMs() > 0);
        // 물리 픽셀 기준 배율과 위치(Windows 배율 무시).
        AffineTransform t = g.getTransform();
        double dpi = t.getScaleX();
        int physW = (int) Math.floor(getWidth() * dpi);
        int physH = (int) Math.floor(getHeight() * dpi);
        double s = pixelScale(physW, physH);
        int w = (int) Math.round(VIEW_W * s);
        int arenaH = (int) Math.round(ARENA_H * s);
        int px = (physW - w) / 2;
        int py = (physH - (int) Math.round(VIEW_H * s)) / 2;
        prepareCutins(snap, me, s); // 컷신 그림은 미리 백그라운드에서 준비(새 캐릭터·새 배율일 때만)
        // 1) 전장: 1배 캔버스를 키우면(소수배) 흐려지므로, 화면 배율 그대로 직접 그린다.
        //    그림은 nearest(도트 유지), 선·면은 화면 픽셀 단위로 그려져 선명하다.
        Graphics2D f = (Graphics2D) g0.create();
        f.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX() + px, t.getTranslateY() + py));
        f.scale(s, s);
        f.clipRect(0, 0, VIEW_W, ARENA_H);
        f.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        f.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        f.drawImage(background, 0, 0, VIEW_W, ARENA_H, null);
        f.translate(WALL_X, WALL_Y); // 이하 월드 좌표 = 활동 영역
        collectFlashes(me);
        int sign = Game.viewSign(me);
        drawEffects(f, snap, me, true); // 바닥: 피격선, 박힌 비도
        for (Game.ProjectileView p : snap.projectiles()) {
            drawProjectile(f, p, viewX(me, p.x()), viewY(me, p.y()), p.vx() * sign, p.vy() * sign, p.ownerSlot() == me);
        }
        // 숨은 상대(류헌 궁극기)는 서버가 보내지 않으므로 목록에 없다.
        thronedSlots.clear(); // 페르세포네 궁극기: 왕좌에 앉은 캐릭터는 8행 6열 그림으로
        for (Game.EffectView e : snap.effects()) {
            if (e.kind() == EffectKind.PERSEPHONE_THRONE) {
                thronedSlots.add(e.ownerSlot());
            }
        }
        for (Game.PlayerView p : snap.players()) {
            drawPlayer(f, p, viewX(me, p.x()), viewY(me, p.y()), p.facingX() * sign, p.facingY() * sign,
                    p.slot() == me);
        }
        drawEffects(f, snap, me, false); // 캐릭터 위: 조준선, 레이저, 타격, 비도
        drawFlashes(f);
        f.dispose();

        Graphics2D p = (Graphics2D) g0.create();
        p.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX(), t.getTranslateY()));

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
            drawCutins(c, snap, me);
            c.dispose();
        }
        if (onEnded != null) { // 종료 연출: 잠시 뒤 화면 전체가 어두워진다
            double fade = Math.max(0, Math.min(1, (endingMs() - endHoldMs) / (double) END_FADE_MS));
            if (fade > 0) {
                g.setColor(new Color(0, 0, 0, (int) Math.round(255 * fade)));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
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
    private static final int ANGLE = 30; // 띠 기울기(도). 혼자: 내 것 -30, 상대 +30 / 둘 다: 둘 다 -30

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
            drawCutin(g, c, area, VIEW_W / 2.0, CUT_CENTER_Y, mine ? -ANGLE : ANGLE, BAND_THICK, mine ? 1 : -1, out);
        } else {
            // 둘 다 쓰면 나란히 기운 띠 두 개: 위(상대) · 아래(나). 띠 사이를 비스듬한 흰 선으로 가른다.
            double offset = (BAND_PAIR_THICK + 6) / 2 / Math.cos(Math.toRadians(ANGLE)); // 띠 중심 사이 세로 거리의 절반
            for (Game.CutinView c : cuts.subList(cuts.size() - 2, cuts.size())) {
                boolean mine = c.slot() == me;
                double cy = CUT_CENTER_Y + (mine ? offset : -offset);
                drawCutin(g, c, area, VIEW_W / 2.0, cy, -ANGLE, BAND_PAIR_THICK, mine ? 1 : -1, out);
            }
            Graphics2D d = (Graphics2D) g.create();
            d.clip(area);
            d.translate(VIEW_W / 2.0, CUT_CENTER_Y);
            d.rotate(Math.toRadians(-ANGLE));
            d.setColor(new Color(255, 255, 255, (int) (255 * (1 - out))));
            d.fillRect(-500, -2, 1000, 4);
            d.dispose();
        }
        if (newest < CUT_IN_MS) { // 새 컷신이 뜰 때 번쩍
            g.setColor(new Color(255, 255, 255, (int) (160 * (1 - newest / CUT_IN_MS))));
            g.fill(area);
        }
    }

    // 컷신 하나: (cx, cy) 중심, angleDeg 만큼 기운 두께 thick 의 띠를 clip 안에 그린다. side = 들어오는 방향(+1 왼쪽에서).
    private void drawCutin(Graphics2D g0, Game.CutinView c, java.awt.Rectangle clip, double cx, double cy,
                           int angleDeg, double thick, int side, double out) {
        double in = Math.min(1, c.ageMs() / CUT_IN_MS);
        double ease = 1 - Math.pow(1 - in, 3);
        double slide = (1 - ease) * -side * 520 + out * side * 520; // 띠 방향으로 쓸고 들어와서 반대쪽으로 빠진다
        Graphics2D g = (Graphics2D) g0.create();
        g.clip(clip);
        g.translate(cx, cy);
        g.rotate(Math.toRadians(angleDeg));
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
        // 일러스트: 키프레임을 차례로 보여 주고 마지막 장에서 멈춘다. 미리 기울여 그려 둔 그림을 회전 없이 찍기만 한다.
        // 아직 준비 중이면(대전 시작 직후 잠깐) 그림 없이 띠만 그린다.
        List<BufferedImage> frames = cutinArt.get(c.characterId());
        GameData.Character ch = app.data.character(c.characterId());
        if (frames != null && !frames.isEmpty()) {
            int idx = Math.min(frames.size() - 1, (int) (c.ageMs() / CUTIN_FRAME_MS));
            Baked b = baked.get(bakedKey(c.characterId(), idx, thick, angleDeg));
            if (b != null) {
                AffineTransform m = g.getTransform();
                java.awt.geom.Point2D o = m.transform(new java.awt.geom.Point2D.Double(0, 0), null); // 띠 중심(장치 픽셀)
                double dev = Math.hypot(m.getScaleX(), m.getShearY());
                Graphics2D d = (Graphics2D) g0.create();
                d.clip(clip); // 클립은 장치 좌표로 남으므로 아래에서 변환을 바꿔도 유지된다
                if (Math.abs(b.dev() - dev) < 1e-6) {
                    // 정수 픽셀 위치로 그대로 복사(보간 없음)
                    d.setTransform(AffineTransform.getTranslateInstance(
                            Math.round(o.getX() - b.anchorX()), Math.round(o.getY() - b.anchorY())));
                    d.drawImage(b.img(), 0, 0, null);
                } else { // 창 크기가 바뀌어 다시 준비하는 동안만: 이전 배율 그림을 늘려서 쓴다
                    d.setTransform(AffineTransform.getTranslateInstance(o.getX(), o.getY()));
                    d.scale(dev / b.dev(), dev / b.dev());
                    d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    d.drawImage(b.img(), AffineTransform.getTranslateInstance(-b.anchorX(), -b.anchorY()), null);
                }
                d.dispose();
            }
        } else if (frames != null && ch != null) { // 그림 파일이 없음 → 임시: 이름 + 궁극기 이름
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
            case "persephone" -> new Color(110, 10, 35);
            case "oscar_crucia" -> new Color(90, 50, 190);
            case "nazar" -> new Color(30, 110, 60);
            default -> mine ? Ui.MINE : Ui.ENEMY;
        };
    }

    // ===== 컷신 그림 미리 준비 =====
    // 원본(1920×1080 여러 장)을 컷신 순간에 읽고 줄이고 기울여 그리면 화면이 멈추고 끊긴다.
    // 그래서 대전 화면에 처음 보이는 캐릭터나 새 화면 배율이 생기면, 백그라운드 스레드가
    //  1) 그림을 읽어 초록 배경을 빼고  2) 띠 두께·각도마다 화면 픽셀 크기로 줄여 미리 기울여 그려 둔다.
    // 그리는 쪽은 준비된 그림(baked)을 복사만 한다.

    // img 안에서 띠 중심이 놓이는 위치(anchor), 준비한 화면 배율(dev).
    private record Baked(BufferedImage img, double anchorX, double anchorY, double dev) {
    }

    private final Map<String, List<BufferedImage>> cutinArt = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Baked> baked = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ExecutorService cutinLoader =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "cutin-loader");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
    private final String[] seenCharacters = new String[2]; // 이번 대전에서 슬롯별로 본 캐릭터
    private volatile double preparedDev;                   // 가장 최근에 준비를 맡긴 화면 배율

    private static String bakedKey(String characterId, int frame, double thick, int angleDeg) {
        return characterId + "|" + frame + "|" + (int) thick + "|" + angleDeg;
    }

    // 화면 스레드에서 매 프레임 부른다. 새 캐릭터·새 배율이 생겼을 때만 백그라운드에 준비를 맡긴다.
    private void prepareCutins(Game.Snapshot snap, int me, double dev) {
        boolean changed = dev != preparedDev;
        for (Game.PlayerView p : snap.players()) {
            if (p.slot() >= 0 && p.slot() < 2 && !p.characterId().equals(seenCharacters[p.slot()])) {
                seenCharacters[p.slot()] = p.characterId();
                changed = true;
            }
        }
        if (!changed) {
            return;
        }
        preparedDev = dev;
        String[] chars = seenCharacters.clone();
        cutinLoader.submit(() -> {
            try {
                bakeCutins(chars, me, dev);
            } catch (Throwable e) { // 준비 실패는 그림 없이 띠만 그리는 것으로 끝낸다
                e.printStackTrace();
            }
        });
    }

    // 백그라운드 스레드. 슬롯마다 쓰일 수 있는 두 가지(혼자 쓸 때 / 둘 다 쓸 때)를, 혼자 쓸 때 것부터 준비한다.
    private void bakeCutins(String[] chars, int me, double dev) {
        // 이번 대전에 없는 캐릭터 것은 버린다(한 장에 수 MB라 판마다 쌓이지 않게).
        java.util.Set<String> keep = new java.util.HashSet<>(java.util.Arrays.asList(chars));
        cutinArt.keySet().retainAll(keep);
        baked.keySet().removeIf(k -> !keep.contains(k.substring(0, k.indexOf('|'))));
        for (boolean pair : new boolean[]{false, true}) {
            for (int slot = 0; slot < 2; slot++) {
                String id = chars[slot];
                if (id == null) {
                    continue;
                }
                List<BufferedImage> frames = cutinArt.computeIfAbsent(id, this::loadCutinArt);
                double thick = pair ? BAND_PAIR_THICK : BAND_THICK;
                int angle = pair || slot == me ? -ANGLE : ANGLE;
                for (int i = 0; i < frames.size(); i++) {
                    if (dev != preparedDev) {
                        return; // 그새 배율이 또 바뀜: 새로 맡긴 준비가 이어서 한다
                    }
                    String key = bakedKey(id, i, thick, angle);
                    Baked old = baked.get(key);
                    if (old == null || old.dev() != dev) {
                        baked.put(key, bake(frames.get(i), thick, angle, dev));
                    }
                }
            }
        }
    }

    // 컷신 그림(assets/characters/<id>/cutin/). 찾는 순서:
    //  1) 1.png, 2.png ... (키프레임 한 장씩, 16:9)
    //  2) sheet.png (2×2 격자, 왼쪽 위 → 오른쪽 위 → 왼쪽 아래 → 오른쪽 아래)
    //  3) cutin.png (한 장)
    // 배경이 순수 초록(#00FF00)이면 투명으로 바꾼다. 없으면 빈 목록.
    private List<BufferedImage> loadCutinArt(String id) {
        List<BufferedImage> frames = new ArrayList<>();
        String dir = "characters/" + id + "/cutin/";
        for (int i = 1; ; i++) {
            BufferedImage img = app.readImage(dir + i + ".png");
            if (img == null) {
                break;
            }
            frames.add(keyGreen(img));
        }
        BufferedImage sheet = frames.isEmpty() ? app.readImage(dir + "sheet.png") : null;
        if (sheet != null) {
            int w = sheet.getWidth() / 2;
            int h = sheet.getHeight() / 2;
            for (int i = 0; i < 4; i++) {
                frames.add(keyGreen(sheet.getSubimage(i % 2 * w, i / 2 * h, w, h)));
            }
        }
        BufferedImage single = frames.isEmpty() ? app.readImage(dir + "cutin.png") : null;
        if (single != null) {
            frames.add(keyGreen(single));
        }
        return List.copyOf(frames);
    }

    // 키프레임 한 장을 띠 두께 thick, 각도 angleDeg, 화면 배율 dev 로 기울여 그린 그림.
    // 얼굴(가로 50%, 세로 420/1080)이 띠 가운데 조금 위에 오도록, 띠 두께에 맞춰 줄인다.
    // 띠 밖(위아래)은 잘라 낸다. 가장자리 흰 줄(3px) 안쪽까지만 남겨, 띠와 1px 어긋나도 줄에 가려지게 한다.
    private static Baked bake(BufferedImage art, double thick, int angleDeg, double dev) {
        double scale = thick * 1.45 / art.getHeight();
        int w = (int) (art.getWidth() * scale);
        int h = (int) (art.getHeight() * scale);
        double top = -h * 420.0 / 1080 - thick * 0.05;
        // 큰 그림을 한 번에 줄이면 거칠고 흐려서, 화면 픽셀 크기로 곱게 줄인다.
        BufferedImage fine = downscaled(art, (int) Math.round(w * dev), (int) Math.round(h * dev));
        double visTop = Math.max(top, -thick / 2 + 1.5);
        double visBottom = Math.min(top + h, thick / 2 - 1.5);
        java.awt.geom.Rectangle2D vis = new java.awt.geom.Rectangle2D.Double(
                -w / 2.0 * dev, visTop * dev, w * dev, (visBottom - visTop) * dev); // 띠 기준, 장치 픽셀
        AffineTransform rot = AffineTransform.getRotateInstance(Math.toRadians(angleDeg));
        java.awt.geom.Rectangle2D box = rot.createTransformedShape(vis).getBounds2D();
        double ax = -box.getMinX() + 1;
        double ay = -box.getMinY() + 1;
        BufferedImage img = new BufferedImage((int) Math.ceil(box.getWidth()) + 2, (int) Math.ceil(box.getHeight()) + 2,
                BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.translate(ax, ay);
        g.transform(rot);
        g.clip(vis);
        g.drawImage(fine, AffineTransform.getTranslateInstance(-w / 2.0 * dev, top * dev), null);
        g.dispose();
        return new Baked(img, ax, ay, dev);
    }

    // 큰 그림을 (w, h)로 곱게 줄인 것(반씩 여러 번 줄인 뒤 마지막에 맞춤).
    private static BufferedImage downscaled(BufferedImage src, int w, int h) {
        BufferedImage cur = src;
        while (cur.getWidth() / 2 >= w && cur.getHeight() / 2 >= h) {
            cur = resize(cur, cur.getWidth() / 2, cur.getHeight() / 2);
        }
        return resize(cur, Math.max(1, w), Math.max(1, h));
    }

    private static BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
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
            BufferedImage throne = thronedSlots.contains(p.slot()) ? sprites.fx("throne") : null;
            if (throne != null) { // 페르세포네 궁극기: 가시 왕좌(아치)를 캐릭터 뒤에, 조금 크게
                int size = (int) (Sprites.CELL * 1.25);
                g.drawImage(throne, (int) Math.round(x - size / 2.0), top + Sprites.CELL - size + 4, size, size, null);
            }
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
            BufferedImage aura = p.empowered() ? sprites.fx("aura", (int) (nowMs() / 120 % 2)) : null;
            if (aura != null && !mine && sprites.mirrorFront()) {
                aura = mirroredAura.computeIfAbsent(aura, Sprites::flipped); // 반전한 정면 그림에 맞춘다
            }
            if (aura != null) { // 노바 궁극기 오라: 두 장 번갈아, 캐릭터 위에 반투명하게
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f)); // 임시값
                g.drawImage(aura, left, top, null);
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
            if (p.shield() > 0) { // 보호막: 체력바 위에 흰 막대
                g.setColor(new Color(240, 240, 255));
                g.fillRect(bx, by - 2, (int) (bw * shieldRatio(p)), 2);
            }
        }
    }

    private final Map<BufferedImage, BufferedImage> mirroredAura = new IdentityHashMap<>();

    // 이번 프레임에 그릴 동작. 우선순위: 쓰러짐 > 피격 > 공격 > 이동 > 대기.
    // 공격은 발사 프레임에 실제 공격이 나가므로 움직이는 중에도 끝까지 보여 준다(걷기 그림은 제자리 동작이라 미끄러지듯 보임).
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
        if (m.action != null && now - m.actionAt < sprites.length(face + m.action)) {
            return sprites.frame(face + m.action, now - m.actionAt, false);
        }
        if (now - m.movedAt < WALK_HOLD_MS) {
            return sprites.frame(face + (m.left ? "walk_left" : "walk_right"), now, true);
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

    // ===== 기술 표시 (그림 = assets/characters/<id>/fx/<이름>.png) =====

    // 노바 시트 공격 동작 발사 프레임(6번째 칸)의 총구 반짝임 위치(칸 안 좌표). 뒷모습 2행, 정면 5행(좌우 반전해서 씀).
    private static final int[] NOVA_MUZZLE_BACK = {45, 9};
    private static final int[] NOVA_MUZZLE_FRONT = {64 - 51, 49};
    // 페르세포네 공격 동작 발사 프레임(5번째 칸)의 손끝 위치(칸 안 좌표). 뒷모습 / 정면(좌우 반전해서 씀).
    private static final int[] PERSEPHONE_FINGER_BACK = {43, 26};
    private static final int[] PERSEPHONE_FINGER_FRONT = {64 - 52, 30};

    // 주인 캐릭터 그림 칸 안의 (cx, cy) 지점 → 화면 좌표. 주인이 안 보이면 null.
    private static double[] spritePoint(Game.Snapshot snap, int owner, int me, int[] back, int[] front) {
        Game.PlayerView p = snap.player(owner);
        if (p == null) {
            return null;
        }
        boolean mine = owner == me;
        double left = viewX(me, p.x()) - Sprites.CELL / 2.0;
        double top = viewY(me, p.y()) + Game.BODY_HALF_H - Sprites.FOOT_Y;
        int[] at = mine ? back : front;
        return new double[]{left + at[0], top + at[1]};
    }

    private void drawEffects(Graphics2D g, Game.Snapshot snap, int me, boolean ground) {
        Sprites nova = app.sprites("nova");
        Sprites ryuheon = app.sprites("ryuheon");
        Sprites persephone = app.sprites("persephone");
        Sprites oscar = app.sprites("oscar_crucia");
        Sprites nazar = app.sprites("nazar");
        for (Game.EffectView e : snap.effects()) {
            EffectKind k = e.kind();
            boolean onGround = k == EffectKind.RYUHEON_LINE || k == EffectKind.RYUHEON_STUCK
                    || k == EffectKind.PERSEPHONE_NIGHT || k == EffectKind.PERSEPHONE_SLASH_WARN
                    || k == EffectKind.OSCAR_FIELD || k == EffectKind.NAZAR_TENTACLE_WARN
                    || k == EffectKind.NAZAR_MARK;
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
                    drawCell(g, fx(nova, "aim", 0, team), x, y, e.size() * 2.4, 0, 0, 0.6f + 0.4f * t, team);
                    syncNovaShot(e, me, t);
                }
                case NOVA_LASER -> { // 레이저는 공격 동작 발사 프레임의 총구 반짝임 자리에서 나간다
                    double[] muzzle = spritePoint(snap, e.ownerSlot(), me, NOVA_MUZZLE_BACK, NOVA_MUZZLE_FRONT);
                    if (muzzle != null) {
                        x = muzzle[0];
                        y = muzzle[1];
                    }
                    drawBeam(g, fx(nova, "laser", 0, team), x, y, x2, y2, 1 - t * t);
                }
                case NOVA_BLAST -> drawCell(g, fx(nova, "blast", 0, team), x, y, e.size() * 2.6, 0, 0, 1 - t * 0.7f, team);
                case NOVA_BLAST_EMPOWERED ->
                        drawCell(g, fx(nova, "blast_empowered", 0, team), x, y, e.size() * 2.6, 0, 0, 1 - t * 0.7f, team);
                case RYUHEON_DAGGER -> drawDagger(g, ryuheon, x, y, x2 - x, y2 - y, team);
                case RYUHEON_STUCK ->
                        drawCell(g, fx(ryuheon, "dagger_stuck", 0, team), x, y, Sprites.CELL, x2 - x, y2 - y, 1, team);
                case RYUHEON_LINE -> drawLine(g, x, y, x2, y2, e.size(), 0.35f + 0.45f * t, team);
                case RYUHEON_RETURN -> drawDagger(g, ryuheon, x, y, x2 - x, y2 - y, team); // 갈 때와 같은 모습으로
                case RYUHEON_HIT -> drawCell(g, fx(ryuheon, "hit", (int) (t * 4), team), x, y, 48, 0, 0,
                        1, team);
                case RYUHEON_SLASH -> drawCell(g, fx(ryuheon, "slash", (int) (t * 4), team), x, y,
                        Sprites.CELL, x2 - x, y2 - y, 1, team);
                case RYUHEON_STRIKE -> drawStrike(g, ryuheon, e, x, y, t, team);
                // 페르세포네: 빔 = 손끝에서, 적중 꽃·속박은 캐릭터 앞에 진하게(두 번 겹쳐 그림).
                // 참격은 임시로 코드가 그린 붉은 장미 가지
                case PERSEPHONE_BEAM -> { // 곧게: 이 화면에 보이는 손끝에서(판정선은 뒷모습·정면 손끝의 가운데)
                    double[] finger = spritePoint(snap, e.ownerSlot(), me, PERSEPHONE_FINGER_BACK,
                            PERSEPHONE_FINGER_FRONT);
                    if (finger != null) {
                        x = finger[0];
                        y = finger[1];
                    }
                    drawLaser(g, persephone == null ? null : persephone.fx("beam"), x, y, x, y2, 1 - t * t);
                }
                case PERSEPHONE_BURST -> {
                    float a = t < 0.6f ? 1 : (1 - t) / 0.4f;
                    BufferedImage img = fx(persephone, "burst", 0, team);
                    drawCell(g, img, x, y, Sprites.CELL, 0, 0, a, team);
                    drawCell(g, img, x, y, Sprites.CELL, 0, 0, a, team);
                }
                case PERSEPHONE_ROOT -> {
                    float a = t < 0.85f ? 1 : (1 - t) / 0.15f;
                    BufferedImage img = fx(persephone, "root", 0, team);
                    drawCell(g, img, x, y + 4, Sprites.CELL, 0, 0, a, team);
                    drawCell(g, img, x, y + 4, Sprites.CELL, 0, 0, a, team);
                }
                case PERSEPHONE_NIGHT -> drawNight(g, x, y, x2, y2, e.size());
                case PERSEPHONE_THRONE -> { } // drawPlayer 에서 캐릭터 그림을 바꾼다
                case PERSEPHONE_SLASH_WARN -> drawRoseBranch(g, x, y, x2, y2, e.size(), 0.3f + 0.6f * t, team, false);
                case PERSEPHONE_SLASH -> {
                    if (!drawSlashArt(g, x, y, x2, y2, e.size(), t, team)) {
                        drawRoseBranch(g, x, y, x2, y2, e.size() * (1.3 - t * 0.3), 1 - t * t, team, true);
                    }
                }
                case PERSEPHONE_FINAL -> drawFinalSlash(g, x, y, x2, y2, e.size(), t, team);
                // 오스카 크루시아: 원본 시트 7행 빔 조각(0 발사구 구체, 2 몸통, 3 착탄), 공간 파열, 결정 분출, 6행 마법진, 8행 결정 조각
                case OSCAR_LASER -> {
                    float a = 1 - t * t;
                    drawBeam(g, beamBody(oscar, "beam", 2), x, y, x2, y2, a);
                    drawCell(g, fx(oscar, "beam", 0, team), x, y, 40, y2 - y, x - x2, a, team);
                    drawCell(g, fx(oscar, "beam", 3, team), x2, y2, 48, y2 - y, x - x2, a, team);
                }
                case OSCAR_HIT -> drawCell(g, fx(oscar, "shatter", (int) (t * 3), team), x, y, 56, 0, 0,
                        t < 0.7f ? 1 : (1 - t) / 0.3f, team);
                case OSCAR_FIELD -> drawField(g, oscar, x, y, x2, y2, t);
                case OSCAR_FIELD_HIT -> drawFoot(g, fx(oscar, "eruption", (int) (t * 4), team), x, y, 56,
                        t < 0.7f ? 1 : (1 - t) / 0.3f, team);
                // 나자르: 원본 시트 6행 눈 마법진, 7행 촉수 소환(0~3 솟아오름 = 예고, 4~7 내려침), 8행 눈 빔(실)
                case NAZAR_TENTACLE_WARN -> {
                    drawFoot(g, fx(nazar, "circle", 0, team), x2, y2, 44, 0.4f + 0.4f * t, team);
                    drawFoot(g, fx(nazar, "tentacle", Math.min(3, (int) (t * 4)), team), x2, y2, Sprites.CELL, 1,
                            team);
                }
                case NAZAR_TENTACLE -> {
                    drawTentacleRow(g, nazar, x, y, x2, y2, t, team); // 판정 기둥(벽 → 고정한 위치)에 작은 촉수들
                    drawFoot(g, fx(nazar, "tentacle", 4 + Math.min(3, (int) (t * 4)), team), x2, y2, Sprites.CELL,
                            1, team);
                }
                case NAZAR_MARK -> drawFoot(g, fx(nazar, "circle", 0, team), x, y, 34,
                        0.6f * (t < 0.85f ? 1 : (1 - t) / 0.15f), team);
                case NAZAR_LINK -> drawBeam(g, beamBody(nazar, "beam", 1), x, y, x2, y2, 0.5f, 22); // 가는 실
            }
        }
    }

    // 페르세포네 빔 = 장미 한 줄기: 그림(fx/beam.png, 1열 7행)은 왼쪽이 가는 줄기, 오른쪽 끝(x 49 ~ 63)이 꽃.
    //   꽃을 손끝 (x1, y1)에 두고, 줄기는 벽 (x2, y2)까지 한 줄로: 벽 쪽 끝은 가늘어지는 부분(x 1 ~ 12),
    //   나머지는 줄기에서 가장 고른 세로 한 줄(x 30)을 늘려 이음매 없이 그린다.
    private static final int[] ROSE_TAPER = {1, 12};
    private static final int ROSE_STEM_COLUMN = 30;
    private static final int[] ROSE_BLOOM = {49, 64};
    private static final double ROSE_SCALE = 1.5;

    private void drawLaser(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2, float alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (len < 1) {
            return;
        }
        if (img == null) {
            drawBeam(g, null, x1, y1, x2, y2, alpha);
            return;
        }
        int h = (int) Math.round(Sprites.CELL * ROSE_SCALE);
        int bloomW = (int) Math.round((ROSE_BLOOM[1] - ROSE_BLOOM[0]) * ROSE_SCALE);
        int bloomCenter = (int) Math.round((56 - ROSE_BLOOM[0]) * ROSE_SCALE); // 꽃 가운데 = 칸 x 56
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        AffineTransform t = g.getTransform();
        g.translate(x1, y1); // 원점 = 손끝, -x = 벽 쪽
        g.rotate(Math.atan2(y1 - y2, x1 - x2));
        int stemEnd = -bloomCenter;
        int wall = (int) Math.round(-len);
        int taperW = (int) Math.round((ROSE_TAPER[1] - ROSE_TAPER[0]) * ROSE_SCALE);
        g.drawImage(img.getSubimage(ROSE_TAPER[0], 0, ROSE_TAPER[1] - ROSE_TAPER[0], Sprites.CELL),
                wall, -h / 2, taperW, h, null);
        if (stemEnd > wall + taperW) {
            g.drawImage(img.getSubimage(ROSE_STEM_COLUMN, 0, 1, Sprites.CELL),
                    wall + taperW, -h / 2, stemEnd - wall - taperW, h, null);
        }
        g.drawImage(img.getSubimage(ROSE_BLOOM[0], 0, ROSE_BLOOM[1] - ROSE_BLOOM[0], Sprites.CELL),
                stemEnd, -h / 2, bloomW, h, null);
        g.setTransform(t);
        g.setComposite(saved);
    }

    // 페르세포네 궁극기 밤: 상대 진영을 검게 덮고, 마지막 참격 전에는 밝아진다(bright 0 → 1).
    private static void drawNight(Graphics2D g, double x1, double y1, double x2, double y2, float bright) {
        int left = (int) Math.round(Math.min(x1, x2));
        int top = (int) Math.round(Math.min(y1, y2));
        int w = (int) Math.round(Math.abs(x2 - x1));
        int h = (int) Math.round(Math.abs(y2 - y1));
        g.setColor(new Color(8, 0, 6, (int) (215 * (1 - bright))));
        g.fillRect(left, top, w, h);
        if (bright > 0) {
            g.setColor(new Color(255, 235, 240, (int) (150 * bright)));
            g.fillRect(left, top, w, h);
        }
    }

    // 붉은 장미 가지(임시 그림, 참격 이미지가 오면 교체): (x1, y1) → (x2, y2), 굵기 width.
    // slash = false 면 가늘게 예고선만.
    private static void drawRoseBranch(Graphics2D g, double x1, double y1, double x2, double y2, double width,
                                       float alpha, Color team, boolean slash) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (len < 1 || alpha <= 0) {
            return;
        }
        int a = (int) (255 * Math.max(0, Math.min(1, alpha)));
        AffineTransform saved = g.getTransform();
        g.translate(x1, y1);
        g.rotate(Math.atan2(y2 - y1, x2 - x1));
        if (!slash) { // 예고: 맞는 폭 그대로 옅은 붉은 띠 + 주인 색 테두리 + 가운데 붉은 점선
            int hw = (int) Math.round(width / 2);
            g.setColor(new Color(200, 20, 50, a / 4));
            g.fillRect(0, -hw, (int) len, hw * 2);
            g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a * 2 / 3));
            g.fillRect(0, -hw - 1, (int) len, 1);
            g.fillRect(0, hw, (int) len, 1);
            g.setColor(new Color(240, 40, 70, a));
            for (int x = 0; x < len; x += 8) {
                g.fillRect(x, -1, 5, 2);
            }
            g.setTransform(saved);
            return;
        }
        double hw = width / 2;
        g.setColor(new Color(140, 0, 25, a / 3)); // 베인 자리 붉은 기운
        g.fillRect(0, (int) -hw, (int) len, (int) width);
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a / 2)); // 주인 색 테두리
        g.fillRect(0, (int) -hw - 1, (int) len, 1);
        g.fillRect(0, (int) hw, (int) len, 1);
        // 줄기: 살짝 굽이치는 가지
        int stem = Math.max(2, (int) (width * 0.22));
        for (int x = 0; x < len; x += 2) {
            int wy = (int) Math.round(Math.sin(x / 11.0) * hw * 0.18);
            g.setColor(new Color(170, 15, 40, a));
            g.fillRect(x, wy - stem / 2, 2, stem);
            g.setColor(new Color(255, 120, 140, a));
            g.fillRect(x, wy - stem / 2, 2, 1);
        }
        // 가시: 위아래 번갈아
        g.setColor(new Color(90, 0, 18, a));
        int thorn = Math.max(2, (int) (hw * 0.5));
        for (int x = 6, i = 0; x < len; x += 9, i++) {
            int wy = (int) Math.round(Math.sin(x / 11.0) * hw * 0.18);
            int dir = i % 2 == 0 ? -1 : 1;
            for (int k = 0; k < thorn; k++) {
                g.fillRect(x + k, wy + dir * (stem / 2 + k), 1, 1);
            }
        }
        // 장미 송이
        for (int x = 30; x < len - 10; x += 64) {
            int wy = (int) Math.round(Math.sin(x / 11.0) * hw * 0.18);
            int r = Math.max(3, (int) (hw * 0.45));
            g.setColor(new Color(200, 20, 50, a));
            g.fillOval(x - r, wy - r, r * 2, r * 2);
            g.setColor(new Color(110, 0, 20, a));
            g.fillOval(x - r / 2, wy - r / 2, r, r);
            g.setColor(new Color(255, 150, 170, a));
            g.fillRect(x - r + 1, wy - r + 1, 2, 1);
        }
        g.setTransform(saved);
    }

    // 참격 그림(characters/persephone/fx/slash_1~3.png: 나타남 / 가득 / 사라짐, 543×64, 가운데 가로줄 = 베는 선).
    // 그림의 덩굴 띠(약 24px)가 판정 폭 width 와 맞도록 width / 24 배로 그리고, 선 길이만큼 가운데를 잘라 쓴다(모자라면 이어 붙임).
    // 그림이 없으면 false → 코드로 그린 장미 가지.
    private static final double SLASH_ART_BAND = 24;

    private boolean drawSlashArt(Graphics2D g, double x1, double y1, double x2, double y2, double width, float t,
                                 Color team) {
        BufferedImage img = app.image("characters/persephone/fx/slash_" + (t < 0.2f ? 1 : t < 0.65f ? 2 : 3) + ".png");
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) {
            return img != null;
        }
        double k = width / SLASH_ART_BAND;
        int w = (int) Math.round(img.getWidth() * k);
        int h = (int) Math.round(img.getHeight() * k);
        float alpha = t < 0.8f ? 1 : (1 - t) / 0.2f;
        AffineTransform saved = g.getTransform();
        Composite comp = g.getComposite();
        g.translate((x1 + x2) / 2, (y1 + y2) / 2);
        g.rotate(Math.atan2(y2 - y1, x2 - x1));
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect((int) Math.floor(-len / 2), -h, (int) Math.ceil(len) + 1, h * 2);
        double start = w >= len ? -w / 2.0 : -len / 2;
        for (double x = start; x < len / 2; x += w) {
            c.drawImage(img, (int) Math.round(x), -h / 2, w, h, null);
        }
        c.dispose();
        int a = (int) (150 * Math.max(0, Math.min(1, alpha))); // 주인 색 얇은 테두리(미러전 구분)
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a));
        int hw = (int) Math.round(width / 2);
        g.fillRect((int) Math.floor(-len / 2), -hw - 1, (int) Math.ceil(len), 1);
        g.fillRect((int) Math.floor(-len / 2), hw, (int) Math.ceil(len), 1);
        g.setComposite(comp);
        g.setTransform(saved);
        return true;
    }

    // 마지막 큰 참격: 가로 띠(높이 h)에 굵은 장미 가지 여러 줄 + 하얀 섬광.
    private void drawFinalSlash(Graphics2D g, double x1, double y1, double x2, double y2, double h, float t,
                                Color team) {
        double cy = (y1 + y2) / 2;
        int left = (int) Math.round(Math.min(x1, x2));
        int w = (int) Math.round(Math.abs(x2 - x1));
        int a = (int) (255 * (1 - t));
        g.setColor(new Color(255, 240, 245, (int) (200 * Math.max(0, 1 - t * 3)))); // 처음 번쩍
        g.fillRect(left, (int) (cy - h / 2), w, (int) h);
        g.setColor(new Color(120, 0, 20, a / 2));
        g.fillRect(left, (int) (cy - h / 2), w, (int) h);
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a));
        g.fillRect(left, (int) (cy - h / 2), w, 1);
        g.fillRect(left, (int) (cy + h / 2) - 1, w, 1);
        for (int i = -2; i <= 2; i++) {
            double oy = cy + i * h / 5.5;
            double tilt = (i % 2 == 0 ? 1 : -1) * h * 0.08;
            if (!drawSlashArt(g, left, oy - tilt, left + w, oy + tilt, h / 5, t, team)) {
                drawRoseBranch(g, left, oy - tilt, left + w, oy + tilt, h / 5, 1 - t, team, true);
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
        BufferedImage img = ryuheon == null ? null : ryuheon.fx("dagger", (int) (nowMs() / 60 % 6));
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
            img = fx(ryuheon, "ult_shuriken", (int) (nowMs() / 60 % 4), team);
            angle = Math.toRadians(cell * 30) + t * Math.PI * 2 * 1.5;
            alpha = t < 0.75f ? 1 : (1 - t) / 0.25f;
        } else if (cell == 0 || cell == 4 || cell == 6) {
            img = fx(ryuheon, "ult_dagger", frame, team); // 바닥에 꽂히는 그림이라 돌리지 않고 좌우만 바꾼다
        } else {
            img = fx(ryuheon, "ult_slash", frame, team);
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

    // 이펙트 그림(fx/<name>.png 의 frame번째)에 주인 색 테두리. 그림이 없으면 null.
    private BufferedImage fx(Sprites sprites, String name, int frame, Color team) {
        return outlined(sprites == null ? null : sprites.fx(name, frame), team);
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
        drawBeam(g, img, x1, y1, x2, y2, alpha, Sprites.CELL);
    }

    // 칸 세로 길이를 height 로 줄여 그린다(가는 선).
    private static void drawBeam(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2,
                                 float alpha, int height) {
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
            int h = height;
            g.drawImage(img, (int) (-len / 2), -h / 2, (int) Math.ceil(len), h, null);
        } else {
            g.setColor(new Color(170, 120, 255));
            g.fillRect((int) (-len / 2), -1, (int) len, 3);
        }
        g.setTransform(t);
        g.setComposite(saved);
    }

    // 칸 아래 중앙(바닥)을 캐릭터 발밑((x, y) = 캐릭터 중심)에 맞춰 그린다. 촉수·결정 분출·마법진처럼 바닥에서 솟는 그림용.
    private static void drawFoot(Graphics2D g, BufferedImage img, double x, double y, double size, float alpha,
                                 Color team) {
        double feet = y + Game.BODY_HALF_H;
        drawCell(g, img, x, feet - size * (Sprites.FOOT_Y - Sprites.CELL / 2.0) / Sprites.CELL, size, 0, 0, alpha,
                team);
    }

    // 가로 빔 조각 칸에서 그림이 있는 가로 구간만 잘라 둔다(늘려 그릴 때 칸 양 끝 빈 곳이 끊겨 보이지 않게).
    private final Map<BufferedImage, BufferedImage> beamBodies = new IdentityHashMap<>();

    private BufferedImage beamBody(Sprites sprites, String name, int frame) {
        BufferedImage src = sprites == null ? null : sprites.fx(name, frame);
        if (src == null) {
            return null;
        }
        return beamBodies.computeIfAbsent(src, img -> {
            int left = img.getWidth();
            int right = -1;
            for (int x = 0; x < img.getWidth(); x++) {
                for (int y = 0; y < img.getHeight(); y++) {
                    if ((img.getRGB(x, y) >>> 24) > 40) {
                        left = Math.min(left, x);
                        right = Math.max(right, x);
                    }
                }
            }
            if (right - left < 4) {
                return img;
            }
            int margin = (right - left) / 6; // 양 끝의 가늘어지는 부분은 빼고 고른 몸통만
            return img.getSubimage(left + margin, 0, right - left + 1 - margin * 2, img.getHeight());
        });
    }

    // 오스카 궁극기 역장(공간 마법): 상대 진영을 남색으로 어둡게 덮고, 진영보다 큰 마법진(6행 7열)을 진영 안에 잘라
    // 천천히 돌리며 숨 쉬듯 밝아졌다 어두워지게 한다. 그 위로 결정 조각(8행 4열)들을 짙은 파랑·보라로 물들여
    // 자리마다 시간차를 두고 떠오르듯 반짝이게 한다. 시작·끝은 서서히.
    private static final double[][] FIELD_GLINTS = { // 역장 안 위치(가로·세로 비율), 반짝이는 시간차(ms), 색(0 파랑, 1 보라)
            {0.10, 0.20, 0, 0}, {0.30, 0.10, 900, 1}, {0.52, 0.28, 1800, 0}, {0.74, 0.12, 450, 1},
            {0.92, 0.30, 1350, 0}, {0.18, 0.55, 2250, 1}, {0.40, 0.62, 300, 0}, {0.63, 0.50, 1200, 1},
            {0.86, 0.62, 2100, 0}, {0.08, 0.88, 1500, 0}, {0.30, 0.90, 600, 1}, {0.55, 0.86, 2400, 0},
            {0.80, 0.90, 150, 1}};
    private static final Color[][] FIELD_TINTS = { // 어두운 곳 → 밝은 곳 색
            {new Color(6, 10, 40), new Color(90, 140, 255)},   // 짙은 파랑
            {new Color(18, 4, 40), new Color(165, 95, 255)}};  // 짙은 보라
    private final Map<BufferedImage, BufferedImage[]> fieldTinted = new IdentityHashMap<>();

    private BufferedImage tinted(BufferedImage src, int tint) {
        if (src == null) {
            return null;
        }
        return fieldTinted.computeIfAbsent(src, img -> {
            BufferedImage[] out = new BufferedImage[FIELD_TINTS.length];
            for (int k = 0; k < out.length; k++) {
                Color lo = FIELD_TINTS[k][0];
                Color hi = FIELD_TINTS[k][1];
                out[k] = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < img.getHeight(); y++) {
                    for (int x = 0; x < img.getWidth(); x++) {
                        int c = img.getRGB(x, y);
                        double l = (0.3 * (c >> 16 & 255) + 0.59 * (c >> 8 & 255) + 0.11 * (c & 255)) / 255;
                        int r = (int) (lo.getRed() + (hi.getRed() - lo.getRed()) * l);
                        int gg = (int) (lo.getGreen() + (hi.getGreen() - lo.getGreen()) * l);
                        int bb = (int) (lo.getBlue() + (hi.getBlue() - lo.getBlue()) * l);
                        out[k].setRGB(x, y, (c & 0xff000000) | r << 16 | gg << 8 | bb);
                    }
                }
            }
            return out;
        })[tint];
    }

    private void drawField(Graphics2D g, Sprites oscar, double x1, double y1, double x2, double y2, float t) {
        double left = Math.min(x1, x2);
        double top = Math.min(y1, y2);
        double w = Math.abs(x2 - x1);
        double h = Math.abs(y2 - y1);
        float fade = t < 0.06f ? t / 0.06f : t > 0.9f ? (1 - t) / 0.1f : 1;
        double cx = left + w / 2;
        double cy = top + h / 2;
        g.setPaint(new RadialGradientPaint((float) cx, (float) cy, (float) Math.max(w, h) * 0.7f,
                new float[]{0f, 1f}, new Color[]{new Color(30, 14, 80, (int) (90 * fade)),
                new Color(4, 4, 24, (int) (150 * fade))}));
        g.fillRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        if (oscar == null) {
            return;
        }
        double pulse = 0.5 + 0.5 * Math.sin(nowMs() / 500.0);
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        double size = Math.max(w, h) * 1.05;
        double spin = nowMs() / 9000.0; // 9초에 1라디안: 아주 천천히 돈다
        BufferedImage circle = oscar.fx("circle", 2);
        drawCell(c, tinted(circle, 1), cx, cy, size, Math.cos(spin), Math.sin(spin),
                (float) ((0.5 + 0.2 * pulse) * fade), Ui.ENEMY);
        drawCell(c, tinted(circle, 0), cx, cy, size * 0.55, Math.cos(-spin * 1.6), Math.sin(-spin * 1.6),
                (float) ((0.45 + 0.2 * (1 - pulse)) * fade), Ui.ENEMY);
        BufferedImage glint = oscar.fx("glint");
        for (double[] p : FIELD_GLINTS) {
            double phase = ((nowMs() + p[2]) % 2700) / 2700.0; // 2.7초마다 한 번: 떠올랐다 사라짐
            float a = (float) Math.max(0, Math.sin(phase * Math.PI * 2)) * 0.85f * fade;
            if (a > 0) {
                double rise = phase * 10; // 반짝이는 동안 조금 떠오른다
                drawCell(c, tinted(glint, (int) p[3]), left + w * p[0], top + h * p[1] - rise, 36, 0, 0, a,
                        Ui.ENEMY);
            }
        }
        c.dispose();
    }

    // 나자르 촉수 판정 기둥: (x1, y1) 벽 → (x2, y2) 고정한 위치. 기둥을 따라 작은 촉수(7행 5~8열 내려침)가
    // 벽 쪽부터 차례로 솟았다 사라진다. 고정한 위치의 큰 촉수는 따로 그린다.
    private void drawTentacleRow(Graphics2D g, Sprites nazar, double x1, double y1, double x2, double y2, float t,
                                 Color team) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        double step = 30;
        int n = (int) (len / step);
        for (int i = 0; i < n; i++) {
            double d = (i + 0.5) * step;
            double lt = (t - 0.35 * d / len) / 0.65; // 벽에서 먼 촉수일수록 늦게
            if (lt < 0 || lt >= 1) {
                continue;
            }
            double cx = x1 + (x2 - x1) * d / len;
            double cy = y1 + (y2 - y1) * d / len - Game.BODY_HALF_H; // drawFoot 은 (x, y) = 몸 중심이라 발밑을 맞춘다
            float a = lt < 0.7 ? 1 : (float) ((1 - lt) / 0.3);
            drawFoot(g, fx(nazar, "tentacle", 4 + Math.min(3, (int) (lt * 4)), team), cx, cy, 36, a, team);
        }
    }

    // 류헌 피격선: 폭 width의 붉은 직사각형.
    private static void drawLine(Graphics2D g, double x1, double y1, double x2, double y2, double width, float alpha,
                                 Color team) {
        int a = (int) (255 * Math.max(0, Math.min(1, alpha)));
        int len = (int) Math.round(Math.hypot(x2 - x1, y2 - y1));
        if (len <= 0) {
            return;
        }
        // (x1, y1) → (x2, y2) 방향으로 돌려 폭 width 띠를 그린다(비도가 대각선으로 날아가도 그 줄 그대로)
        AffineTransform saved = g.getTransform();
        g.translate(x1, y1);
        g.rotate(Math.atan2(y2 - y1, x2 - x1));
        int w = (int) Math.round(width);
        g.setColor(new Color(220, 40, 40, a / 3));
        g.fillRect(0, -w / 2, len, w);
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a)); // 테두리 = 주인 색
        g.drawRect(0, -w / 2, len - 1, w - 1);
        g.drawRect(0, -w / 2 - 1, len - 1, w + 1);
        g.setColor(new Color(255, 70, 60, a));
        g.fillRect(0, -1, len, 2);
        g.setTransform(saved);
    }

    private void drawProjectile(Graphics2D g, Game.ProjectileView p, double x, double y, double vx, double vy,
                                boolean mine) {
        GameData.Skill skill = app.data.findSkill(p.skillId());
        BufferedImage img = skill != null ? app.image(skill.projectile()) : null;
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
        if (me.shield() > 0) { // 보호막: 체력바 아래쪽에 흰 막대
            g.setColor(new Color(240, 240, 255, 220));
            g.fillRoundRect(x + pad, hpY + hpH - 6, (int) (hpW * shieldRatio(me)), 6, 6, 6);
        }
        g.setColor(Color.WHITE);
        g.drawRoundRect(x + pad, hpY, hpW, hpH, 8, 8);
        String hpText = "HP " + me.hp() + " / " + me.maxHp() + (me.shield() > 0 ? "  +" + me.shield() : "");
        text(g, hpText, x + pad + hpW / 2, hpY + hpH - 4, Color.WHITE, 12);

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
        BufferedImage icon = skill != null ? app.image(skill.icon()) : null;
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

    // 보호막 막대 길이: 최대 체력 기준.
    private static double shieldRatio(Game.PlayerView p) {
        return p.maxHp() <= 0 ? 0 : Math.max(0, Math.min(1, p.shield() / (double) p.maxHp()));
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
