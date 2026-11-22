package pixelarena.server.battle.character;

import pixelarena.common.Game.Ability;
import pixelarena.common.GameData;
import pixelarena.server.battle.Battle;
import pixelarena.server.battle.Fighter;

// 나자르. 전용 기술은 아직 없다.
// 임시: 기본 공격·궁극기 모두 정면으로 투사체를 쏜다(skills.properties 의 "(임시 동작)" 수치).
final class NazarSkills implements CharacterSkills {

    @Override
    public boolean use(Fighter user, Ability ability, GameData.Skill skill, Battle battle) {
        battle.fireProjectile(user, skill);
        return true;
    }
}
