package pixelarena.server.battle.character;

import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.BattleTools;
import pixelarena.server.battle.GameCharacter;

// 오스카 크루시아. 전용 기술은 아직 없다.
// 임시: 기본 공격·궁극기 모두 정면으로 투사체를 쏜다(character_skills.properties 의 "(임시 동작)" 수치).
public final class OscarCrucia extends GameCharacter {

    public OscarCrucia(int slot, GameData data, Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected boolean basicAttack(BattleTools battle) {
        battle.fireProjectile(this, basicSkill());
        return true;
    }

    @Override
    protected void ultimateAttack(BattleTools battle) {
        battle.fireProjectile(this, ultimateSkill());
    }
}
