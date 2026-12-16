package arena.client.battle;

import static arena.client.battle.BattleScreen.ARENA_H;
import static arena.client.battle.BattleScreen.H;
import static arena.client.battle.BattleScreen.W;

import arena.client.ui.Assets;
import arena.client.ui.Screen;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;

// 전장 위에 덮는 연출(대전 캔버스 384×720 좌표)
// - 궁극기 컷인: 기운 띠 + 캐릭터 그림(혼자 쓰면 띠 하나, 둘 다 쓰면 위아래 두 줄)
// - 시작: 매칭 완료! → 두 사람 띠·닉네임·VS → READY → 3, 2, 1 → FIGHT!
// - 끝: 어두워짐 + 큰 문구 + 리본
// - 붉은 가장자리: 맞았을 때, 체력이 적을 때
final class Overlay {
    private static final int COUNT_MS = 1000; // READY, 3, 2, 1 한 칸
    private static final int TILT = 30; // 띠 기울기(도)
    private static final double BAND_LENGTH = 1000;
    private static final double BAND_CENTER_Y = 312; // 전장 가운데
    private static final double SLIDE_IN_MS = 220; // 띠가 쓸고 들어오는 시간
    private static final double TITLE_Y = H * 0.42; // 큰 글자(READY, 3 …) 세로 자리

    private final Net.MatchStart start;
    private final int me;
    private final GameData data;

    Overlay(Net.MatchStart start, GameData data) {
        this.start = start;
        this.me = start.slot();
        this.data = data;
    }

    private long readyAt() {
        return start.introMs() - 4L * COUNT_MS;
    }

    // 시작 연출 단계: 0 매칭·띠, 1 READY, 2·3·4 = 3·2·1, 5 FIGHT!(전투 중)
    int introStep(long t) {
        if (t >= start.introMs()) return 5;
        if (t < readyAt()) return 0;
        return 1 + (int) ((t - readyAt()) / COUNT_MS);
    }

    // ===== 궁극기 컷인 =====

    // 정지가 끝나기 220ms 전부터 띠가 빠져나감
    void ultimate(Graphics2D g, Game.Snapshot snap) {
        double leaving = Math.max(0, 1 - snap.freezeLeftMs() / 220.0);
        g.setColor(Assets.color("black", 120 * (1 - leaving) / 255.0));
        g.fillRect(0, 0, W, H);
        bands(g, snap.cutins(), leaving, false);
    }

    // ===== 시작 =====

    void intro(Graphics2D g, long t) {
        int introMs = start.introMs();
        if (introMs <= 0 || t > introMs + 700) return;
        if (t >= introMs) { // FIGHT!
            long f = t - introMs;
            double scale = 1 - 14 / 64.0 * Screen.easeOut(f, 160); // 조금 줄어듦
            double alpha = 1 - Math.max(0, f - 350) / 350.0; // 0.35초 뒤부터 사라짐
            bakedText(g, "fight", W / 2.0, TITLE_Y, scale, alpha);
            return;
        }
        double leaving = t > readyAt() ? Math.min(1, (t - readyAt()) / 400.0) : 0; // READY 부터 띠가 빠짐
        g.setColor(Assets.color("black", 150 * Math.max(0.35, 1 - leaving) / 255.0));
        g.fillRect(0, 0, W, H);
        long sinceVersus = t - 1500; // 매칭 완료! 1.5초 뒤 두 사람 띠
        if (sinceVersus < 0) {
            bakedText(g, "matched", W / 2.0, TITLE_Y, Screen.easeOut(t, 200), 1);
            return;
        }
        if (leaving < 1) versus(g, sinceVersus, leaving);
        int step = introStep(t);
        if (step == 0) return;
        long sinceStep = (t - readyAt()) % COUNT_MS;
        String name = step == 1 ? "ready" : "count_" + (5 - step);
        bakedText(g, name, W / 2.0, TITLE_Y, (step == 1 ? 1.5 : 1) * Screen.easeOut(sinceStep, 200), 1);
    }

