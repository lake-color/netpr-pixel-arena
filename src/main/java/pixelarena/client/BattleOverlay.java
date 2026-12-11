package pixelarena.client;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.GameData;

// 대전 화면 위의 연출(서버 상태를 바꾸지 않는 보기 전용):
//   시작 연출(VS → READY → FIGHT!), 상대 체력 막대(화면 위), 피해 숫자, 화면 흔들림, 맞았을 때·위험할 때 붉은 가장자리,
//   경기 끝 문구(K.O. / 승리 / 패배).
// 좌표: drawWorld 는 전장(월드를 내 시점으로 돌린 좌표), drawCanvas 는 캔버스(384×720).
final class BattleOverlay {
    private static final long READY_AT = 1700;    // 시작 연출에서 READY 가 뜨는 시각(ms). 끝(introMs)에 FIGHT!
    private static final long FIGHT_SHOW_MS = 700;
    private static final long NUMBER_MS = 800;
    private static final long SHAKE_MS = 260;
    private static final long HURT_MS = 450;
    private static final long TRAIL_DELAY_MS = 350; // 깎인 체력이 이만큼 머문 뒤 줄어든다

    private record Number(double x, double y, int amount, boolean onMe, long at) {
    }

    private final ClientMain app;
    private final List<Number> numbers = new ArrayList<>();
    private List<String> names = List.of("", "");
    private List<String> characters = List.of("", "");
    private long startNanos;
    private int introMs;
    private long lastTick = -1;
    private final int[] lastHealth = {-1, -1}; // 체력 + 보호막
    private final double[] trail = {-1, -1};   // 막대 뒤 '깎인 자리' 표시(체력 비율)
    private final long[] trailHoldUntil = new long[2];
    private long shakeAt = Long.MIN_VALUE / 2;
    private double shakePower;
    private long hurtAt = Long.MIN_VALUE / 2;
    private String endBig;   // null 이면 끝나지 않음
    private String endSmall;
    private Color endColor;
    private boolean endKo;   // 쓰러져서 끝남(K.O.): 번쩍임·흔들림·방사선이 더해진다
    private long endAt;

    BattleOverlay(ClientMain app) {
        this.app = app;
    }

    void start(List<String> names, List<String> characters, int introMs) {
        this.names = names;
        this.characters = characters;
        this.introMs = introMs;
        startNanos = System.nanoTime();
        numbers.clear();
        lastTick = -1;
        lastHealth[0] = lastHealth[1] = -1;
        trail[0] = trail[1] = -1;
        endBig = null;
        hurtAt = shakeAt = Long.MIN_VALUE / 2;
    }

    void finish(String big, String small, Color color, boolean ko) {
        endBig = big;
        endSmall = small;
        endColor = color;
        endKo = ko;
        endAt = ms();
        if (ko) { // 쓰러지는 순간 화면이 크게 흔들린다
            shakeAt = endAt;
            shakePower = 9;
        }
    }

