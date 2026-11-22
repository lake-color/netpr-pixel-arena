package pixelarena.server.battle;

import pixelarena.common.GameData;

// 카드 스킬 한 장: 고른 카드에 따라 캐릭터마다 다르다. 쿨타임을 직접 가지고, 쓰면 정면으로 투사체를 쏜다.
final class CardSkill {
    final GameData.Skill skill;
    private double cooldownMs;

    CardSkill(GameData.Skill skill) {
        this.skill = skill;
    }

    double cooldownLeft() {
        return cooldownMs;
    }

    void coolDown(double dtMs) {
        cooldownMs = Math.max(0, cooldownMs - dtMs);
    }

    boolean ready() {
        return cooldownMs <= 0;
    }

    void fire(GameCharacter user, BattleTools battle) {
        battle.fireProjectile(user, skill);
        cooldownMs = skill.cooldownMs();
    }
}
