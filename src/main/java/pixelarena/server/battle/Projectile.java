package pixelarena.server.battle;

import pixelarena.common.Game;
import pixelarena.common.GameData;

// 날아가는 투사체 하나(카드 스킬). 스스로 날아가고, 상대에게 닿으면 피해를 준다.
// 카드 수치에 explodeRadius 가 있으면 닿거나 벽·사거리 끝에서 터지고(범위 피해), slowMs·knockback 은 맞힌 뒤 효과.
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

    // 한 틱 이동. 맞혔거나 사거리·전장 밖이면 false(사라짐).
    boolean tick(double dt, Battle battle) {
        GameCharacter shooter = battle.character(owner);
        GameCharacter target = battle.opponent(shooter);
        double homing = skill.params().getOrDefault("homing", 0.0);
        if (homing > 0 && !target.hidden()) { // 상대 쪽으로 초당 homing 도까지 꺾는다(숨은 상대는 쫓지 않음)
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
        double explode = skill.params().getOrDefault("explodeRadius", 0.0);
        if (Hitbox.circle(x, y, skill.radius(), target)) {
            if (explode > 0) {
                battle.explode(shooter, skill, x, y, explode);
            } else if (battle.damage(shooter, target, skill.id(), skill.damage(), x, y)) {
                onHit(target);
            }
            return false;
        }
        if (traveled < skill.range() && !outOfField()) {
            return true;
        }
        if (explode > 0) { // 벽(전장 끝)이나 사거리 끝에서도 터진다
            battle.explode(shooter, skill, Hitbox.clamp(x, 0, Game.FIELD_WIDTH), Hitbox.clamp(y, 0, Game.FIELD_HEIGHT),
                    explode);
        }
        return false;
    }

    // 맞힌 뒤 덧붙는 효과(카드 수치에 있을 때만): 둔화(아이스 샤드), 속박(속박 덩굴), 밀쳐내기(스파크).
    private void onHit(GameCharacter target) {
        double slowMs = skill.params().getOrDefault("slowMs", 0.0);
        if (slowMs > 0) {
            target.apply(StatusEffect.SLOW, slowMs, skill.param("slowPercent") / 100.0);
        }
        double rootMs = skill.params().getOrDefault("rootMs", 0.0);
        if (rootMs > 0) {
            target.apply(StatusEffect.ROOT, rootMs, 0);
        }
        double push = skill.params().getOrDefault("knockback", 0.0);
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
        return new Game.ProjectileView(owner, skill.id(), (float) x, (float) y, (float) vx, (float) vy,
                (float) skill.radius());
    }
}
