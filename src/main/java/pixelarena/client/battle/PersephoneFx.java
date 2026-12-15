package pixelarena.client.battle;

import static pixelarena.client.battle.EffectRenderer.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import pixelarena.client.asset.Sprites;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Draw;

// 페르세포네(꽃·속박 그림은 표, 왕좌는 대전 화면이 캐릭터 그림을 바꿔 그림)
// - 기본 공격: 장미 빔
// - 궁극기: 밤 · 참격 예고 · 참격 · 마지막 참격
final class PersephoneFx {
    // 발사 프레임 손끝 위치: 뒷모습 / 정면(반전)
    private static final int[] FINGER_BACK = {43, 26};
    private static final int[] FINGER_FRONT = {64 - 52, 30};

    // 장미 빔(fx/beam.png): 왼쪽 = 줄기, 오른쪽 끝 = 꽃
    // - 꽃 = 손끝, 벽 쪽 = 가는 끝, 사이는 줄기 한 줄(x 30)을 늘림
    private static final int[] ROSE_TAPER = {1, 12};
    private static final int ROSE_STEM_COLUMN = 30;
    private static final int[] ROSE_BLOOM = {49, 64};
    private static final double ROSE_SCALE = 1.5;

    // 참격 그림(fx/slash_1~3.png)의 덩굴 띠 굵기(약 24px)
    private static final double SLASH_ART_BAND = 24;

    private PersephoneFx() {
    }

    static void draw(EffectRenderer r, Graphics2D g, Shot s) {
        float t = s.t();
        Color team = s.team();
        double size = s.e().size();
        switch (s.e().kind()) {
            case PERSEPHONE_BEAM -> { // 보이는 손끝에서
                Sprites persephone = r.sprites("persephone");
                double[] finger = from(s, FINGER_BACK, FINGER_FRONT);
                drawRose(g, persephone == null ? null : persephone.fx("beam"), finger[0], finger[1], finger[0], s.y2(),
                        1 - t * t);
            }
            case PERSEPHONE_NIGHT -> drawNight(g, s.x(), s.y(), s.x2(), s.y2(), (float) size);
            case PERSEPHONE_SLASH_WARN -> drawBand(g, s.x(), s.y(), s.x2(), s.y2(), size, 0.3f + 0.6f * t, team, true);
            case PERSEPHONE_SLASH -> drawSlashArt(r, g, s.x(), s.y(), s.x2(), s.y2(), size, t, team);
            default -> drawFinalSlash(r, g, s.x(), s.y(), s.x2(), s.y2(), size, t, team);
        }
    }

