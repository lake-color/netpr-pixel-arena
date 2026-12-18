package arena.client.battle.character.fx;

import arena.client.ui.Assets;
import arena.client.ui.Sprites;
import arena.common.Game;
import arena.common.GameData;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

// 나자르: 마법진 예고 → 촉수 내려침 + 받는 피해 증가 표시, 궁극기 실
final class NazarFx extends Fx {
    private static final String DIR = "characters/nazar/fx/";

    NazarFx(int me, GameData data) {
        super(me, data);
    }

    @Override
    void draw(Graphics2D g, Effect e) {
        int step = Math.min(3, (int) (e.progress() * 4));
        switch (e.kind()) {
            case NAZAR_TENTACLE_WARN -> { // 마법진 + 촉수가 솟음 (그림 0~3)
                drawOnFeet(g, cell(e, DIR + "circle.png", 0), e.x2(), e.y2(), 44, 0.4 + 0.4 * e.progress());
                drawOnFeet(g, cell(e, DIR + "tentacle.png", step), e.x2(), e.y2(), Sprites.CELL, 1);
            }
            case NAZAR_TENTACLE -> { // 벽부터 작은 촉수들 + 큰 촉수 내려침 (그림 4~7)
                smallTentacles(g, e);
                drawOnFeet(g, cell(e, DIR + "tentacle.png", 4 + step), e.x2(), e.y2(), Sprites.CELL, 1);
            }
            case NAZAR_MARK -> drawOnFeet(g, frame(e, DIR + "circle.png", 1), e.x(), e.y(), 34, holdThenFade(e, 0.6, 0.85, 0));
            default -> stretch(g, Assets.image(DIR + "beam_body.png"), e.x(), e.y(), e.x2(), e.y2(), 22, 0.5); // 실
        }
    }

    // 작은 촉수: 벽 쪽부터 30px 마다 차례로 솟았다 사라짐
    private void smallTentacles(Graphics2D g, Effect e) {
        double len = Math.hypot(e.x2() - e.x(), e.y2() - e.y());
        for (int i = 0; i < (int) (len / 30); i++) {
            double d = (i + 0.5) * 30;
            double local = (e.progress() - 0.35 * d / len) / 0.65; // 이 촉수의 진행도
            if (local < 0 || local >= 1) continue;
            double cx = e.x() + (e.x2() - e.x()) * d / len;
            double cy = e.y() + (e.y2() - e.y()) * d / len - Game.BODY_HALF_H;
            BufferedImage img = cell(e, DIR + "tentacle.png", 4 + Math.min(3, (int) (local * 4)));
            drawOnFeet(g, img, cx, cy, 36, local < 0.7 ? 1 : (1 - local) / 0.3);
        }
    }
}
