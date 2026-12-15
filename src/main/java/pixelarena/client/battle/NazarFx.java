package pixelarena.client.battle;

import static pixelarena.client.battle.EffectRenderer.*;

import java.awt.Color;
import java.awt.Graphics2D;
import pixelarena.client.asset.Sprites;
import pixelarena.common.Game;

// 나자르: 촉수 예고·촉수, 궁극기 실(받는 피해 증가 마법진은 표)
final class NazarFx {
    private NazarFx() {
    }

    static void draw(EffectRenderer r, Graphics2D g, Shot s) {
        Sprites nazar = r.sprites("nazar");
        float t = s.t();
        Color team = s.team();
        int step = Math.min(3, (int) (t * 4));
        switch (s.e().kind()) {
            case NAZAR_TENTACLE_WARN -> { // 마법진 + 촉수 솟음(0~3) = 예고
                drawFoot(g, r.fx(nazar, "circle", 0, team), s.x2(), s.y2(), 44, 0.4f + 0.4f * t);
                drawFoot(g, r.fx(nazar, "tentacle", step, team), s.x2(), s.y2(), Sprites.CELL, 1);
            }
            case NAZAR_TENTACLE -> { // 판정 기둥에 작은 촉수들 + 큰 촉수 내려침(4~7)
                drawTentacleRow(r, g, nazar, s.x(), s.y(), s.x2(), s.y2(), t, team);
                drawFoot(g, r.fx(nazar, "tentacle", 4 + step, team), s.x2(), s.y2(), Sprites.CELL, 1);
            }
            default -> { // 가는 실
                drawBeam(g, nazar == null ? null : nazar.fx("beam_body"), s.x(), s.y(), s.x2(), s.y2(), 0.5f, 22);
            }
        }
    }

    // 촉수 기둥: 벽 → 고정 위치, 작은 촉수가 벽 쪽부터 차례로 솟았다 사라짐(큰 촉수는 따로)
    private static void drawTentacleRow(EffectRenderer r, Graphics2D g, Sprites nazar, double x1, double y1, double x2,
                                        double y2, float t, Color team) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        double step = 30;
        int n = (int) (len / step);
        for (int i = 0; i < n; i++) {
            double d = (i + 0.5) * step;
            double lt = (t - 0.35 * d / len) / 0.65; // 벽에서 멀수록 늦게
            if (lt < 0 || lt >= 1) continue;
            double cx = x1 + (x2 - x1) * d / len;
            double cy = y1 + (y2 - y1) * d / len - Game.BODY_HALF_H; // 발밑 맞춤
            float a = lt < 0.7 ? 1 : (float) ((1 - lt) / 0.3);
            drawFoot(g, r.fx(nazar, "tentacle", 4 + Math.min(3, (int) (lt * 4)), team), cx, cy, 36, a);
        }
    }
}