    private static void drawRose(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2,
                                 float alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) return;
        int h = (int) Math.round(Sprites.CELL * ROSE_SCALE);
        int bloomW = (int) Math.round((ROSE_BLOOM[1] - ROSE_BLOOM[0]) * ROSE_SCALE);
        int bloomCenter = (int) Math.round((56 - ROSE_BLOOM[0]) * ROSE_SCALE); // 꽃 가운데 = 칸 x 56
        Graphics2D c = Draw.layer(g, alpha);
        c.translate(x1, y1); // 원점 = 손끝, -x = 벽 쪽
        c.rotate(Math.atan2(y1 - y2, x1 - x2));
        int stemEnd = -bloomCenter;
        int wall = (int) Math.round(-len);
        int taperW = (int) Math.round((ROSE_TAPER[1] - ROSE_TAPER[0]) * ROSE_SCALE);
        c.drawImage(img.getSubimage(ROSE_TAPER[0], 0, ROSE_TAPER[1] - ROSE_TAPER[0], Sprites.CELL),
                wall, -h / 2, taperW, h, null);
        if (stemEnd > wall + taperW) {
            c.drawImage(img.getSubimage(ROSE_STEM_COLUMN, 0, 1, Sprites.CELL),
                    wall + taperW, -h / 2, stemEnd - wall - taperW, h, null);
        }
        c.drawImage(img.getSubimage(ROSE_BLOOM[0], 0, ROSE_BLOOM[1] - ROSE_BLOOM[0], Sprites.CELL),
                stemEnd, -h / 2, bloomW, h, null);
        c.dispose();
    }

    // 궁극기 밤: 상대 진영을 덮고, 마지막 참격 전 밝아짐(bright 0 → 1)
    private static void drawNight(Graphics2D g, double x1, double y1, double x2, double y2, float bright) {
        int left = (int) Math.round(Math.min(x1, x2));
        int top = (int) Math.round(Math.min(y1, y2));
        int w = (int) Math.round(Math.abs(x2 - x1));
        int h = (int) Math.round(Math.abs(y2 - y1));
        g.setColor(Draw.alpha(Colors.NIGHT, (int) (215 * (1 - bright))));
        g.fillRect(left, top, w, h);
        if (bright > 0) {
            g.setColor(Draw.alpha(Colors.NIGHT_LIGHT, (int) (150 * bright)));
            g.fillRect(left, top, w, h);
        }
    }

    // 참격(slash_1~3: 나타남 / 가득 / 사라짐)
    // - 덩굴 띠가 판정 폭에 맞게 키우고 길이만큼 자름(모자라면 이음)
    private static void drawSlashArt(EffectRenderer r, Graphics2D g, double x1, double y1, double x2, double y2,
                                     double width, float t, Color team) {
        BufferedImage img = r.app.assets.image("characters/persephone/fx/slash_" + (t < 0.2f ? 1 : t < 0.65f ? 2 : 3) + ".png");
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) return;
        double k = width / SLASH_ART_BAND;
        int w = (int) Math.round(img.getWidth() * k);
        int h = (int) Math.round(img.getHeight() * k);
        Graphics2D c = Draw.layer(g, t < 0.8f ? 1 : (1 - t) / 0.2f);
        c.translate((x1 + x2) / 2, (y1 + y2) / 2);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.clipRect((int) Math.floor(-len / 2), -h, (int) Math.ceil(len) + 1, h * 2);
        for (double x = w >= len ? -w / 2.0 : -len / 2; x < len / 2; x += w) {
            c.drawImage(img, (int) Math.round(x), -h / 2, w, h, null);
        }
        c.setColor(Draw.alpha(team, 150)); // 주인 색 테두리
        int hw = (int) Math.round(width / 2);
        c.fillRect((int) Math.floor(-len / 2), -hw - 1, (int) Math.ceil(len), 1);
        c.fillRect((int) Math.floor(-len / 2), hw, (int) Math.ceil(len), 1);
        c.dispose();
    }

    // 마지막 큰 참격: 가로 띠에 참격 다섯 줄 + 섬광
    private static void drawFinalSlash(EffectRenderer r, Graphics2D g, double x1, double y1, double x2, double y2,
                                       double h, float t, Color team) {
        double cy = (y1 + y2) / 2;
        int left = (int) Math.round(Math.min(x1, x2));
        int w = (int) Math.round(Math.abs(x2 - x1));
        int a = (int) (255 * (1 - t));
        g.setColor(Draw.alpha(Colors.SLASH_FLASH, (int) (200 * Math.max(0, 1 - t * 3)))); // 처음 번쩍
        g.fillRect(left, (int) (cy - h / 2), w, (int) h);
        g.setColor(Draw.alpha(Colors.SLASH_FILL, a / 2));
        g.fillRect(left, (int) (cy - h / 2), w, (int) h);
        g.setColor(Draw.alpha(team, a));
        g.fillRect(left, (int) (cy - h / 2), w, 1);
        g.fillRect(left, (int) (cy + h / 2) - 1, w, 1);
        for (int i = -2; i <= 2; i++) {
            double oy = cy + i * h / 5.5;
            double tilt = (i % 2 == 0 ? 1 : -1) * h * 0.08;
            drawSlashArt(r, g, left, oy - tilt, left + w, oy + tilt, h / 5, t, team);
        }
    }
}
