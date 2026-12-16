package arena.server.battle;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData.Skill;
import arena.server.battle.Fighter.Status;

// 카드 투사체: 날아가다 상대 몸통(원 판정)에 닿으면 피해, 사거리 끝·전장 밖이면 사라짐
// - 카드 수치에 있으면: explodeRadius 폭발, slowMs 둔화, rootMs 속박, knockback 밀침, homing 휨(초당 각도)
final class Projectile {
    private final Fighter owner; // 사용 주인
    private final Skill skill;
    private double x; // 현재 X 좌표
    private double y; // 현재 Y 좌표
    private double vx; // X축 속도 (추적 구체는 매 틱 바뀜)
    private double vy; // Y축 속도
    private double traveled; // 누적 이동거리, 사거리 판단용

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
        if (skill.get("homing") > 0 && !target.hidden()) turnToward(target, dt); // 추적구체 동작 판단
        x += vx * dt; y += vy * dt; traveled += Math.hypot(vx, vy) * dt; // 이동

        // 적중 및 소멸처리
        if (Hitbox.circle(x, y, skill.get("radius"), target)) {
            hit(target, b);
            return false;
        }
        boolean out = x < 0 || x > Game.FIELD_W || y < 0 || y > Game.FIELD_H;
        if (!out && traveled < skill.get("range")) return true;

        x = Hitbox.clamp(x, 0, Game.FIELD_W);
        y = Hitbox.clamp(y, 0, Game.FIELD_H);
        explode(b);

        return false;
    }

    // 상대 쪽으로 초당 homing 도까지 꺾음, 추적구체 동작
    private void turnToward(Fighter t, double dt) {
        double speed = Math.hypot(vx, vy);
        double now = Math.atan2(vy, vx);
        double want = Math.atan2(t.y() - y, t.x() - x);
        double diff = Math.atan2(Math.sin(want - now), Math.cos(want - now)); // 진행각과 목표각 차이의 최단 각도차
        double max = Math.toRadians(skill.get("homing")) * dt;
        double a = now + Hitbox.clamp(diff, -max, max);
        vx = Math.cos(a) * speed;
        vy = Math.sin(a) * speed;
    }

    // 투사체 적중 처리
    private void hit(Fighter t, Battle b) {
        // 범위 폭발동작 스킬 판정 및 처리
        if (skill.get("explodeRadius") > 0) {
            explode(b);
            return;
        }

        // 데미지 적용 및 상태이상 판정 및 적용
        b.damage(owner, t, skill.id(), skill.damage(), x, y);
        if (skill.get("slowMs") > 0) t.apply(Status.SLOW, skill.get("slowMs"), skill.get("slowPercent") / 100);
        if (skill.get("rootMs") > 0) t.apply(Status.ROOT, skill.get("rootMs"), 0);
        double push = skill.get("knockback");
        if (push > 0) {
            double len = Math.hypot(vx, vy);
            t.push(vx / len * push, vy / len * push);
        }
    }

    // 범위 폭발동작 스킬 처리 (폭발 없는 카드는 그냥 사라짐)
    private void explode(Battle b) {
        double r = skill.get("explodeRadius"); if (r <= 0) return; // 폭발 반경 판정

        b.effect(EffectKind.EXPLODE, owner.slot, x, y, x, y, r, 350);
        Fighter t = b.opponent(owner);
        if (Hitbox.circle(x, y, r, t)) b.damage(owner, t, skill.id(), skill.damage(), x, y);
    }

    // 클라이언트에 전달하거나 그릴때 사용하는 경량 뷰 객체
    Game.ProjectileView view() {
        return new Game.ProjectileView(owner.slot, skill.id(), (float) x, (float) y, (float) vx, (float) vy);
    }
}
