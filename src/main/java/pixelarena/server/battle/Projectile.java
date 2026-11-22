package pixelarena.server.battle;

import pixelarena.common.Game;
import pixelarena.common.GameData;

// 날아가는 투사체 하나(카드 스킬, 임시 캐릭터 기술). 스스로 날아가고, 상대에게 닿으면 피해를 준다.
final class Projectile {
    final int owner;
    final GameData.Skill skill;
    double x;
    double y;
    final double vx;
    final double vy;
    private double traveled;

    Projectile(int owner, GameData.Skill skill, double x, double y, double vx, double vy) {
        this.owner = owner;
        this.skill = skill;
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
    }

    // 한 틱 이동. 맞혔거나 사거리·전장 밖이면 false(사라짐).
    boolean tick(double dt, BattleTools battle) {
        x += vx * dt;
        y += vy * dt;
        traveled += skill.speed() * dt;
        GameCharacter shooter = battle.character(owner);
        GameCharacter target = battle.opponent(shooter);
        if (Hitbox.circle(x, y, skill.radius(), target)) {
            battle.damage(shooter, target, skill.id(), skill.damage(), x, y);
            return false;
        }
        return traveled < skill.range() && !outOfField();
    }

    private boolean outOfField() {
        double m = skill.radius();
        return x < -m || y < -m || x > Game.FIELD_WIDTH + m || y > Game.FIELD_HEIGHT + m;
    }

    Game.ProjectileView view() {
        return new Game.ProjectileView(owner, skill.id(), (float) x, (float) y, (float) vx, (float) vy,
                (float) skill.radius());
    }
}