    // 두 사람 띠(위 상대, 아래 나) + 닉네임이 양옆에서 들어옴 + VS
    private void versus(Graphics2D g, long t, double leaving) {
        List<String> ids = start.characterIds();
        List<Game.CutinView> both = List.of(new Game.CutinView(1 - me, ids.get(1 - me), (int) t),
                new Game.CutinView(me, ids.get(me), (int) t));
        bands(g, both, leaving, true);
        double slide = 1 - Screen.easeOut(t, 380);
        Graphics2D c = Screen.withAlpha(g, 1 - leaving);
        nameplate(c, 1 - me, W - 24 + (int) (slide * W), 150, 1);
        nameplate(c, me, 24 - (int) (slide * W), 420, 0);
        c.dispose();
        double vs = Screen.easeOut(t - 250, 250);
        if (vs > 0) bakedText(g, "vs", W / 2.0, 355, 1.6 - 0.6 * vs, 1 - leaving);
    }

    // 닉네임 + '캐릭터 · 설명', align 0 = 왼쪽 정렬(나), 1 = 오른쪽 정렬(상대)
    private void nameplate(Graphics2D g, int slot, int x, int y, double align) {
        GameData.Character ch = data.character(start.characterIds().get(slot));
        Screen.shadowText(g, start.nicknames().get(slot), x, y + 2, Assets.color("white"), 22, align);
        Screen.shadowText(g, ch.name() + "  ·  " + ch.description(), x, y + 22, Assets.color("white", 190 / 255.0), 13, align);
    }

    // ===== 끝 =====

    // 어두워짐 → 큰 문구가 왼쪽에서 쓸고 들어옴 → 리본(승패나 끝난 까닭)
    void end(Graphics2D g, long t, String outcome, boolean ko, String ribbonText) {
        double cy = ARENA_H * 0.45;
        double dim = Screen.easeOut(t, 350);
        g.setPaint(new RadialGradientPaint(W / 2f, (float) cy, ARENA_H * 0.75f, new float[]{0f, 1f},
                new Color[]{Assets.color("black", 90 * dim / 255.0), Assets.color("black", 190 * dim / 255.0)}));
        g.fillRect(0, 0, W, H);
        double x = W / 2.0 - (1 - Screen.easeOut(t, 260)) * W;
        bakedText(g, "end_" + (ko ? "ko_" : "") + outcome, x, cy, 1, 1);
        if (t > 380) ribbon(g, ribbonText, Assets.color(outcome + "_end"), cy + 92, Screen.easeOut(t - 380, 220));
    }

