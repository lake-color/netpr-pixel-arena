package pixelarena.server.battle.character;

import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.Battle;
import pixelarena.server.battle.GameCharacter;
import pixelarena.server.battle.Hitbox;
import pixelarena.server.battle.StatusEffect;

// 오스카 크루시아
// - 기본 공격: 발사 프레임에 지팡이 줄에서 정면 벽까지 레이저
//   → 벽에서 양쪽 45도로 굴절해 다음 벽까지
//   → 줄기마다 따로 피해
// - 궁극기: durationMs 동안 상대 진영 전체에 역장(tickMs 마다 피해 + 강한 둔화)
public final class OscarCrucia extends GameCharacter {

    private static final double LASER_MS = 250; // 레이저 시간
    private static final double HIT_MS = 300; // 적중(공간 파열)
    private static final double FIELD_HIT_MS = 400; // 역장 피해(솟는 결정)
    private static final double FIELD_SLOW_MS = 150; // 역장 안에 있는 동안 계속 다시 검

    private double fieldLeftMs;
    private double fieldTickMs; // 다음 피해까지 쌓인 시간

    public OscarCrucia(int slot, GameData data, Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected boolean basicAttack(Battle battle) {
        int dir = Game.forwardY(slot());
        double y0 = y() + dir * Game.BODY_HALF_H;
        double wall = enemyWallY();
        double bx = Hitbox.clamp(handX(basicSkill().param("muzzleX")), 0, Game.FIELD_WIDTH); // 지팡이 줄
        beam(battle, bx, y0, bx, wall);
        // 벽에서 양쪽 45도 한 줄기씩, 다음 벽까지
        for (int side = -1; side <= 1; side += 2) {
            double tx = side > 0 ? Game.FIELD_WIDTH - bx : bx;
            double t = Math.min(tx, Game.FIELD_HEIGHT);
            if (t > 0) beam(battle, bx, wall, bx + side * t, wall - dir * t);
        }
        return true;
    }

    @Override
    protected void ultimateAttack(Battle battle) {
        fieldLeftMs = ultimateSkill().param("durationMs");
        fieldTickMs = 0;
    }

    // 줄기 하나: 이펙트 + 피해
    private void beam(Battle battle, double x1, double y1, double x2, double y2) {
        GameData.Skill basic = basicSkill();
        double width = basic.param("beamWidth");
        battle.addTimedEffect(EffectKind.OSCAR_LASER, slot(), x1, y1, x2, y2, width, LASER_MS);
        GameCharacter target = battle.opponent(this);
        if (Hitbox.segment(x1, y1, x2, y2, width, target)) {
            battle.damage(this, target, basic.id(), basic.damage(), target.x(), target.y());
            battle.addTimedEffect(EffectKind.OSCAR_HIT, slot(), target.x(), target.y(), target.x(), target.y(), 0,
                    HIT_MS);
        }
    }

    // 상대가 진영 안이면 둔화, tickMs 마다 피해
    @Override
    protected void update(double dt, double dtMs, Battle battle) {
        if (fieldLeftMs <= 0) return;
        GameData.Skill ult = ultimateSkill();
        GameCharacter target = battle.opponent(this);
        boolean inside = Hitbox.band(Game.enemyHalfTop(slot()), Game.enemyHalfBottom(slot()), target);
        if (inside) target.apply(StatusEffect.SLOW, FIELD_SLOW_MS, ult.param("slowPercent") / 100.0);
        fieldTickMs += dtMs;
        while (fieldTickMs >= ult.param("tickMs")) {
            fieldTickMs -= ult.param("tickMs");
            if (inside) {
                battle.damage(this, target, ult.id(), (int) ult.param("tickDamage"), target.x(), target.y());
                battle.addTimedEffect(EffectKind.OSCAR_FIELD_HIT, slot(), target.x(), target.y(), target.x(),
                        target.y(), 0, FIELD_HIT_MS);
            }
        }
        fieldLeftMs -= dtMs;
    }

    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer, Battle battle) {
        if (fieldLeftMs > 0) {
            out.add(Battle.effect(EffectKind.OSCAR_FIELD, slot(), 0, Game.enemyHalfTop(slot()),
                    Game.FIELD_WIDTH, Game.enemyHalfBottom(slot()), 0,
                    1 - fieldLeftMs / ultimateSkill().param("durationMs")));
        }
    }
}
