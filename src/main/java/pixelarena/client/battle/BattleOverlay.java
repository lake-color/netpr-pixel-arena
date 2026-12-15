package pixelarena.client.battle;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RadialGradientPaint;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import pixelarena.client.ClientMain;
import pixelarena.client.Outcome;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Draw;
import pixelarena.common.Game;
import pixelarena.common.GameData;

// 대전 화면 위 연출(보기 전용)
// - 시작: 매칭 완료! → 두 사람 컷인 띠(CutinRenderer) + 닉네임 + VS → READY → 3, 2, 1 → FIGHT!(구운 글자)
// - 상대 체력 막대, 피해 숫자, 흔들림
// - 붉은 가장자리(맞을 때·위험할 때)
// - 끝: 어두워짐 + 구운 문구(K.O. / 승리 / 패배 / 무승부)가 한 번 쓸고 들어옴 + 리본
// - drawWorld = 전장 좌표, drawCanvas = 캔버스 좌표
final class BattleOverlay {
    private static final long MATCHED_MS = 1500; // '매칭 완료!' 뒤에 띠가 들어옴
    private static final long COUNT_MS = 1000; // READY, 3, 2, 1 한 칸씩, 끝(introMs)에 FIGHT!
    private static final long FIGHT_SHOW_MS = 700;
    private static final long NUMBER_MS = 800;
    private static final long SHAKE_MS = 260;
    private static final long HURT_MS = 450;
    private static final long TRAIL_DELAY_MS = 350; // 깎인 체력이 머무는 시간
    private static final double BAKED_SCALE = 3; // 구운 글자 배율

    private record Number(double x, double y, int amount, boolean onMe, long at) {
    }

    private final ClientMain app;
    private final CutinRenderer cutins;
    private final List<Number> numbers = new ArrayList<>();
    private long startMs;
    private int introMs;
    private long lastTick = -1;
    private final int[] lastHealth = {-1, -1}; // 체력 + 보호막
    private final double[] trail = {-1, -1}; // 막대 뒤 깎인 자리(비율)
    private final long[] trailHoldUntil = new long[2];
    private long shakeAt = Long.MIN_VALUE / 2;
    private double shakePower;
    private long hurtAt = Long.MIN_VALUE / 2;
    private Outcome end; // null = 안 끝남
    private boolean endKo; // K.O.: 크게 흔들림
    private String endSmall; // 리본 글자
    private long endAt;

    BattleOverlay(ClientMain app, CutinRenderer cutins) {
        this.app = app;
        this.cutins = cutins;
    }

    // 닉네임·캐릭터는 ClientMain 에서
    void start(int introMs) {
        this.introMs = introMs;
        startMs = Draw.millis();
        numbers.clear();
        lastTick = -1;
        lastHealth[0] = lastHealth[1] = -1;
        trail[0] = trail[1] = -1;
        end = null;
        hurtAt = shakeAt = Long.MIN_VALUE / 2;
    }

    // ko = 쓰러짐(K.O. + 승패 리본), 아니면 승패 + 까닭 리본
    void finish(Outcome outcome, boolean ko, String small) {
        end = outcome;
        endKo = ko;
        endSmall = small;
        endAt = ms();
        if (ko) { // 쓰러지면 크게 흔들림
            shakeAt = endAt;
            shakePower = 9;
        }
    }

    private long ms() {
        return Draw.millis() - startMs;
    }

    // READY 시각: 끝에서 4칸 앞
    private long readyAt() {
        return introMs - 4 * COUNT_MS;
    }

    // 시작 연출 단계: 0 매칭·띠, 1 READY, 2~4 = 3·2·1, 5 FIGHT!(전투)
    int introStage() {
        long t = ms();
        if (t >= introMs) return 5;
        return t < readyAt() ? 0 : 1 + (int) ((t - readyAt()) / COUNT_MS);
    }

    // 시작 연출 중(전투 멈춤)
    boolean intro() {
        return ms() < introMs;
    }

