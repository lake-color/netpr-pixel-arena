package pixelarena.server.battle.character;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.GameData;
import pixelarena.server.battle.Battle;
import pixelarena.server.battle.Fighter;
import pixelarena.server.battle.Hitbox;

// 노바.
// 기본 공격: 상대 위치에 고정된 조준선 → aimDelayMs 뒤 레이저 격발, 원형 피해.
// 궁극기: durationMs 동안 강화(Fighter.empower). 강화 비율은 궁극기 params(…Percent).
final class NovaSkills implements CharacterSkills {

    private static final double LASER_MS = 300; // 격발 뒤 레이저가 남는 시간, 임시값
    private static final double BLAST_MS = 300; // 임시값

    // 생긴 순간 자리에 고정된 조준선.
    private static final class Aim {
        final int owner;
        final double x;
        final double y;
        final double totalMs;
        double leftMs;

        Aim(int owner, double x, double y, double delayMs) {
            this.owner = owner;
            this.x = x;
            this.y = y;
            this.totalMs = delayMs;
            this.leftMs = delayMs;
        }
    }

    private final List<Aim> aims = new ArrayList<>();

    @Override
    public boolean use(Fighter p, Ability ability, GameData.Skill skill, Battle battle) {
        if (ability == Ability.ULTIMATE) {
            p.empower(skill.param("durationMs"));
            return true;
        }
        Fighter target = battle.opponent(p);
        // 상대 위치를 받지 못하면(숨음) 조준선을 만들 수 없다.
        if (target.hidden() || target.hp() <= 0) {
            return false;
        }
        aims.add(new Aim(p.slot(), target.x(), target.y(), skill.param("aimDelayMs")));
        return true;
    }

    private static double radius(Fighter nova) {
        return nova.skill(Ability.BASIC).radius() * (1 + nova.bonus("basicRadiusPercent"));
    }

    @Override
    public void update(double dt, double dtMs, Battle battle) {
        Iterator<Aim> it = aims.iterator();
        while (it.hasNext()) {
            Aim aim = it.next();
            aim.leftMs -= dtMs;
            if (aim.leftMs > 0) {
                continue;
            }
            it.remove();
            Fighter nova = battle.fighter(aim.owner);
            GameData.Skill basic = nova.skill(Ability.BASIC);
            double radius = radius(nova);
            int damage = (int) Math.round(basic.damage() * (1 + nova.bonus("basicDamagePercent")));
            double gunY = nova.y() + Game.forwardY(nova.slot()) * Game.BODY_HALF_H;
            battle.addTimedEffect(EffectKind.NOVA_LASER, nova.slot(), nova.x(), gunY, aim.x, aim.y, 0, LASER_MS);
            battle.addTimedEffect(nova.empowered() ? EffectKind.NOVA_BLAST_EMPOWERED : EffectKind.NOVA_BLAST,
                    nova.slot(), aim.x, aim.y, aim.x, aim.y, radius, BLAST_MS);
            Fighter target = battle.opponent(nova);
            if (Hitbox.circle(aim.x, aim.y, radius, target)) {
                battle.damage(nova.slot(), target, basic.id(), damage, aim.x, aim.y);
            }
        }
    }

    @Override
    public void addEffects(List<Game.EffectView> out, int viewer, Battle battle) {
        for (Aim a : aims) {
            out.add(Battle.effect(EffectKind.NOVA_AIM, a.owner, a.x, a.y, a.x, a.y, radius(battle.fighter(a.owner)),
                    1 - a.leftMs / a.totalMs));
        }
    }
}