    // 가운데서 양옆으로 펼쳐지는 리본(open 0 → 1) + 글자
    private static void ribbon(Graphics2D g, String text, Color color, double y, double open) {
        g.setFont(Assets.font(17, true));
        int width = (int) ((g.getFontMetrics().stringWidth(text) + 44) * open);
        int cy = (int) y;
        int left = W / 2 - width / 2;
        int right = W / 2 + width / 2;
        if (width > 4) {
            Polygon shape = new Polygon(new int[]{left, right, right + 10, right, left, left - 10},
                    new int[]{cy - 15, cy - 15, cy, cy + 15, cy + 15, cy}, 6);
            Color dark = new Color((int) (color.getRed() * 0.22), (int) (color.getGreen() * 0.22), (int) (color.getBlue() * 0.22), 240);
            g.setColor(dark);
            g.fill(shape);
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 230));
            g.setStroke(new BasicStroke(1.5f));
            g.draw(shape);
            g.setStroke(new BasicStroke(1f));
        }
        Graphics2D c = Screen.withAlpha(g, open);
        Screen.outlinedText(c, text, W / 2.0, cy, 17, Assets.color("white"), Assets.color("text_edge"), 3f);
        c.dispose();
    }

    // ===== 붉은 가장자리 =====

    // hurt = 맞은 직후 1 → 0, 체력 30% 이하면 천천히 깜빡임
    static void redEdge(Graphics2D g, Game.PlayerView mine, double hurt, long now) {
        double lowHp = 0;
        if (mine != null && mine.hp() > 0 && mine.hp() <= mine.maxHp() * 0.3) lowHp = 0.35 + 0.25 * Math.sin(now / 260.0);
        double strength = Math.max(hurt * 0.85, lowHp);
        if (strength <= 0.01) return;
        g.setPaint(new RadialGradientPaint(W / 2f, ARENA_H / 2f, Math.max(W, ARENA_H) * 0.62f, new float[]{0.55f, 1f},
                new Color[]{Assets.color("hurt", 0), Assets.color("hurt", 150 * strength / 255.0)}));
        g.fillRect(0, 0, W, ARENA_H);
    }

    // ===== 띠 =====

    // leaving = 빠져나가는 정도 0 → 1, firstFrameOnly = 그림 첫 장만(시작 연출)
    private void bands(Graphics2D g, List<Game.CutinView> cuts, double leaving, boolean firstFrameOnly) {
        if (cuts.isEmpty()) return;
        Rectangle area = new Rectangle(0, 60, W, 504); // 띠가 보이는 칸
        if (cuts.size() == 1) {
            Game.CutinView c = cuts.get(0);
            boolean mine = c.slot() == me; // 내 것은 왼쪽 아래 → 오른쪽 위로 기움, 상대 것은 반대
            int angle = mine ? -TILT : TILT;
            String art = mine ? "solo" : "solo_foe";
            band(g, c, area, BAND_CENTER_Y, angle, 240, mine, leaving, art, firstFrameOnly);
        } else {
            double gap = 103 / Math.cos(Math.toRadians(TILT)); // 띠 둘(200px + 사이 6px)의 중심이 떨어진 거리의 절반
            for (Game.CutinView c : cuts.subList(cuts.size() - 2, cuts.size())) {
                boolean mine = c.slot() == me;
                band(g, c, area, BAND_CENTER_Y + (mine ? gap : -gap), -TILT, 200, mine, leaving, "solo", firstFrameOnly);
            }
            Graphics2D line = bandSpace(g, area, BAND_CENTER_Y, -TILT, 0); // 두 띠 사이 흰 선
            line.setColor(Assets.color("white", 1 - leaving));
            line.fillRect(-500, -2, 1000, 4);
            line.dispose();
        }
        int newest = cuts.get(cuts.size() - 1).ageMs();
        if (newest >= SLIDE_IN_MS) return;
        g.setColor(Assets.color("white", 160 * (1 - newest / SLIDE_IN_MS) / 255.0)); // 새 컷인 번쩍
        g.fill(area);
    }

    // 컷인 띠 하나: 띠 바탕 + 집중선 → 캐릭터 그림 → 위아래 흰 선
    // 내 것은 왼쪽에서 들어와 오른쪽으로 빠지고, 상대 것은 반대
    private void band(Graphics2D g, Game.CutinView c, Rectangle area, double cy, int angle, double thick, boolean mine,
                      double leaving, String art, boolean firstFrameOnly) {
        int side = mine ? 1 : -1;
        double entering = 1 - Screen.easeOut(c.ageMs(), SLIDE_IN_MS); // 1 → 0
        double slide = side * 520 * (leaving - entering); // 520 = 화면 밖까지 밀어낼 거리
        String dir = "characters/" + c.characterId() + "/cutin/";
        Graphics2D b = bandSpace(g, area, cy, angle, slide);
        b.clip(new Rectangle2D.Double(-BAND_LENGTH / 2, -thick / 2, BAND_LENGTH, thick));
        Screen.fit(b, dir + "band.png", -BAND_LENGTH / 2, -thick / 2, BAND_LENGTH, thick);
        speedLines(b, c.ageMs() * side, thick);
        b.dispose();
        // 캐릭터 그림: 120ms 마다 다음 장, 마지막 장에서 멈춤. 띠 240px 기준 1.5배로 미리 기울여 구워 둠
        BufferedImage img = keyframe(dir + "tilt/" + art + "_", firstFrameOnly ? 0 : c.ageMs() / 120);
        if (img != null) {
            double scale = thick / 240 / 1.5;
            double rad = Math.toRadians(angle);
            Graphics2D d = (Graphics2D) g.create();
            d.clip(area);
            d.translate(W / 2.0 + Math.cos(rad) * slide, cy + Math.sin(rad) * slide);
            d.scale(scale, scale);
            d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            d.drawImage(img, -img.getWidth() / 2, -img.getHeight() / 2, null);
            d.dispose();
        }
        b = bandSpace(g, area, cy, angle, slide);
        b.setColor(Assets.color("white"));
        b.fillRect((int) (-BAND_LENGTH / 2), (int) (-thick / 2), (int) BAND_LENGTH, 3);
        b.fillRect((int) (-BAND_LENGTH / 2), (int) (thick / 2) - 3, (int) BAND_LENGTH, 3);
        b.dispose();
    }

    // <prefix>1.png 부터 index+1 번째, 장이 모자라면 마지막 장
    private static BufferedImage keyframe(String prefix, int index) {
        BufferedImage img = null;
        for (int n = 1; n <= index + 1; n++) {
            BufferedImage next = Assets.image(prefix + n + ".png");
            if (next == null) break;
            img = next;
        }
        return img;
    }

    // 띠 기준 좌표로 바꾼 복사본: 띠 가운데가 원점, 띠 방향이 x 축
    private static Graphics2D bandSpace(Graphics2D g, Rectangle area, double cy, int angle, double slide) {
        Graphics2D c = (Graphics2D) g.create();
        c.clip(area);
        c.translate(W / 2.0, cy);
        c.rotate(Math.toRadians(angle));
        c.translate(slide, 0);
        return c;
    }

    // 집중선 3겹(그림 한 장에 세로로 3줄): 겹마다 다른 속도로 흐르고 끝에서 이어짐
    private static void speedLines(Graphics2D g, double travel, double thick) {
        BufferedImage lines = Assets.image("ui/battle/speed_lines.png");
        if (lines == null) return;
        double[] speeds = {0.8, 1.1, 1.4}; // px/ms
        int rowH = lines.getHeight() / speeds.length;
        for (int i = 0; i < speeds.length; i++) {
            BufferedImage row = lines.getSubimage(0, i * rowH, lines.getWidth(), rowH);
            double x = Math.floorMod((long) (travel * speeds[i]), (long) BAND_LENGTH) - BAND_LENGTH / 2;
            Screen.fit(g, row, x, -thick / 2, BAND_LENGTH, thick);
            Screen.fit(g, row, x - BAND_LENGTH, -thick / 2, BAND_LENGTH, thick);
        }
    }

    // ===== 구운 글자 =====

    // 구운 글자(ui/battle/<name>.png): 그림이 3배 크기라 scale 1 = 1/3 로 그림, (cx, cy) = 가운데
    private static void bakedText(Graphics2D g, String name, double cx, double cy, double scale, double alpha) {
        BufferedImage img = Assets.image("ui/battle/" + name + ".png");
        if (img == null || scale <= 0 || alpha <= 0) return;
        double w = img.getWidth() / 3.0 * scale;
        double h = img.getHeight() / 3.0 * scale;
        Graphics2D c = Screen.withAlpha(g, alpha);
        c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        c.drawImage(img, (int) Math.round(cx - w / 2), (int) Math.round(cy - h / 2), (int) Math.round(w), (int) Math.round(h), null);
        c.dispose();
    }
}
