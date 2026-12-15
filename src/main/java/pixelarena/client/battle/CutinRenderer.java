package pixelarena.client.battle;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game;

// 궁극기 컷인
// - 기운 띠 위에 키프레임(assets/characters/<id>/cutin/)을 차례로
// - 새 캐릭터·새 배율이면 백그라운드에서 미리 기울여 그림
final class CutinRenderer {
    private final ClientMain app;

    CutinRenderer(ClientMain app) {
        this.app = app;
    }

    // 새 대전: 그림 다시 준비
    void reset() {
        Arrays.fill(seenCharacters, null);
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

    // EDT, 캔버스 좌표
    void draw(Graphics2D g, Game.Snapshot snap, int me) {
        List<Game.CutinView> cuts = snap.cutins();
        double out = Math.max(0, 1 - snap.freezeLeftMs() / CUT_OUT_MS); // 0 → 1 빠짐
        g.setColor(Ui.black((int) (120 * (1 - out))));
        g.fillRect(0, 0, BattleScreen.VIEW_W, BattleScreen.VIEW_H);
        Rectangle area = new Rectangle(0, CUT_TOP, BattleScreen.VIEW_W, CUT_BOTTOM - CUT_TOP);
        int newest = cuts.get(cuts.size() - 1).ageMs();
        if (cuts.size() == 1) {
            Game.CutinView c = cuts.get(0);
            boolean mine = c.slot() == me;
            // 내 것은 왼쪽 아래 → 오른쪽 위, 상대는 반대
            drawCutin(g, c, area, BattleScreen.VIEW_W / 2.0, CUT_CENTER_Y, mine ? -ANGLE : ANGLE, BAND_THICK, mine ? 1 : -1, out);
        } else {
            // 둘 다: 띠 두 개, 사이를 흰 선으로
            double offset = (BAND_PAIR_THICK + 6) / 2 / Math.cos(Math.toRadians(ANGLE)); // 띠 중심 거리의 절반
            for (Game.CutinView c : cuts.subList(cuts.size() - 2, cuts.size())) {
                boolean mine = c.slot() == me;
                double cy = CUT_CENTER_Y + (mine ? offset : -offset);
                drawCutin(g, c, area, BattleScreen.VIEW_W / 2.0, cy, -ANGLE, BAND_PAIR_THICK, mine ? 1 : -1, out);
            }
            Graphics2D d = (Graphics2D) g.create();
            d.clip(area);
            d.translate(BattleScreen.VIEW_W / 2.0, CUT_CENTER_Y);
            d.rotate(Math.toRadians(-ANGLE));
            d.setColor(Ui.white((int) (255 * (1 - out))));
            d.fillRect(-500, -2, 1000, 4);
            d.dispose();
        }
        if (newest < CUT_IN_MS) { // 새 컷신 번쩍
            g.setColor(Ui.white((int) (160 * (1 - newest / CUT_IN_MS))));
            g.fill(area);
        }
    }

    // 컷신 하나: (cx, cy) 중심, angleDeg 기운 띠, side = 들어오는 방향(+1 왼쪽)
    private void drawCutin(Graphics2D g0, Game.CutinView c, Rectangle clip, double cx, double cy,
                           int angleDeg, double thick, int side, double out) {
        double ease = Ui.easeOut(Math.min(1, c.ageMs() / CUT_IN_MS));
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
            g.setColor(Ui.white(40 + rnd.nextInt(80)));
            g.draw(new Line2D.Double(lx, ly, lx + 60 + rnd.nextInt(80), ly));
        }
        // 키프레임 차례로(마지막에서 멈춤), 준비된 그림을 복사만
        // - 준비 중이거나 없으면 띠만
        List<BufferedImage> frames = cutinArt.get(c.characterId());
        if (frames != null && !frames.isEmpty()) {
            int idx = Math.min(frames.size() - 1, (int) (c.ageMs() / CUTIN_FRAME_MS));
            Baked b = baked.get(bakedKey(c.characterId(), idx, thick, angleDeg));
            if (b != null) {
                AffineTransform m = g.getTransform();
                Point2D o = m.transform(new Point2D.Double(0, 0), null); // 띠 중심(장치 픽셀)
                double dev = Math.hypot(m.getScaleX(), m.getShearY());
                Graphics2D d = (Graphics2D) g0.create();
                d.clip(clip); // 클립은 장치 좌표라 변환 바꿔도 유지
                if (Math.abs(b.dev() - dev) < 1e-6) {
                    // 정수 픽셀로 복사
                    d.setTransform(AffineTransform.getTranslateInstance(
                            Math.round(o.getX() - b.anchorX()), Math.round(o.getY() - b.anchorY())));
                    d.drawImage(b.img(), 0, 0, null);
                } else { // 창 크기 바뀌어 다시 준비하는 동안: 이전 그림 늘려 씀
                    d.setTransform(AffineTransform.getTranslateInstance(o.getX(), o.getY()));
                    d.scale(dev / b.dev(), dev / b.dev());
                    d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    d.drawImage(b.img(), AffineTransform.getTranslateInstance(-b.anchorX(), -b.anchorY()), null);
                }
                d.dispose();
            }
        }
        // 가장자리
        g.setColor(Color.WHITE);
        g.fillRect((int) (-len / 2), (int) (-thick / 2), (int) len, 3);
        g.fillRect((int) (-len / 2), (int) (thick / 2) - 3, (int) len, 3);
        g.dispose();
    }

