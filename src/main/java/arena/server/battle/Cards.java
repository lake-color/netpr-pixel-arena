package arena.server.battle;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData.Skill;
import arena.server.battle.Fighter.Status;

// 카드 12장이 하는 일: 카드 이름으로 찾아서 그 카드 동작만 함 (수치는 data/cards.properties)
final class Cards {
    private Cards() {
    }

    // 카드 사용, false = 못 씀 (쿨타임 안 돎)
    static boolean use(Fighter f, Skill s) {
        switch (s.id()) {
            case "meteor" -> meteor(f, s);
            case "blink" -> {
                return f.blink(s.get("range"));
            }
            case "barrier" -> f.apply(Status.BARRIER, s.get("durationMs"), s.get("shield"));
            case "haste" -> f.apply(Status.HASTE, s.get("durationMs"), s.get("speedPercent") / 100);
            case "heal" -> f.heal((int) s.get("heal"));
            default -> shoot(f, s); // 나머지는 투사체 카드
        }
        return true;
    }

    // 투사체: 정면으로 count 발 부채꼴 (count 없으면 1발)
    private static void shoot(Fighter f, Skill s) {
        int count = Math.max(1, (int) s.get("count"));
        double spread = Math.toRadians(s.get("spreadDegrees"));
        for (int i = 0; i < count; i++) {
            double a = count == 1 ? 0 : -spread / 2 + spread * i / (count - 1);
            double dx = Math.sin(a) * Game.sign(f.slot);
            double dy = Math.cos(a) * f.forward();
            f.battle.addProjectile(new Projectile(f, s, f.x(), f.y() + dy * Game.BODY_HALF_H, dx * s.get("speed"), dy * s.get("speed")));
        }
    }

    // 투사체가 상대에 닿음
    static void hit(Projectile p, Fighter t) {
        Skill s = p.skill;
        if (s.id().equals("fireball")) {
            explode(p);
            return;
        }
        p.owner.battle.damage(p.owner, t, s.id(), s.damage(), p.x, p.y);
        switch (s.id()) { // 추가 효과 (트리플 샷, 랜스, 추적 구체는 피해만)
            case "ice_shard" -> t.apply(Status.SLOW, s.get("slowMs"), s.get("slowPercent") / 100);
            case "vine_snare" -> t.apply(Status.ROOT, s.get("rootMs"), 0);
            case "spark" -> knockback(p, t, s.get("knockback"));
        }
    }

    // 날아가던 방향으로 distance 만큼 밀어냄
    private static void knockback(Projectile p, Fighter t, double distance) {
        double len = Math.hypot(p.vx, p.vy);
        t.push(p.vx / len * distance, p.vy / len * distance);
    }

    // 투사체가 벽·사거리 끝에서 사라짐: 파이어볼만 그 자리에서 터짐
    static void miss(Projectile p) {
        if (p.skill.id().equals("fireball")) explode(p);
    }

    // 파이어볼 폭발: 반경 explodeRadius 안이면 피해
    private static void explode(Projectile p) {
        Battle battle = p.owner.battle;
        double r = p.skill.get("explodeRadius");
        battle.effect(EffectKind.EXPLODE, p.owner.slot, p.x, p.y, p.x, p.y, r, 350);
        Fighter t = battle.opponent(p.owner);

        // 적중 판정 및 처리
        if (Hitbox.circle(p.x, p.y, r, t)) battle.damage(p.owner, t, p.skill.id(), p.skill.damage(), p.x, p.y);
    }

    // 메테오: 지금 상대 자리에 예고 원 → delayMs 뒤 낙하, 원 안이면 피해
    private static void meteor(Fighter f, Skill s) {
        Battle battle = f.battle;
        Battle.Point p = battle.targetPoint(f);
        double r = s.get("radius");
        battle.warn(EffectKind.METEOR_WARN, f.slot, p.x(), p.y(), p.x(), p.y(), r, s.get("delayMs"), () -> {
            battle.effect(EffectKind.METEOR_IMPACT, f.slot, p.x(), p.y(), p.x(), p.y(), r, 450);
            Fighter t = battle.opponent(f);

            // 적중 판정 및 처리
            if (Hitbox.circle(p.x(), p.y(), r, t)) battle.damage(f, t, s.id(), s.damage(), p.x(), p.y());
        });
    }
}
