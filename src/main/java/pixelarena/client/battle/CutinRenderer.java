package pixelarena.client.battle;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Draw;
import pixelarena.common.Game;

// 궁극기 컷인 + 시작 연출 띠
// - 기운 띠 위에 미리 기울여 구운 키프레임(assets/characters/<id>/cutin/tilt/)을 차례로
//   - solo_<n> = 내 것(-30도), solo_foe_<n> = 상대 것(+30도), 둘 다 = solo 를 5/6 로 줄여 씀
// - 대전 시작 때 두 캐릭터 것만 읽어 둠
final class CutinRenderer {
    private final ClientMain app;
    private final Map<String, List<BufferedImage>> tilted = new HashMap<>(); // "<id>/<solo|solo_foe>" → 키프레임

    CutinRenderer(ClientMain app) {
        this.app = app;
    }

    // 새 대전: 두 캐릭터 그림만 읽음(이전 캐릭터 것은 버림, 장당 수 MB)
    void load(List<String> characterIds) {
        tilted.clear();
        for (String id : characterIds) {
            for (String mode : new String[]{"solo", "solo_foe"}) {
                tilted.computeIfAbsent(id + "/" + mode, k -> readFrames(id, mode));
            }
        }
    }

    // tilt/<mode>_1.png, _2.png …, 없으면 빈 목록
    private List<BufferedImage> readFrames(String id, String mode) {
        List<BufferedImage> frames = new ArrayList<>();
        String dir = app.data.character(id).art() + "/cutin/tilt/" + mode + "_";
        for (BufferedImage img; (img = app.assets.readImage(dir + (frames.size() + 1) + ".png")) != null; ) {
            frames.add(img);
        }
        return frames;
    }

    // ===== 컷신 =====
    // - 화면 세로 70%, 혼자 = 30도 띠 하나, 둘 다 = 위(상대)·아래(나) 반씩

    // - 중심 = 전장 중앙선(y 312) → y 60 ~ 564
    private static final double CUT_CENTER_Y = BattleScreen.WALL_Y + Game.FIELD_HEIGHT / 2.0; // 312
    private static final int CUT_TOP = (int) (CUT_CENTER_Y - BattleScreen.VIEW_H * 0.35);    // 60
    private static final int CUT_BOTTOM = (int) (CUT_CENTER_Y + BattleScreen.VIEW_H * 0.35); // 564
    private static final double CUT_IN_MS = 220; // 들어오는 시간
    private static final double CUT_OUT_MS = 220; // 빠지는 시간
    private static final double BAND_THICK = 240; // 띠 두께
    private static final double BAND_PAIR_THICK = 200; // 둘 다 쓸 때 띠 두께
    private static final double CUTIN_FRAME_MS = 120; // 키프레임 한 장, 마지막 장은 유지
    private static final int ANGLE = 30; // 띠 기울기(혼자: 내 것 -30, 상대 +30 / 둘 다: -30)
    private static final double BAKED_SCALE = 1.5; // 구운 키프레임 배율

    // 궁극기 컷인(EDT, 캔버스 좌표)
    void draw(Graphics2D g, Game.Snapshot snap, int me) {
        double out = Math.max(0, 1 - snap.freezeLeftMs() / CUT_OUT_MS); // 0 → 1 빠짐
        g.setColor(Draw.black((int) (120 * (1 - out))));
        g.fillRect(0, 0, BattleScreen.VIEW_W, BattleScreen.VIEW_H);
        drawBands(g, snap.cutins(), me, out, false);
    }

    // 시작 연출: 두 사람 띠(둘 다 쓸 때와 같은 모양), 키프레임은 첫 장에 멈춤, ageMs = 띠가 들어온 뒤
    void drawIntro(Graphics2D g, List<String> characterIds, int me, int ageMs, double out) {
        drawBands(g, List.of(new Game.CutinView(1 - me, characterIds.get(1 - me), ageMs),
                new Game.CutinView(me, characterIds.get(me), ageMs)), me, out, true);
    }