    // ===== 컷인 그림 미리 준비 =====
    // - 컷인 순간에 원본(1920×1080 여러 장)을 처리하면 끊김
    // - 새 캐릭터·새 배율이면 백그라운드에서 띠·각도별로 줄여 기울여 둠
    // - 그리는 쪽은 baked 복사만

    // anchor = 띠 중심 위치, dev = 준비한 배율
    private record Baked(BufferedImage img, double anchorX, double anchorY, double dev) {
    }

    private final Map<String, List<BufferedImage>> cutinArt = new ConcurrentHashMap<>();
    private final Map<String, Baked> baked = new ConcurrentHashMap<>();
    private final ExecutorService cutinLoader =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "cutin-loader");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
    private final String[] seenCharacters = new String[2]; // 슬롯별 캐릭터
    private volatile double preparedDev; // 최근 준비한 배율

    private static String bakedKey(String characterId, int frame, double thick, int angleDeg) {
        return characterId + "|" + frame + "|" + (int) thick + "|" + angleDeg;
    }

    // EDT 매 프레임, 새 캐릭터·배율일 때만 준비 맡김
    void prepare(Game.Snapshot snap, int me, double dev) {
        boolean changed = dev != preparedDev;
        for (Game.PlayerView p : snap.players()) {
            if (p.slot() >= 0 && p.slot() < 2 && !p.characterId().equals(seenCharacters[p.slot()])) {
                seenCharacters[p.slot()] = p.characterId();
                changed = true;
            }
        }
        if (!changed) return;
        preparedDev = dev;
        String[] chars = seenCharacters.clone();
        cutinLoader.submit(() -> {
            try {
                bakeCutins(chars, me, dev);
            } catch (Throwable e) { // 실패하면 띠만
                e.printStackTrace();
            }
        });
    }

    // 백그라운드: 슬롯마다 혼자 / 둘 다 두 가지(혼자 먼저)
    private void bakeCutins(String[] chars, int me, double dev) {
        // 이번 대전에 없는 캐릭터 것은 버림(장당 수 MB)
        Set<String> keep = new HashSet<>(Arrays.asList(chars));
        cutinArt.keySet().retainAll(keep);
        baked.keySet().removeIf(k -> !keep.contains(k.substring(0, k.indexOf('|'))));
        for (boolean pair : new boolean[]{false, true}) {
            for (int slot = 0; slot < 2; slot++) {
                String id = chars[slot];
                if (id == null) continue;
                List<BufferedImage> frames = cutinArt.computeIfAbsent(id, this::loadCutinArt);
                double thick = pair ? BAND_PAIR_THICK : BAND_THICK;
                int angle = pair || slot == me ? -ANGLE : ANGLE;
                for (int i = 0; i < frames.size(); i++) {
                    if (dev != preparedDev) return; // 배율이 또 바뀜: 새 준비가 이어 함
                    String key = bakedKey(id, i, thick, angle);
                    Baked old = baked.get(key);
                    if (old == null || old.dev() != dev) baked.put(key, bake(frames.get(i), thick, angle, dev));
                }
            }
        }
    }

    // 키프레임 cutin/1.png, 2.png …(16:9, 투명), 없으면 빈 목록
    private List<BufferedImage> loadCutinArt(String id) {
        List<BufferedImage> frames = new ArrayList<>();
        String dir = app.data.character(id).art() + "/cutin/";
        for (BufferedImage img; (img = app.assets.readImage(dir + (frames.size() + 1) + ".png")) != null; ) {
            frames.add(img);
        }
        return List.copyOf(frames);
    }

    // 키프레임 한 장을 띠 두께·각도·배율로 기울인 그림
    // - 얼굴이 띠 가운데 조금 위에 오게 줄임
    // - 띠 밖은 잘라 냄
    // - 가장자리 흰 줄(3px) 안쪽까지
    private static Baked bake(BufferedImage art, double thick, int angleDeg, double dev) {
        double scale = thick * 1.45 / art.getHeight();
        int w = (int) (art.getWidth() * scale);
        int h = (int) (art.getHeight() * scale);
        double top = -h * 420.0 / 1080 - thick * 0.05;
        // 화면 픽셀 크기로 곱게 줄임
        BufferedImage fine = Ui.downscaled(art, (int) Math.round(w * dev), (int) Math.round(h * dev));
        double visTop = Math.max(top, -thick / 2 + 1.5);
        double visBottom = Math.min(top + h, thick / 2 - 1.5);
        Rectangle2D vis = new Rectangle2D.Double(
                -w / 2.0 * dev, visTop * dev, w * dev, (visBottom - visTop) * dev); // 띠 기준, 장치 픽셀
        AffineTransform rot = AffineTransform.getRotateInstance(Math.toRadians(angleDeg));
        Rectangle2D box = rot.createTransformedShape(vis).getBounds2D();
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
}
