package arena.client.battle.character.fx;

import arena.client.ui.Draw;
import arena.client.ui.Sprites;
import arena.common.Game;
import arena.common.GameData;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

// 카드 이펙트: 폭발, 메테오, 결계, 둔화, 질풍, 회복, 블링크 (투사체는 Effects.projectile)
final class CardFx extends Fx {
    private static final String DIR = "skills/fx/";

    CardFx(int me, GameData data) {
        super(me, data);
    }

    @Override
    void draw(Graphics2D g, Effect e) {
        double r = e.size();
        double feet = e.y() + Game.BODY_HALF_H;
        float t = e.progress();
        switch (e.kind()) {
            case EXPLODE -> drawCentered(g, frame(e, DIR + "fireball_explode.png"), e.x(), e.y(), 2.6 * r, 1);
            case METEOR_WARN -> drawCentered(g, frame(e, DIR + "meteor_warn.png"), e.x(), e.y(), 2.2 * r, 1);
            case METEOR_IMPACT -> drawCentered(g, frame(e, DIR + "meteor_impact.png"), e.x(), e.y(), 2.6 * r, 1);
            case BARRIER -> drawCentered(g, looping(teamPath(DIR + "barrier.png", e.team())), e.x(), e.y(), 64, holdThenFade(e, 0.9, 0.8, 0.4));
            case SLOWED -> drawCentered(g, looping(teamPath(DIR + "slowed.png", e.team())), e.x(), feet - 4, 40, 1);
            case HASTE -> drawCentered(g, looping(teamPath(DIR + "haste.png", e.team())), e.x(), feet - 6, 48, 1);
            case HEAL -> { // 회복 빛 + 떠오르는 회복량 (size = 회복량)
                drawCentered(g, frame(e, DIR + "heal.png"), e.x(), e.y(), 96, 1);
                int healed = (int) r;
                int y = (int) (e.y() - 4) - (int) (18 * t);
                if (healed > 0) Draw.shadowText(g, "+" + healed, (int) e.x() + 14, y, new Color(data.skill("heal").color()), 13, 0);
            }
            case BLINK -> { // 떠난 자리는 사라지고 (그림 줄 앞 → 뒤), 나타난 자리는 생김 (뒤 → 앞)
                BufferedImage[] frames = Sprites.cells(teamPath(DIR + "blink.png", e.team()), 0);
                drawCentered(g, byProgress(frames, t, frames.length), e.x(), e.y(), Sprites.CELL, 1);
                drawCentered(g, byProgress(frames, 1 - t, frames.length), e.x2(), e.y2(), Sprites.CELL, 1);
            }
            default -> {
                // 나머지 카드는 이펙트 없음
            }
        }
    }
}