    // firstOnly = 키프레임 첫 장만(시작 연출)
    private void drawBands(Graphics2D g, List<Game.CutinView> cuts, int me, double out, boolean firstOnly) {
        Rectangle area = new Rectangle(0, CUT_TOP, BattleScreen.VIEW_W, CUT_BOTTOM - CUT_TOP);
        int newest = cuts.get(cuts.size() - 1).ageMs();
        if (cuts.size() == 1) {
            Game.CutinView c = cuts.get(0);
            boolean mine = c.slot() == me;
            // 내 것은 왼쪽 아래 → 오른쪽 위, 상대는 반대
            drawCutin(g, c, area, BattleScreen.VIEW_W / 2.0, CUT_CENTER_Y, mine ? -ANGLE : ANGLE, BAND_THICK, mine ? 1 : -1,
                    out, mine ? "solo" : "solo_foe", firstOnly);
        } else {
            // 둘 다: 띠 두 개, 사이를 흰 선으로
            double offset = (BAND_PAIR_THICK + 6) / 2 / Math.cos(Math.toRadians(ANGLE)); // 띠 중심 거리의 절반
            for (Game.CutinView c : cuts.subList(cuts.size() - 2, cuts.size())) {
                boolean mine = c.slot() == me;
                double cy = CUT_CENTER_Y + (mine ? offset : -offset);
                drawCutin(g, c, area, BattleScreen.VIEW_W / 2.0, cy, -ANGLE, BAND_PAIR_THICK, mine ? 1 : -1, out, "solo",
                        firstOnly);
            }
            Graphics2D d = (Graphics2D) g.create();
            d.clip(area);
            d.translate(BattleScreen.VIEW_W / 2.0, CUT_CENTER_Y);
            d.rotate(Math.toRadians(-ANGLE));
            d.setColor(Draw.white((int) (255 * (1 - out))));
            d.fillRect(-500, -2, 1000, 4);
            d.dispose();
        }
        if (newest < CUT_IN_MS) { // 새 컷신 번쩍
            g.setColor(Draw.white((int) (160 * (1 - newest / CUT_IN_MS))));
            g.fill(area);
        }
    }

    // 컷신 하나: (cx, cy) 중심, angleDeg 기운 띠, side = 들어오는 방향(+1 왼쪽)
    // - mode = 구운 키프레임 종류(solo / solo_foe), 띠 두께에 맞춰 줄여 그림
    private void drawCutin(Graphics2D g0, Game.CutinView c, Rectangle clip, double cx, double cy,
                           int angleDeg, double thick, int side, double out, String mode, boolean firstOnly) {
        double ease = Draw.easeOut(Math.min(1, c.ageMs() / CUT_IN_MS));
        double slide = (1 - ease) * -side * 520 + out * side * 520; // 쓸고 들어와 반대로 빠짐
        Graphics2D g = (Graphics2D) g0.create();
        g.clip(clip);
        g.translate(cx, cy);
        g.rotate(Math.toRadians(angleDeg));
        g.translate(slide, 0);
        double len = 1000;
        Rectangle2D band = new Rectangle2D.Double(-len / 2, -thick / 2, len, thick);
        g.clip(band);
        Color base = app.assets.cutinColor(c.characterId());
        // 배경: 캐릭터 색
        g.setPaint(new GradientPaint(0, (float) (-thick / 2), base.darker().darker(), 0, (float) (thick / 2),
                base));
        g.fill(band);
        // 집중선
        g.setStroke(new BasicStroke(2f));
        Random rnd = new Random(c.slot() * 31L + 7);
        for (int i = 0; i < 26; i++) {
            double ly = -thick / 2 + rnd.nextDouble() * thick;
            double speed = 0.6 + rnd.nextDouble();
            double lx = ((rnd.nextDouble() * len + c.ageMs() * speed * side) % len + len) % len - len / 2;
            g.setColor(Draw.white(40 + rnd.nextInt(80)));
            g.draw(new Line2D.Double(lx, ly, lx + 60 + rnd.nextInt(80), ly));
        }
        g.dispose();
        // 키프레임 차례로(마지막에서 멈춤), 띠 중심 = 그림 가운데, 띠 밖은 구울 때 잘라 둠
        List<BufferedImage> frames = tilted.get(c.characterId() + "/" + mode);
        if (frames != null && !frames.isEmpty()) {
            int i = firstOnly ? 0 : Math.min(frames.size() - 1, (int) (c.ageMs() / CUTIN_FRAME_MS));
            BufferedImage img = frames.get(i);
            double k = thick / BAND_THICK / BAKED_SCALE;
            double rad = Math.toRadians(angleDeg);
            Graphics2D d = (Graphics2D) g0.create();
            d.clip(clip);
            d.translate(cx + Math.cos(rad) * slide, cy + Math.sin(rad) * slide); // 띠 따라 밀림
            d.scale(k, k);
            d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            d.drawImage(img, -img.getWidth() / 2, -img.getHeight() / 2, null);
            d.dispose();
        }
        g = (Graphics2D) g0.create();
        g.clip(clip);
        g.translate(cx, cy);
        g.rotate(Math.toRadians(angleDeg));
        g.translate(slide, 0);
        g.clip(band);
        // 가장자리
        g.setColor(Color.WHITE);
        g.fillRect((int) (-len / 2), (int) (-thick / 2), (int) len, 3);
        g.fillRect((int) (-len / 2), (int) (thick / 2) - 3, (int) len, 3);
        g.dispose();
    }
}
