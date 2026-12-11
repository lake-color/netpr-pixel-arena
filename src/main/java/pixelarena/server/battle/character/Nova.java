package pixelarena.server.battle.character;

import java.util.ArrayList;
import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.Battle;
import pixelarena.server.battle.GameCharacter;
import pixelarena.server.battle.Hitbox;
import pixelarena.server.battle.StatusEffect;

// 노바.
// 기본 공격: 상대 위치(숨었으면 상대 진영 안 무작위)에 고정된 조준선 → aimDelayMs 뒤 레이저 격발, 원형 피해.
// 궁극기: durationMs 동안 강화 (이동 속도, 기본 공격 쿨타임·범위·피해).
public final class Nova extends GameCharacter {

    private static final double LASER_MS = 300; // 격발 뒤 레이저가 남는 시간, 임시값
    private static final double BLAST_MS = 300; // 임시값

    private final List<Battle.Mark> aims = new ArrayList<>(); // 생긴 순간 자리에 고정된 조준선

    public Nova(int slot, GameData data, Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected boolean basicAttack(Battle battle) {
        if (battle.opponent(this).hp() <= 0) {
            return false;
        }
        aims.add(battle.markOpponent(this, basicSkill().param("aimDelayMs"))); // 숨었으면 상대 진영 아무 데
        return true;
    }

    @Override
    protected void ultimateAttack(Battle battle) {
        GameData.Skill ult = ultimateSkill();
        double ms = ult.param("durationMs");
        apply(StatusEffect.MOVE_SPEED_UP, ms, ult.param("moveSpeedPercent") / 100.0);
        apply(StatusEffect.BASIC_COOLDOWN_DOWN, ms, ult.param("basicCooldownPercent") / 100.0);
        apply(StatusEffect.BASIC_RADIUS_UP, ms, ult.param("basicRadiusPercent") / 100.0);
        apply(StatusEffect.BASIC_DAMAGE_UP, ms, ult.param("basicDamagePercent") / 100.0);
        apply(StatusEffect.EMPOWERED, ms, 0); // 화면 오라·강화 폭발 그림
    }

    private double radius() {
        return basicSkill().radius() * (1 + value(StatusEffect.BASIC_RADIUS_UP));
    }

    // 시간이 다 된 조준선 격발: 레이저·폭발 이펙트, 원 범위에 맞으면 피해.
    @Override
    protected void update(double dt, double dtMs, Battle battle) {
        aims.removeIf(aim -> {
            if (!aim.due(dtMs)) {
                return false;
            }
            GameData.Skill basic = basicSkill();
            double radius = radius();
            int damage = (int) Math.round(basic.damage() * (1 + value(StatusEffect.BASIC_DAMAGE_UP)));
            double gunY = y() + Game.forwardY(slot()) * Game.BODY_HALF_H;
            battle.addTimedEffect(EffectKind.NOVA_LASER, slot(), x(), gunY, aim.x, aim.y, 0, LASER_MS);
            battle.addTimedEffect(empowered() ? EffectKind.NOVA_BLAST_EMPOWERED : EffectKind.NOVA_BLAST,
                    slot(), aim.x, aim.y, aim.x, aim.y, radius, BLAST_MS);
            GameCharacter target = battle.opponent(this);
            if (Hitbox.circle(aim.x, aim.y, radius, target)) {
                battle.damage(this, target, basic.id(), damage, aim.x, aim.y);
            }
            return true;
        });
    }

    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer, Battle battle) {
        for (Battle.Mark a : aims) {
            out.add(Battle.effect(EffectKind.NOVA_AIM, slot(), a.x, a.y, a.x, a.y, radius(), a.progress()));
        }
    }
}
