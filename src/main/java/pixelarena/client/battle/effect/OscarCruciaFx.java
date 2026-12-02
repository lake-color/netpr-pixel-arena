package pixelarena.client.battle.effect;

import static pixelarena.client.battle.effect.FxDraw.drawBeam;
import static pixelarena.client.battle.effect.FxDraw.drawCell;
import static pixelarena.client.battle.effect.FxDraw.drawFoot;
import static pixelarena.common.Game.EffectKind.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.image.BufferedImage;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import pixelarena.client.Sprites;
import pixelarena.client.Ui;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;

// 오스카 크루시아: 원본 시트 7행 빔 조각(0 발사구 구체, 2 몸통, 3 착탄), 공간 파열, 결정 분출, 6행 마법진, 8행 결정 조각.
final class OscarCruciaFx extends CharacterFx {
    OscarCruciaFx(EffectRenderer r) {
        super(r, "oscar_crucia");
    }

    @Override
    Set<EffectKind> kinds() {
        return EnumSet.of(OSCAR_LASER, OSCAR_HIT, OSCAR_FIELD, OSCAR_FIELD_HIT);
    }

    @Override
    boolean onGround(EffectKind kind) {
        return kind == OSCAR_FIELD;
    }

    @Override
    void draw(Graphics2D g, Shot s) {
        Game.EffectView e = s.e();
        double x = s.x();
        double y = s.y();
        double x2 = s.x2();
        double y2 = s.y2();
        float t = s.t();
        Color team = s.team();
        Sprites oscar = sprites();
        switch (e.kind()) {
            case OSCAR_LASER -> {
                float a = 1 - t * t;
                drawBeam(g, r.beamBody(oscar, "beam", 2), x, y, x2, y2, a);
                drawCell(g, r.fx(oscar, "beam", 0, team), x, y, 40, y2 - y, x - x2, a, team);
                drawCell(g, r.fx(oscar, "beam", 3, team), x2, y2, 48, y2 - y, x - x2, a, team);
            }
            case OSCAR_HIT -> drawCell(g, r.fx(oscar, "shatter", (int) (t * 3), team), x, y, 56, 0, 0,
                    t < 0.7f ? 1 : (1 - t) / 0.3f, team);
            case OSCAR_FIELD -> drawField(g, oscar, x, y, x2, y2, t);
            case OSCAR_FIELD_HIT -> drawFoot(g, r.fx(oscar, "eruption", (int) (t * 4), team), x, y, 56,
                    t < 0.7f ? 1 : (1 - t) / 0.3f, team);
            default -> {
            }
        }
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
        double pulse = 0.5 + 0.5 * Math.sin(r.now() / 500.0);
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        double size = Math.max(w, h) * 1.05;
        double spin = r.now() / 9000.0; // 9초에 1라디안: 아주 천천히 돈다
        BufferedImage circle = oscar.fx("circle", 2);
        drawCell(c, tinted(circle, 1), cx, cy, size, Math.cos(spin), Math.sin(spin),
                (float) ((0.5 + 0.2 * pulse) * fade), Ui.ENEMY);
        drawCell(c, tinted(circle, 0), cx, cy, size * 0.55, Math.cos(-spin * 1.6), Math.sin(-spin * 1.6),
                (float) ((0.45 + 0.2 * (1 - pulse)) * fade), Ui.ENEMY);
        BufferedImage glint = oscar.fx("glint");
        for (double[] p : FIELD_GLINTS) {
            double phase = ((r.now() + p[2]) % 2700) / 2700.0; // 2.7초마다 한 번: 떠올랐다 사라짐
            float a = (float) Math.max(0, Math.sin(phase * Math.PI * 2)) * 0.85f * fade;
            if (a > 0) {
                double rise = phase * 10; // 반짝이는 동안 조금 떠오른다
                drawCell(c, tinted(glint, (int) p[3]), left + w * p[0], top + h * p[1] - rise, 36, 0, 0, a,
                        Ui.ENEMY);
            }
        }
        c.dispose();
    }
}
