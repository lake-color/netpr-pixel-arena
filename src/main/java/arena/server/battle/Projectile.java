package arena.server.battle;

import arena.common.Game;
import arena.common.GameData.Skill;

// 날아가는 카드 투사체: 상대 몸통(원 판정)에 닿거나 사거리 끝·전장 밖이면 사라짐
// - 닿았을 때·사라질 때 하는 일은 카드마다 다름 → Cards.hit, Cards.miss
final class Projectile {
    final Fighter owner;
    final Skill skill;
    double x;
    double y;
    private double vx; // 초당 이동량 (추적 구체는 매 틱 바뀜)
    private double vy;
    private double traveled; // 지금까지 날아간 거리 (사거리 판단)

    Projectile(Fighter owner, Skill skill, double x, double y, double vx, double vy) {
        this.owner = owner;
        this.skill = skill;
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
    }

    // false = 소멸
    boolean tick(double dt, Battle b) {
        Fighter target = b.opponent(owner);
        if (skill.id().equals("homing_orb") && !target.hidden()) turnToward(target, dt); // 추적 구체
        x += vx * dt; y += vy * dt; traveled += Math.hypot(vx, vy) * dt;

        // 적중 및 소멸 처리
        if (Hitbox.circle(x, y, skill.get("radius"), target)) {
            Cards.hit(this, target, b);
            return false;
        }
        boolean out = x < 0 || x > Game.FIELD_W || y < 0 || y > Game.FIELD_H;
        if (!out && traveled < skill.get("range")) return true;
        x = Hitbox.clamp(x, 0, Game.FIELD_W);
        y = Hitbox.clamp(y, 0, Game.FIELD_H);
        Cards.miss(this, b);
        return false;
    }

    // 상대 쪽으로 초당 homing 도까지 꺾음
    private void turnToward(Fighter t, double dt) {
        double speed = Math.hypot(vx, vy);
        double now = Math.atan2(vy, vx);
        double want = Math.atan2(t.y() - y, t.x() - x);
        double diff = Math.atan2(Math.sin(want - now), Math.cos(want - now)); // 진행각과 목표각의 가까운 쪽 차이
        double max = Math.toRadians(skill.get("homing")) * dt;
        double a = now + Hitbox.clamp(diff, -max, max);
        vx = Math.cos(a) * speed;
        vy = Math.sin(a) * speed;
    }

    // 날아가던 방향으로 distance 만큼 밀어냄
    void knockback(Fighter t, double distance) {
        double len = Math.hypot(vx, vy);
        t.push(vx / len * distance, vy / len * distance);
    }

    // 클라이언트에 보내는 모습
    Game.ProjectileView view() {
        return new Game.ProjectileView(owner.slot, skill.id(), (float) x, (float) y, (float) vx, (float) vy);
    }
}
