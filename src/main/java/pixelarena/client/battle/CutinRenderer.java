package pixelarena.client.battle;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import pixelarena.client.ClientMain;
import pixelarena.client.Ui;
import pixelarena.common.Game;
import pixelarena.common.GameData;

// 궁극기 컷인: 기운 띠 위에 캐릭터 키프레임(assets/characters/<id>/cutin/)을 차례로 보여 준다.
// 그림은 대전에 처음 보이는 캐릭터·새 화면 배율이 생길 때 백그라운드에서 미리 기울여 그려 둔다.
final class CutinRenderer {
    private final ClientMain app;

    CutinRenderer(ClientMain app) {
        this.app = app;
    }

    // 새 대전: 슬롯별 캐릭터를 다시 확인해 그림을 준비하게 한다.
    void reset() {
        java.util.Arrays.fill(seenCharacters, null);
    }

    // ===== 궁극기 컷신 (임시 연출: 그림이 없으면 캐릭터 색 띠 + 이름) =====
    // 화면 세로 가운데 70%(위아래 15% 제외). 혼자 쓰면 30도 기운 띠, 둘 다 쓰면 위(상대)·아래(나) 반씩.

    // 높이는 화면의 70%(504), 중심은 전장 중앙선(캔버스 y = 312)에 맞춘다 → y 60 ~ 564.
    private static final double CUT_CENTER_Y = BattleScreen.WALL_Y + Game.FIELD_HEIGHT / 2.0; // 312
    private static final int CUT_TOP = (int) (CUT_CENTER_Y - BattleScreen.VIEW_H * 0.35);    // 60
    private static final int CUT_BOTTOM = (int) (CUT_CENTER_Y + BattleScreen.VIEW_H * 0.35); // 564
    private static final double CUT_IN_MS = 220;   // 쓸고 들어오는 시간, 임시값
    private static final double CUT_OUT_MS = 220;  // 빠져나가는 시간, 임시값
    private static final double BAND_THICK = 240;  // 기운 띠 두께, 임시값
    private static final double BAND_PAIR_THICK = 200; // 둘 다 쓸 때 띠 하나의 두께, 임시값
    private static final double CUTIN_FRAME_MS = 120; // 컷신 키프레임 한 장 시간, 마지막 장은 끝까지 유지. 임시값
    private static final int ANGLE = 30; // 띠 기울기(도). 혼자: 내 것 -30, 상대 +30 / 둘 다: 둘 다 -30

    // 화면 스레드. 캔버스 전체(384×720) 기준 좌표의 g 에 그린다.
    void draw(Graphics2D g, Game.Snapshot snap, int me) {
        List<Game.CutinView> cuts = snap.cutins();
        double out = Math.max(0, 1 - snap.freezeLeftMs() / CUT_OUT_MS); // 0 → 1: 빠져나감
        g.setColor(new Color(0, 0, 0, (int) (120 * (1 - out))));
        g.fillRect(0, 0, BattleScreen.VIEW_W, BattleScreen.VIEW_H);
        java.awt.Rectangle area = new java.awt.Rectangle(0, CUT_TOP, BattleScreen.VIEW_W, CUT_BOTTOM - CUT_TOP);
        int newest = cuts.get(cuts.size() - 1).ageMs();
        if (cuts.size() == 1) {
            Game.CutinView c = cuts.get(0);
            boolean mine = c.slot() == me;
            // 내 컷신은 왼쪽 아래 → 오른쪽 위로, 상대 컷신은 반대로 기운다.
            drawCutin(g, c, area, BattleScreen.VIEW_W / 2.0, CUT_CENTER_Y, mine ? -ANGLE : ANGLE, BAND_THICK, mine ? 1 : -1, out);
        } else {
            // 둘 다 쓰면 나란히 기운 띠 두 개: 위(상대) · 아래(나). 띠 사이를 비스듬한 흰 선으로 가른다.
            double offset = (BAND_PAIR_THICK + 6) / 2 / Math.cos(Math.toRadians(ANGLE)); // 띠 중심 사이 세로 거리의 절반
            for (Game.CutinView c : cuts.subList(cuts.size() - 2, cuts.size())) {
                boolean mine = c.slot() == me;
                double cy = CUT_CENTER_Y + (mine ? offset : -offset);
                drawCutin(g, c, area, BattleScreen.VIEW_W / 2.0, cy, -ANGLE, BAND_PAIR_THICK, mine ? 1 : -1, out);
            }
            Graphics2D d = (Graphics2D) g.create();
            d.clip(area);
            d.translate(BattleScreen.VIEW_W / 2.0, CUT_CENTER_Y);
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
    void prepare(Game.Snapshot snap, int me, double dev) {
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
}