    private long ms() {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    boolean readyShown() {
        return ms() >= READY_AT;
    }

    // 시작 연출 중인가(전투가 아직 멈춰 있음).
    boolean intro() {
        return ms() < introMs;
    }

    // 새 상태마다: 깎인 체력만큼 숫자, 내가 맞으면 흔들림·붉은 가장자리.
    void observe(Game.Snapshot snap, int me) {
        if (snap.tick() == lastTick) {
            return;
        }
        lastTick = snap.tick();
        long now = ms();
        for (Game.PlayerView p : snap.players()) {
            int s = p.slot();
            int health = p.hp() + p.shield();
            if (lastHealth[s] >= 0 && health < lastHealth[s]) {
                int dmg = lastHealth[s] - health;
                boolean onMe = s == me;
                numbers.add(new Number(BattleScreen.viewX(me, p.x()), BattleScreen.viewY(me, p.y()) - 6, dmg, onMe,
                        now));
                if (onMe) {
                    hurtAt = now;
                    shakeAt = now;
                    shakePower = Math.min(7, 2 + dmg * 0.25);
                }
                trailHoldUntil[s] = now + TRAIL_DELAY_MS;
            }
            lastHealth[s] = health;
        }
        numbers.removeIf(n -> now - n.at() > NUMBER_MS);
    }

    // 화면 흔들림(캔버스 px). 시간이 지나며 줄어든다.
    double shakeX() {
        long t = ms() - shakeAt;
        return t >= SHAKE_MS ? 0 : Math.sin(t * 0.9) * shakePower * (1 - t / (double) SHAKE_MS);
    }

    double shakeY() {
        long t = ms() - shakeAt;
        return t >= SHAKE_MS ? 0 : Math.cos(t * 1.3) * shakePower * 0.6 * (1 - t / (double) SHAKE_MS);
    }

    // 체력 막대 뒤의 깎인 자리(비율). 잠시 머문 뒤 지금 체력 쪽으로 줄어든다.
    double trail(int slot, double ratio) {
        if (trail[slot] < 0 || trail[slot] < ratio) {
            trail[slot] = ratio;
        } else if (ms() > trailHoldUntil[slot]) {
            trail[slot] = Math.max(ratio, trail[slot] - 0.012);
        }
        return trail[slot];
    }

    // ===== 전장 위: 피해 숫자 =====

    void drawWorld(Graphics2D g) {
        long now = ms();
        for (Number n : numbers) {
            double t = (now - n.at()) / (double) NUMBER_MS;
            double pop = t < 0.15 ? 0.7 + t / 0.15 * 0.5 : 1.2 - Math.min(0.2, (t - 0.15));
            int size = (int) Math.round((n.amount() >= 15 ? 17 : 13) * pop);
            float alpha = (float) Ui.clamp01((1 - t) * 1.6);
            Color fill = n.onMe() ? new Color(255, 90, 80) : n.amount() >= 15 ? new Color(255, 210, 80) : Color.WHITE;
            Composite saved = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            Ui.outlined(g, String.valueOf(n.amount()), n.x() + (n.onMe() ? -8 : 8) * t, n.y() - 26 * t, size, fill,
                    new Color(20, 10, 10), 3f);
            g.setComposite(saved);
        }
    }

    // ===== 캔버스 위: 상대 막대, 붉은 가장자리, 시작·끝 문구 =====

    void drawCanvas(Graphics2D g, Game.Snapshot snap, int me) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = BattleScreen.VIEW_W;
        int arenaH = BattleScreen.ARENA_H;
        Game.PlayerView mine = snap.player(me);
        Game.PlayerView foe = snap.player(1 - me);
        drawVignette(g, w, arenaH, mine);
        if (!intro()) {
            drawEnemyBar(g, foe, w);
        }
        drawIntro(g, w, BattleScreen.VIEW_H);
        drawEnd(g, w, arenaH);
    }

    private void drawVignette(Graphics2D g, int w, int h, Game.PlayerView mine) {
        long since = ms() - hurtAt;
        double hurt = since < HURT_MS ? 1 - since / (double) HURT_MS : 0;
        double low = 0;
        if (mine != null && mine.hp() > 0 && mine.hp() <= mine.maxHp() * 0.3) { // 위험: 천천히 깜빡인다
            low = 0.35 + 0.25 * Math.sin(ms() / 260.0);
        }
        double a = Math.max(hurt * 0.85, low);
        if (a <= 0.01) {
            return;
        }
        g.setPaint(new RadialGradientPaint(w / 2f, h / 2f, Math.max(w, h) * 0.62f, new float[]{0.55f, 1f},
                new Color[]{new Color(200, 0, 0, 0), new Color(200, 10, 10, (int) (150 * a))}));
        g.fillRect(0, 0, w, h);
    }

    // 상대 체력: 화면 위 가운데 막대(이름 · 체력 수 · 깎인 자리).
    private void drawEnemyBar(Graphics2D g, Game.PlayerView foe, int w) {
        int bw = 220;
        int bx = (w - bw) / 2;
        int by = 6;
        Polygon plate = Ui.chamfer(bx - 6, by - 2, bw + 12, 26, 4);
        g.setColor(new Color(12, 12, 20, 200));
        g.fill(plate);
        g.setColor(new Color(150, 60, 60, 200));
        g.draw(plate);
        String name = names.get(1 - app.mySlot);
        g.setFont(Ui.font(Font.BOLD, 9));
        g.setColor(Ui.TEXT);
        g.drawString(name, bx, by + 8);
        int barY = by + 11;
        int barH = 8;
        g.setColor(new Color(40, 14, 16));
        g.fillRect(bx, barY, bw, barH);
        if (foe == null) { // 숨음(류헌 궁극기): 위치·체력이 오지 않는다
            g.setColor(Ui.MUTED);
            String t = "???";
            g.drawString(t, bx + bw - g.getFontMetrics().stringWidth(t), by + 8);
            return;
        }
        double ratio = Hud.hpRatio(foe);
        double tr = trail(foe.slot(), ratio);
        g.setColor(new Color(255, 230, 200));
        g.fillRect(bx, barY, (int) (bw * tr), barH);
        g.setPaint(new GradientPaint(0, barY, new Color(255, 110, 90), 0, barY + barH, new Color(190, 40, 40)));
        g.fillRect(bx, barY, (int) (bw * ratio), barH);
        if (foe.shield() > 0) {
            g.setColor(new Color(235, 240, 255));
            g.fillRect(bx, barY, (int) (bw * Hud.shieldRatio(foe)), 2);
        }
        g.setColor(Ui.black(140));
        g.drawRect(bx, barY, bw - 1, barH - 1);
        String hp = foe.hp() + " / " + foe.maxHp();
        g.setColor(Ui.MUTED);
        g.drawString(hp, bx + bw - g.getFontMetrics().stringWidth(hp), by + 8);
    }

