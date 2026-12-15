package pixelarena.server.battle;

import pixelarena.common.Game;
import pixelarena.common.GameData;

// 날아가는 투사체(카드 스킬)
// - 상대에 닿으면 피해
// - explodeRadius: 닿거나 벽·사거리 끝에서 범위 폭발
// - slowMs · knockback: 맞힌 뒤 효과
final class Projectile {
    final int owner;
    final GameData.Skill skill;
    double x;
    double y;
    double vx;
    double vy;
    private double traveled;

    Projectile(int owner, GameData.Skill skill, double x, double y, double vx, double vy) {
        this.owner = owner;
        this.skill = skill;
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
    }

    // 한 틱 이동, 맞혔거나 범위 밖이면 false
    boolean tick(double dt, Battle battle) {
        GameCharacter shooter = battle.character(owner);
        GameCharacter target = battle.opponent(shooter);
        double homing = skill.param("homing", 0);
        if (homing > 0 && !target.hidden()) { // 초당 homing 도까지 꺾음(숨은 상대 제외)
            double want = Math.atan2(target.y() - y, target.x() - x);
            double now = Math.atan2(vy, vx);
            double diff = Math.atan2(Math.sin(want - now), Math.cos(want - now));
            double step = Math.toRadians(homing) * dt;
            double a = now + Math.max(-step, Math.min(step, diff));
            double speed = Math.hypot(vx, vy);
            vx = Math.cos(a) * speed;
            vy = Math.sin(a) * speed;
        }
        x += vx * dt;
        y += vy * dt;
        traveled += skill.speed() * dt;
        double explode = skill.param("explodeRadius", 0);
        if (Hitbox.circle(x, y, skill.radius(), target)) {
            if (explode > 0) {
                battle.explode(shooter, skill, x, y, explode);
            } else if (battle.damage(shooter, target, skill.id(), skill.damage(), x, y)) {
                onHit(target);
            }
            return false;
        }
        if (traveled < skill.range() && !outOfField()) return true;
        if (explode > 0) { // 벽·사거리 끝에서도 터짐
            battle.explode(shooter, skill, Hitbox.clamp(x, 0, Game.FIELD_WIDTH), Hitbox.clamp(y, 0, Game.FIELD_HEIGHT),
                    explode);
        }
        return false;
    }

    // 맞힌 뒤 효과: 둔화(아이스 샤드), 속박(덩굴), 밀치기(스파크)
    private void onHit(GameCharacter target) {
        double slowMs = skill.param("slowMs", 0);
        if (slowMs > 0) target.apply(StatusEffect.SLOW, slowMs, skill.param("slowPercent") / 100.0);
        double rootMs = skill.param("rootMs", 0);
        if (rootMs > 0) target.apply(StatusEffect.ROOT, rootMs, 0);
        double push = skill.param("knockback", 0);
        if (push > 0) {
            double len = Math.hypot(vx, vy);
            target.push(vx / len * push, vy / len * push);
        }
    }

    private boolean outOfField() {
        double m = skill.radius();
        return x < -m || y < -m || x > Game.FIELD_WIDTH + m || y > Game.FIELD_HEIGHT + m;
    }

    Game.ProjectileView view() {
        return new Game.ProjectileView(owner, skill.id(), (float) x, (float) y, (float) vx, (float) vy);
    }
}