    // 새 상태: 피해 숫자, 내가 맞으면 흔들림·붉은 가장자리
    void observe(Game.Snapshot snap, int me) {
        if (snap.tick() == lastTick) return;
        lastTick = snap.tick();
        long now = ms();
        for (Game.PlayerView p : snap.players()) {
            int s = p.slot();
            int health = p.hp() + p.shield();
            if (lastHealth[s] >= 0 && health < lastHealth[s]) {
                int dmg = lastHealth[s] - health;
                boolean onMe = s == me;
                numbers.add(new Number(Game.viewX(me, p.x()), Game.viewY(me, p.y()) - 6, dmg, onMe,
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

    // 흔들림(px), 점점 줄어듦
    double shakeX() {
        long t = ms() - shakeAt;
        return t >= SHAKE_MS ? 0 : Math.sin(t * 0.9) * shakePower * (1 - t / (double) SHAKE_MS);
    }

    double shakeY() {
        long t = ms() - shakeAt;
        return t >= SHAKE_MS ? 0 : Math.cos(t * 1.3) * shakePower * 0.6 * (1 - t / (double) SHAKE_MS);
    }

    // 깎인 자리: 잠시 머문 뒤 줄어듦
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
            Color fill = n.onMe() ? Colors.DMG_ON_ME : n.amount() >= 15 ? Colors.DMG_BIG : Color.WHITE;
            Graphics2D c = Draw.layer(g, (1 - t) * 1.6);
            Draw.outlined(c, String.valueOf(n.amount()), n.x() + (n.onMe() ? -8 : 8) * t, n.y() - 26 * t, size, fill,
                    Colors.DMG_EDGE, 3f);
            c.dispose();
        }
    }

    // ===== 캔버스 위: 상대 막대, 붉은 가장자리, 시작·끝 문구 =====

    void drawCanvas(Graphics2D g, Game.Snapshot snap, int me) {
        int w = BattleScreen.VIEW_W;
        int arenaH = BattleScreen.ARENA_H;
        Game.PlayerView mine = snap.player(me);
        Game.PlayerView foe = snap.player(1 - me);
        drawVignette(g, w, arenaH, mine);
        if (!intro()) drawEnemyBar(g, foe, me, w);
        drawIntro(g, w, BattleScreen.VIEW_H);
        drawEnd(g, w, arenaH);
    }

    private void drawVignette(Graphics2D g, int w, int h, Game.PlayerView mine) {
        long since = ms() - hurtAt;
        double hurt = since < HURT_MS ? 1 - since / (double) HURT_MS : 0;
        double low = 0;
        if (mine != null && mine.hp() > 0 && mine.hp() <= mine.maxHp() * 0.3) { // 위험: 천천히 깜빡임
            low = 0.35 + 0.25 * Math.sin(ms() / 260.0);
        }
        double a = Math.max(hurt * 0.85, low);
        if (a <= 0.01) return;
        g.setPaint(new RadialGradientPaint(w / 2f, h / 2f, Math.max(w, h) * 0.62f, new float[]{0.55f, 1f},
                new Color[]{Draw.alpha(Colors.HURT, 0), Draw.alpha(Colors.HURT, (int) (150 * a))}));
        g.fillRect(0, 0, w, h);
    }

    // 상대 체력: 위 가운데 막대(판 + 막대 바탕 = 구운 그림 ui/battle/foe_bar.png, (75, 3) 234×28)
    private void drawEnemyBar(Graphics2D g, Game.PlayerView foe, int me, int w) {
        int bw = 220;
        int bx = (w - bw) / 2;
        int by = 6;
        Draw.drawImage(g, app.assets.image("ui/battle/foe_bar.png"), bx - 7, by - 3, bw + 14, 28, false);
        String name = app.match.names.get(1 - me);
        g.setFont(Draw.font(Font.BOLD, 9));
        g.setColor(Colors.TEXT);
        g.drawString(name, bx, by + 8);
        int barY = by + 11;
        int barH = 8;
        if (foe == null) { // 숨음: 위치·체력 안 옴
            g.setColor(Colors.MUTED);
            Draw.text(g, "???", bx + bw, by + 8, Draw.RIGHT);
            return;
        }
        double ratio = foe.hpRatio();
        double tr = trail(foe.slot(), ratio);
        g.setColor(Colors.FOE_TRAIL);
        g.fillRect(bx, barY, (int) (bw * tr), barH);
        g.setPaint(new GradientPaint(0, barY, Colors.FOE_HP_TOP, 0, barY + barH, Colors.FOE_HP_BOTTOM));
        g.fillRect(bx, barY, (int) (bw * ratio), barH);
        if (foe.shield() > 0) {
            g.setColor(Colors.FOE_SHIELD);
            g.fillRect(bx, barY, (int) (bw * foe.shieldRatio()), 2);
        }
        g.setColor(Draw.black(140));
        g.drawRect(bx, barY, bw - 1, barH - 1);
        String hp = foe.hp() + " / " + foe.maxHp();
        g.setColor(Colors.MUTED);
        Draw.text(g, hp, bx + bw, by + 8, Draw.RIGHT);
    }

    // 시작 연출: 매칭 완료! → 두 사람 띠(위 상대, 아래 나) + 닉네임 + VS → READY 에서 띠가 빠짐 → 3, 2, 1 → FIGHT!
    private void drawIntro(Graphics2D g, int w, int h) {
        long t = ms();
        if (introMs <= 0 || t > introMs + FIGHT_SHOW_MS) return;
        double cy = h * 0.42;
        if (t >= introMs) { // FIGHT!: 커졌다 사라짐(64 → 50 크기)
            long f = t - introMs;
            double k = Draw.easeOut(Math.min(1, f / 160.0));
            text(g, "fight", w / 2.0, cy, (64 - 14 * k) / 64, 1 - Math.max(0, f - 350) / 350.0);
            return;
        }
        double out = t > readyAt() ? Math.min(1, (t - readyAt()) / 400.0) : 0; // 띠 빠짐 0 → 1
        g.setColor(Draw.black((int) (150 * Math.max(0.35, 1 - out))));
        g.fillRect(0, 0, w, h);
        long band = t - MATCHED_MS; // 띠가 들어온 뒤
        if (band < 0) {
            text(g, "matched", w / 2.0, cy, Draw.easeOut(Math.min(1, t / 200.0)), 1);
            return;
        }
        if (out < 1) {
            cutins.drawIntro(g, app.match.characterIds, app.match.slot, (int) band, out);
            double in = Draw.easeOut(Math.min(1, band / 380.0));
            Graphics2D c = Draw.layer(g, 1 - out);
            int mine = app.match.slot;
            nameplate(c, 1 - mine, (int) ((1 - in) * w), 150, w, false);
            nameplate(c, mine, (int) (-(1 - in) * w), 420, w, true);
            c.dispose();
            double vs = Draw.easeOut(Math.min(1, Math.max(0, (band - 250) / 250.0)));
            if (vs > 0) text(g, "vs", w / 2.0, 355, 1.6 - 0.6 * vs, 1 - out);
        }
        int stage = introStage();
        if (stage == 0) return;
        long since = (t - readyAt()) % COUNT_MS; // 지금 글자가 뜬 뒤
        String name = stage == 1 ? "ready" : "count_" + (5 - stage);
        double scale = stage == 1 ? 1.5 : 1; // READY 는 숫자와 비슷한 크기로
        text(g, name, w / 2.0, cy, scale * Draw.easeOut(Math.min(1, since / 200.0)), 1);
    }

    // 닉네임 + '캐릭터 · 설명'(나 = 왼쪽 정렬, 상대 = 오른쪽 정렬), dx = 미끄러져 들어옴
    private void nameplate(Graphics2D g, int slot, int dx, int cy, int w, boolean mine) {
        GameData.Character ch = app.data.character(app.match.characterIds.get(slot));
        int x = dx + (mine ? 24 : w - 24);
        double align = mine ? Draw.LEFT : Draw.RIGHT;
        Draw.shadowText(g, app.match.names.get(slot), x, cy + 2, Color.WHITE, 22, align);
        Draw.shadowText(g, ch.name() + "  ·  " + ch.description(), x, cy + 22, Draw.white(190), 13, align);
    }

    // 구운 글자(ui/battle/<name>.png) 가운데 (cx, cy), 배율 scale(1 = 구운 크기)
    private void text(Graphics2D g, String name, double cx, double cy, double scale, double alpha) {
        BufferedImage img = app.assets.image("ui/battle/" + name + ".png");
        if (img == null || scale <= 0 || alpha <= 0) return;
        double w = img.getWidth() / BAKED_SCALE * scale;
        double h = img.getHeight() / BAKED_SCALE * scale;
        Graphics2D c = Draw.layer(g, alpha);
        Draw.drawImage(c, img, cx - w / 2, cy - h / 2, w, h, false);
        c.dispose();
    }

    // 경기 끝: 큰 문구가 왼쪽에서 쓸고 들어와 가운데 멈춤 → 리본(승패 또는 까닭)
    private void drawEnd(Graphics2D g, int w, int h) {
        if (end == null) return;
        long t = ms() - endAt;
        double cy = h * 0.45;
        Color c = end.endColor;
        Color deep = Draw.mix(c, Color.BLACK, 0.78);
        double dim = Draw.easeOut(Math.min(1, t / 350.0)); // 가운데 옅게, 가장자리 짙게 어두워짐
        g.setPaint(new RadialGradientPaint(w / 2f, (float) cy, h * 0.75f, new float[]{0f, 1f},
                new Color[]{Draw.black((int) (90 * dim)), Draw.black((int) (190 * dim))}));
        g.fillRect(0, 0, w, BattleScreen.VIEW_H);
        double in = Draw.easeOut(Math.min(1, t / 260.0));
        String name = "end_" + (endKo ? "ko_" : "") + end.name().toLowerCase();
        text(g, name, w / 2.0 - (1 - in) * w, cy, 1, 1);

        if (endSmall != null && t > 380) {
            double k = Draw.easeOut(Math.min(1, (t - 380) / 220.0));
            g.setFont(Draw.font(Font.BOLD, 17));
            int tw = g.getFontMetrics().stringWidth(endSmall);
            int rw = (int) ((tw + 44) * k);
            int ry = (int) cy + 92;
            if (rw > 4) {
                Polygon ribbon = new Polygon(new int[]{w / 2 - rw / 2, w / 2 + rw / 2, w / 2 + rw / 2 + 10,
                        w / 2 + rw / 2, w / 2 - rw / 2, w / 2 - rw / 2 - 10},
                        new int[]{ry - 15, ry - 15, ry, ry + 15, ry + 15, ry}, 6);
                g.setColor(Draw.alpha(deep, 240));
                g.fill(ribbon);
                g.setColor(Draw.alpha(c, 230));
                g.setStroke(new BasicStroke(1.5f));
                g.draw(ribbon);
                g.setStroke(new BasicStroke(1f));
            }
            Graphics2D text = Draw.layer(g, k);
            Draw.outlined(text, endSmall, w / 2.0, ry, 17, Color.WHITE, Colors.TEXT_EDGE, 3f);
            text.dispose();
        }
    }
}
