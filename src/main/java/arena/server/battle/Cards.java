package arena.server.battle;

import arena.common.EffectKind;
import arena.common.GameData.Skill;
import arena.server.battle.Fighter.Status;

// 카드 12장이 하는 일: 카드 이름으로 찾아서 그 카드 동작만 함 (수치는 data/cards.properties)
final class Cards {
    private Cards() {
    }

    // 카드 사용, false = 못 씀 (쿨타임 안 돎)
    static boolean use(Fighter f, Skill s, Battle b) {
        switch (s.id()) {
            case "meteor" -> meteor(f, s, b);
            case "blink" -> {
                return f.blink(s.get("range"), b);
            }
            case "barrier" -> f.apply(Status.BARRIER, s.get("durationMs"), s.get("shield"));
            case "haste" -> f.apply(Status.HASTE, s.get("durationMs"), s.get("speedPercent") / 100);
            case "heal" -> f.heal((int) s.get("heal"), b);
            default -> b.fireProjectiles(f, s); // 나머지는 투사체 카드
        }
        return true;
    }

    // 투사체가 상대에 닿음
    static void hit(Projectile p, Fighter t, Battle b) {
        Skill s = p.skill;
        switch (s.id()) {
            case "fireball" -> explode(p, b);
            case "ice_shard" -> {
                b.damage(p.owner, t, s.id(), s.damage(), p.x, p.y);
                t.apply(Status.SLOW, s.get("slowMs"), s.get("slowPercent") / 100);
            }
            case "vine_snare" -> {
                b.damage(p.owner, t, s.id(), s.damage(), p.x, p.y);
                t.apply(Status.ROOT, s.get("rootMs"), 0);
            }
            case "spark" -> {
                b.damage(p.owner, t, s.id(), s.damage(), p.x, p.y);
                p.knockback(t, s.get("knockback"));
            }
            default -> b.damage(p.owner, t, s.id(), s.damage(), p.x, p.y); // 트리플 샷, 랜스, 추적 구체
        }
    }

    // 투사체가 벽·사거리 끝에서 사라짐: 파이어볼만 그 자리에서 터짐
    static void miss(Projectile p, Battle b) {
        if (p.skill.id().equals("fireball")) explode(p, b);
    }

    // 파이어볼 폭발: 반경 explodeRadius 안이면 피해
    private static void explode(Projectile p, Battle b) {
        double r = p.skill.get("explodeRadius");
        b.effect(EffectKind.EXPLODE, p.owner.slot, p.x, p.y, p.x, p.y, r, 350);
        Fighter t = b.opponent(p.owner);
        if (Hitbox.circle(p.x, p.y, r, t)) b.damage(p.owner, t, p.skill.id(), p.skill.damage(), p.x, p.y);
    }

    // 메테오: 지금 상대 자리에 예고 원 → delayMs 뒤 낙하, 원 안이면 피해
    private static void meteor(Fighter f, Skill s, Battle b) {
        Battle.Point p = b.targetPoint(f);
        double r = s.get("radius");
        b.warn(EffectKind.METEOR_WARN, f.slot, p.x(), p.y(), p.x(), p.y(), r, s.get("delayMs"), () -> {
            b.effect(EffectKind.METEOR_IMPACT, f.slot, p.x(), p.y(), p.x(), p.y(), r, 450);
            Fighter t = b.opponent(f);
            if (Hitbox.circle(p.x(), p.y(), r, t)) b.damage(f, t, s.id(), s.damage(), p.x(), p.y());
        });
    }
}