    // 시작 연출: 위(상대)·아래(나) 판이 미끄러져 들어오고 VS → READY → FIGHT!
    private void drawIntro(Graphics2D g, int w, int h) {
        long t = ms();
        if (introMs <= 0 || t > introMs + FIGHT_SHOW_MS) {
            return;
        }
        if (t < introMs) {
            double fadeOut = t > READY_AT ? Math.max(0, 1 - (t - READY_AT) / 400.0) : 1;
            g.setColor(Ui.black((int) (150 * Math.max(0.35, fadeOut))));
            g.fillRect(0, 0, w, h);
            if (fadeOut > 0) {
                double in = Ui.easeOut(Math.min(1, t / 380.0));
                Composite saved = g.getComposite();
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) fadeOut));
                int me = app.mySlot;
                plate(g, 1 - me, (int) ((1 - in) * w), 150, w, false);
                plate(g, me, (int) (-(1 - in) * w), 420, w, true);
                double vs = Ui.easeOut(Math.min(1, Math.max(0, (t - 250) / 250.0)));
                if (vs > 0) {
                    Ui.outlined(g, "VS", w / 2.0, 355, (int) (52 * (1.6 - 0.6 * vs)), Ui.GOLD, new Color(60, 30, 0), 5f);
                }
                g.setComposite(saved);
            }
            if (t >= READY_AT) {
                double k = Ui.easeOut(Math.min(1, (t - READY_AT) / 200.0));
                Ui.outlined(g, "READY", w / 2.0, h * 0.42, (int) (40 * k), Color.WHITE, new Color(20, 30, 60), 5f);
            }
            return;
        }
        long f = t - introMs; // FIGHT!: 커졌다가 사라진다
        double k = Ui.easeOut(Math.min(1, f / 160.0));
        float alpha = (float) Math.max(0, 1 - Math.max(0, f - 350) / 350.0);
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        Ui.outlined(g, "FIGHT!", w / 2.0, h * 0.42, (int) (64 - 14 * k), new Color(255, 210, 70), new Color(110, 30, 0),
                6f);
        g.setComposite(saved);
    }

    // 시작 연출의 한 사람 판: 비스듬한 띠 + 캐릭터 정면 그림 + 닉네임·캐릭터 이름.
    private void plate(Graphics2D g, int slot, int dx, int cy, int w, boolean mine) {
        Color c = mine ? Ui.MINE : Ui.ENEMY;
        int hh = 70;
        Polygon band = new Polygon(new int[]{dx - 20, dx + w + 20, dx + w + 20, dx - 20},
                new int[]{cy - hh + (mine ? 14 : -14), cy - hh - (mine ? 14 : -14), cy + hh - (mine ? 14 : -14),
                        cy + hh + (mine ? 14 : -14)}, 4);
        g.setPaint(new GradientPaint(dx, 0, Ui.alpha(c.darker().darker(), 235), dx + w, 0, Ui.alpha(c.darker(), 235)));
        g.fill(band);
        g.setColor(Ui.alpha(Color.WHITE, 120));
        g.setStroke(new BasicStroke(2f));
        g.draw(band);
        g.setStroke(new BasicStroke(1f));
        GameData.Character ch = app.data.character(characters.get(slot));
        Sprites sprites = ch == null ? null : app.sprites(ch.id());
        int size = 128;
        int sx = mine ? dx + 26 : dx + w - 26 - size;
        if (sprites != null) {
            Graphics2D s = (Graphics2D) g.create();
            s.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            BufferedImage img = sprites.frame("front_idle", ms(), true);
            if (!mine) { // 상대는 가운데를 보게 좌우 반전
                s.drawImage(img, sx + size, cy - size / 2 - 6, -size, size, null);
            } else {
                s.drawImage(img, sx, cy - size / 2 - 6, size, size, null);
            }
            s.dispose();
        }
        int tx = mine ? sx + size + 10 : dx + 30;
        g.setFont(Ui.font(Font.BOLD, 22));
        String nick = names.get(slot);
        if (!mine) {
            tx = sx - 10 - g.getFontMetrics().stringWidth(nick);
        }
        g.setColor(Color.WHITE);
        g.drawString(nick, tx, cy + 2);
        if (ch != null) {
            g.setFont(Ui.font(Font.BOLD, 13));
            String sub = ch.name() + "  ·  " + ch.description();
            int sw = g.getFontMetrics().stringWidth(sub);
            g.setColor(Ui.alpha(Color.WHITE, 190));
            g.drawString(sub, mine ? tx : sx - 10 - sw, cy + 22);
        }
    }

    // 경기 끝 연출(캔버스 좌표).
    //   K.O.: 흰 번쩍임 → 전장이 어두워지고 → 사선 띠가 펼쳐지며 → 큰 글자가 꽂히고(잔상이 퍼짐) → 방사선 → 승패 리본.
    //   그 밖(시간 종료·기권): 같은 띠·글자에 승패를 크게, 까닭을 리본에.
    private void drawEnd(Graphics2D g, int w, int h) {
        if (endBig == null) {
            return;
        }
        long t = ms() - endAt;
        double cy = h * 0.45;
        Color c = endColor;
        Color deep = Ui.mix(c, Color.BLACK, 0.78);

        // 1) 전장이 어두워진다(가운데는 조금 덜)
        double dim = Ui.easeOut(Math.min(1, t / 350.0));
        g.setPaint(new RadialGradientPaint(w / 2f, (float) cy, h * 0.75f, new float[]{0f, 1f},
                new Color[]{Ui.black((int) (90 * dim)), Ui.black((int) (190 * dim))}));
        g.fillRect(0, 0, w, BattleScreen.VIEW_H);

        // 2) 방사선: 가운데에서 바깥으로 뻗어 나가며 사라진다(K.O.만)
        if (endKo && t > 120 && t < 900) {
            double p = (t - 120) / 780.0;
            Graphics2D r = (Graphics2D) g.create();
            r.setColor(Ui.alpha(Ui.mix(c, Color.WHITE, 0.4), (int) (200 * (1 - p))));
            for (int i = 0; i < 20; i++) {
                double a = i * Math.PI * 2 / 20 + (i % 2) * 0.09;
                double r0 = 70 + 260 * Ui.easeOut(p) * 0.55;
                double r1 = r0 + 60 + (i % 3) * 30;
                double wdt = 3.5 * (1 - p) + 0.5;
                r.setStroke(new BasicStroke((float) wdt, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                r.drawLine((int) (w / 2.0 + Math.cos(a) * r0), (int) (cy + Math.sin(a) * r0 * 0.8),
                        (int) (w / 2.0 + Math.cos(a) * r1), (int) (cy + Math.sin(a) * r1 * 0.8));
            }
            r.dispose();
        }

        // 3) 사선 띠: 세로로 펼쳐진다
        double open = Ui.easeOut(Math.min(1, Math.max(0, t - 40) / 200.0));
        if (open > 0) {
            int hh = (int) (46 * open);
            int skew = 16;
            Polygon band = new Polygon(new int[]{-10, w + 10, w + 10, -10},
                    new int[]{(int) cy - hh + skew, (int) cy - hh - skew, (int) cy + hh - skew, (int) cy + hh + skew}, 4);
            g.setPaint(new GradientPaint(0, 0, Ui.alpha(deep, 235), w / 2f, 0, Ui.alpha(Ui.mix(c, Color.BLACK, 0.55), 235),
                    true));
            g.fill(band);
            g.setStroke(new BasicStroke(2f));
            g.setColor(Ui.alpha(Ui.mix(c, Color.WHITE, 0.5), 230));
            g.drawLine(-10, (int) cy - hh + skew, w + 10, (int) cy - hh - skew);
            g.drawLine(-10, (int) cy + hh + skew, w + 10, (int) cy + hh - skew);
            g.setStroke(new BasicStroke(1f));
            g.setColor(Ui.alpha(c, 150));
            g.drawLine(-10, (int) cy - hh + skew - 6, w + 10, (int) cy - hh - skew - 6);
            g.drawLine(-10, (int) cy + hh + skew + 6, w + 10, (int) cy + hh - skew + 6);
        }

        // 4) 큰 글자: 크게 시작해 꽂히듯 작아지고(살짝 튕김), 잔상이 퍼지며 사라진다
        double slam = Math.min(1, t / 200.0);
        double size = endKo ? 84 : 64;
        double scale = slam < 1 ? 2.4 - 1.5 * Ui.easeOut(slam) : 1 + 0.08 * Math.exp(-(t - 200) / 90.0)
                * Math.cos((t - 200) / 40.0);
        if (t >= 200 && t < 650) {
            double p = (t - 200) / 450.0;
            Composite saved = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (0.55 * (1 - p))));
            slanted(g, endBig, w / 2.0, cy, size * (1 + 0.7 * p), Ui.alpha(c, 255), Ui.alpha(c, 255), deep, 0f);
            g.setComposite(saved);
        }
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, slam * 1.6)));
        slanted(g, endBig, w / 2.0, cy, size * scale, Ui.mix(c, Color.WHITE, 0.75), Ui.mix(c, Color.BLACK, 0.15),
                new Color(20, 8, 4), 9f);
        g.setComposite(saved);

        // 5) 흰 번쩍임(K.O.만)
        if (endKo && t < 180) {
            g.setColor(Ui.white((int) (220 * (1 - t / 180.0))));
            g.fillRect(0, 0, w, BattleScreen.VIEW_H);
        }

        // 6) 리본: 승패(K.O.) 또는 까닭
        if (endSmall != null && t > 380) {
            double k = Ui.easeOut(Math.min(1, (t - 380) / 220.0));
            g.setFont(Ui.font(Font.BOLD, 17));
            int tw = g.getFontMetrics().stringWidth(endSmall);
            int rw = (int) ((tw + 44) * k);
            int ry = (int) cy + 92; // 띠 아래, 조금 띄움
            if (rw > 4) {
                Polygon ribbon = new Polygon(new int[]{w / 2 - rw / 2, w / 2 + rw / 2, w / 2 + rw / 2 + 10,
                        w / 2 + rw / 2, w / 2 - rw / 2, w / 2 - rw / 2 - 10},
                        new int[]{ry - 15, ry - 15, ry, ry + 15, ry + 15, ry}, 6);
                g.setColor(Ui.alpha(deep, 240));
                g.fill(ribbon);
                g.setColor(Ui.alpha(c, 230));
                g.setStroke(new BasicStroke(1.5f));
                g.draw(ribbon);
                g.setStroke(new BasicStroke(1f));
            }
            Composite s2 = g.getComposite();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) k));
            Ui.outlined(g, endSmall, w / 2.0, ry, 17, Color.WHITE, new Color(10, 10, 20), 3f);
            g.setComposite(s2);
        }
    }

    // 기울어진 굵은 글자: 위→아래 그라데이션 채움, 두꺼운 어두운 테두리 + 얇은 밝은 안쪽 선.
    private static void slanted(Graphics2D g, String s, double cx, double cy, double size, Color top, Color bottom,
                                Color edge, float stroke) {
        if (size <= 0 || s.isEmpty()) {
            return;
        }
        TextLayout tl = new TextLayout(s, Ui.font(Font.BOLD | Font.ITALIC, (float) size), g.getFontRenderContext());
        double tw = tl.getAdvance();
        double asc = tl.getAscent() - tl.getDescent();
        AffineTransform at = AffineTransform.getTranslateInstance(cx - tw / 2, cy + asc / 2);
        at.shear(-0.12, 0);
        Shape shape = tl.getOutline(at);
        Graphics2D o = (Graphics2D) g.create();
        o.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (stroke > 0) {
            o.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            o.setColor(edge);
            o.draw(shape);
        }
        o.setPaint(new GradientPaint(0, (float) (cy - asc / 2), top, 0, (float) (cy + asc / 2), bottom));
        o.fill(shape);
        if (stroke > 0) {
            o.setStroke(new BasicStroke(1.2f));
            o.setColor(Ui.white(150));
            o.draw(shape);
        }
        o.dispose();
    }
}
