package pixelarena.client.battle;

import static pixelarena.client.battle.EffectRenderer.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import pixelarena.client.asset.Sprites;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Draw;
import pixelarena.common.Game;

// 오스카 크루시아: 빔 조각, 궁극기 역장(공간 파열·결정 그림은 표)
final class OscarFx {
    // 역장 결정 조각: 위치(비율), 시간차(ms), 색(0 파랑, 1 보라)
    private static final double[][] FIELD_GLINTS = {
            {0.10, 0.20, 0, 0}, {0.30, 0.10, 900, 1}, {0.52, 0.28, 1800, 0}, {0.74, 0.12, 450, 1},
            {0.92, 0.30, 1350, 0}, {0.18, 0.55, 2250, 1}, {0.40, 0.62, 300, 0}, {0.63, 0.50, 1200, 1},
            {0.86, 0.62, 2100, 0}, {0.08, 0.88, 1500, 0}, {0.30, 0.90, 600, 1}, {0.55, 0.86, 2400, 0},
            {0.80, 0.90, 150, 1}};

    private OscarFx() {
    }

    static void draw(EffectRenderer r, Graphics2D g, Shot s) {
        Sprites oscar = r.sprites("oscar_crucia");
        float t = s.t();
        if (s.e().kind() == Game.EffectKind.OSCAR_FIELD) {
            drawField(r, g, oscar, s.x(), s.y(), s.x2(), s.y2(), t);
            return;
        }
        float a = 1 - t * t;
        double nx = s.y2() - s.y(); // 발사구·착탄 칸은 빔과 직각
        double ny = s.x() - s.x2();
        Color team = s.team();
        drawBeam(g, oscar == null ? null : oscar.fx("beam_body"), s.x(), s.y(), s.x2(), s.y2(), a, Sprites.CELL);
        drawCell(g, r.fx(oscar, "beam", 0, team), s.x(), s.y(), 40, nx, ny, a);
        drawCell(g, r.fx(oscar, "beam", 3, team), s.x2(), s.y2(), 48, nx, ny, a);
    }

    // 궁극기 역장
    // - 상대 진영을 남색으로 덮음
    // - 큰 마법진을 잘라 천천히 돌리며 밝기 변화
    // - 결정 조각이 자리마다 시간차로 반짝임
    // - 마법진·조각 = 파랑·보라로 미리 색 입힌 그림(fx/field_*.png)
    // - 시작·끝은 서서히
    private static void drawField(EffectRenderer r, Graphics2D g, Sprites oscar, double x1, double y1, double x2,
                                  double y2, float t) {
        double left = Math.min(x1, x2);
        double top = Math.min(y1, y2);
        double w = Math.abs(x2 - x1);
        double h = Math.abs(y2 - y1);
        float fade = t < 0.06f ? t / 0.06f : t > 0.9f ? (1 - t) / 0.1f : 1;
        double cx = left + w / 2;
        double cy = top + h / 2;
        g.setPaint(new RadialGradientPaint((float) cx, (float) cy, (float) Math.max(w, h) * 0.7f,
                new float[]{0f, 1f}, new Color[]{Draw.alpha(Colors.FIELD_CENTER, (int) (90 * fade)),
                Draw.alpha(Colors.FIELD_EDGE, (int) (150 * fade))}));
        g.fillRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        if (oscar == null) return;
        long now = r.now();
        double pulse = 0.5 + 0.5 * Math.sin(now / 500.0);
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        double size = Math.max(w, h) * 1.05;
        double spin = now / 9000.0; // 9초에 1라디안
        drawCell(c, oscar.fx("field_circle_purple"), cx, cy, size, Math.cos(spin), Math.sin(spin),
                (float) ((0.5 + 0.2 * pulse) * fade));
        drawCell(c, oscar.fx("field_circle_blue"), cx, cy, size * 0.55, Math.cos(-spin * 1.6), Math.sin(-spin * 1.6),
                (float) ((0.45 + 0.2 * (1 - pulse)) * fade));
        for (double[] p : FIELD_GLINTS) {
            double phase = ((now + p[2]) % 2700) / 2700.0; // 2.7초마다 떠올랐다 사라짐
            float a = (float) Math.max(0, Math.sin(phase * Math.PI * 2)) * 0.85f * fade;
            if (a > 0) {
                String glint = p[3] == 0 ? "field_glint_blue" : "field_glint_purple";
                drawCell(c, oscar.fx(glint), left + w * p[0], top + h * p[1] - phase * 10, 36, 0, 0, a);
            }
        }
        c.dispose();
    }
}
