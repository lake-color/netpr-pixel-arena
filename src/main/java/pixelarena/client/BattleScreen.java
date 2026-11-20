package pixelarena.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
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
import java.util.List;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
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

    private final ClientMain app;
    private final Timer timer = new Timer(1000 / 60, e -> frame());
    private final List<Flash> flashes = new ArrayList<>();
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
        Graphics2D f = canvas.createGraphics();
        f.drawImage(background, 0, 0, VIEW_W, ARENA_H, null);
        f.translate(WALL_X, WALL_Y); // 이하 월드 좌표 = 활동 영역
        collectFlashes(me);
        int sign = Game.viewSign(me);
        for (Game.ProjectileView p : snap.projectiles()) {
            drawProjectile(f, p, viewX(me, p.x()), viewY(me, p.y()), p.vx() * sign, p.vy() * sign, p.ownerSlot() == me);
        }
        for (Game.PlayerView p : snap.players()) {
            drawPlayer(f, p, viewX(me, p.x()), viewY(me, p.y()), p.facingX() * sign, p.facingY() * sign,
                    p.slot() == me);
        }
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
            drawHud(p, mine, snap.tick(), 0, 0, VIEW_W);
        }
        p.dispose();
        g.dispose();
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
        // 내 캐릭터는 뒷모습(_back), 상대는 정면(_front).
        // 판정: 몸통 사각형 24×38(위치 = 사각형 중심), 발밑 = 사각형 아래 변.
        BufferedImage img = ch != null ? app.image(ch.image().replace(".png", mine ? "_back.png" : "_front.png")) : null;
        Color color = mine ? Ui.MINE : Ui.ENEMY;
        if (img != null) {
            // 64칸 그림은 발바닥 y = 60이고 그림자가 그림에 들어 있다. 그 외(임시 그림)는 맨 아래 = 발바닥.
            boolean cell64 = img.getHeight() == 64;
            int foot = cell64 ? 60 : img.getHeight();
            if (!cell64) {
                g.setColor(new Color(0, 0, 0, 90)); // 그림자
                g.fill(new Ellipse2D.Double(x - 14, y + hh - 4, 28, 8));
            }
            g.drawImage(img, (int) Math.round(x - img.getWidth() / 2.0), (int) Math.round(y + hh - foot), null);
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 150)); // 판정 사각형(확인용)
            g.drawRect((int) Math.round(x - hw), (int) Math.round(y - hh), hw * 2 - 1, hh * 2 - 1);
            r = (cell64 ? 50 : img.getHeight()) - hh; // 이름·체력바를 머리 위로 (64칸은 키 50)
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

    private void drawProjectile(Graphics2D g, Game.ProjectileView p, double x, double y, double vx, double vy,
                                boolean mine) {
        GameData.Skill skill = app.data.findSkill(p.skillId());
        BufferedImage img = skill != null ? app.image(skill.image()) : null;
        double r = p.radius();
        if (img != null) {
            drawRotated(g, img, x, y, r * 2.2, vx, vy);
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
            if (e.type() == EventType.ABILITY_USED) {
                continue;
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

    private void drawHud(Graphics2D g, Game.PlayerView me, long tick, int x, int top, int width) {
        g.setColor(new Color(22, 24, 30));
        g.fillRect(x, top, width, HUD_HEIGHT);
        int pad = 10;
        int hpY = top + 10;
        int hpH = 18;
        int timeW = 40;
        int hpW = width - pad * 2 - timeW - 6;
        long leftSec = Math.max(0, (long) Math.ceil((Game.MATCH_TIME_MS - tick * 1000.0 / Game.TICK_RATE) / 1000.0));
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
