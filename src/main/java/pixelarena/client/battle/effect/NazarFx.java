package pixelarena.client.battle.effect;

import static pixelarena.client.battle.effect.FxDraw.drawBeam;
import static pixelarena.client.battle.effect.FxDraw.drawFoot;
import static pixelarena.common.Game.EffectKind.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.EnumSet;
import java.util.Set;
import pixelarena.client.Sprites;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;

// 나자르: 원본 시트 6행 눈 마법진, 7행 촉수 소환(0~3 솟아오름 = 예고, 4~7 내려침), 8행 눈 빔(실).
final class NazarFx extends CharacterFx {
    NazarFx(EffectRenderer r) {
        super(r, "nazar");
    }

    @Override
    Set<EffectKind> kinds() {
        return EnumSet.of(NAZAR_TENTACLE_WARN, NAZAR_TENTACLE, NAZAR_MARK, NAZAR_LINK);
    }

    @Override
    boolean onGround(EffectKind kind) {
        return kind == NAZAR_TENTACLE_WARN || kind == NAZAR_MARK;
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
        Sprites nazar = sprites();
        switch (e.kind()) {
            case NAZAR_TENTACLE_WARN -> {
                drawFoot(g, r.fx(nazar, "circle", 0, team), x2, y2, 44, 0.4f + 0.4f * t, team);
                drawFoot(g, r.fx(nazar, "tentacle", Math.min(3, (int) (t * 4)), team), x2, y2, Sprites.CELL, 1,
                        team);
            }
            case NAZAR_TENTACLE -> {
                drawTentacleRow(g, nazar, x, y, x2, y2, t, team); // 판정 기둥(벽 → 고정한 위치)에 작은 촉수들
                drawFoot(g, r.fx(nazar, "tentacle", 4 + Math.min(3, (int) (t * 4)), team), x2, y2, Sprites.CELL,
                        1, team);
            }
            case NAZAR_MARK -> drawFoot(g, r.fx(nazar, "circle", 0, team), x, y, 34,
                    0.6f * (t < 0.85f ? 1 : (1 - t) / 0.15f), team);
            case NAZAR_LINK -> drawBeam(g, r.beamBody(nazar, "beam", 1), x, y, x2, y2, 0.5f, 22); // 가는 실
            default -> {
            }
        }
    }

    // 나자르 촉수 판정 기둥: (x1, y1) 벽 → (x2, y2) 고정한 위치. 기둥을 따라 작은 촉수(7행 5~8열 내려침)가
    // 벽 쪽부터 차례로 솟았다 사라진다. 고정한 위치의 큰 촉수는 따로 그린다.
    private void drawTentacleRow(Graphics2D g, Sprites nazar, double x1, double y1, double x2, double y2, float t,
                                 Color team) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        double step = 30;
        int n = (int) (len / step);
        for (int i = 0; i < n; i++) {
            double d = (i + 0.5) * step;
            double lt = (t - 0.35 * d / len) / 0.65; // 벽에서 먼 촉수일수록 늦게
            if (lt < 0 || lt >= 1) {
                continue;
            }
            double cx = x1 + (x2 - x1) * d / len;
            double cy = y1 + (y2 - y1) * d / len - Game.BODY_HALF_H; // drawFoot 은 (x, y) = 몸 중심이라 발밑을 맞춘다
            float a = lt < 0.7 ? 1 : (float) ((1 - lt) / 0.3);
            drawFoot(g, r.fx(nazar, "tentacle", 4 + Math.min(3, (int) (lt * 4)), team), cx, cy, 36, a, team);
        }
    }
}
