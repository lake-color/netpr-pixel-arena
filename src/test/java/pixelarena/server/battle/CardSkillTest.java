package pixelarena.server.battle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;

// 카드 8장의 동작(cards.properties 의 kind 와 덧붙는 수치).
class CardSkillTest {
    private static final double TICK_MS = 1000.0 / Game.TICK_RATE;
    private final GameData data = GameData.load();
    // 쏘는 쪽(슬롯 0): 스킬 1·2·3 = 아이스 샤드·스파크·메테오 / 블링크·수호 결계·파이어볼
    private final Loadout shooterA = new Loadout("nova", List.of("ice_shard", "spark", "meteor"));
    private final Loadout shooterB = new Loadout("nova", List.of("blink", "barrier", "fireball"));
    private final Loadout target = new Loadout("nazar", List.of("fireball", "lance", "spark"));

    private static void run(Battle w, double ms) {
        for (int i = 0; i < Math.round(ms / TICK_MS); i++) {
            w.tick(TICK_MS);
        }
    }

    // 키를 한 틱 누른다.
    private static void press(Battle w, int slot, int mask) {
        w.input(slot, mask);
        w.tick(TICK_MS);
        w.input(slot, 0);
    }

    // ms 동안 skillId 로 slot 이 맞은 횟수.
    private static int hitsBy(Battle w, String skillId, double ms) {
        int n = 0;
        for (int i = 0; i < Math.round(ms / TICK_MS); i++) {
            w.tick(TICK_MS);
            n += (int) w.lastHits().stream().filter(h -> h.skillId().equals(skillId)).count();
        }
        return n;
    }

    private static boolean hasEffect(Battle w, EffectKind kind) {
        return w.snapshot(0).effects().stream().anyMatch(e -> e.kind() == kind);
    }

    @Test
    void eightCardsWithKnownKinds() {
        assertEquals(8, data.cards().size());
        for (GameData.Card c : data.cards()) {
            assertTrue(GameData.Card.KINDS.contains(c.kind()), c.id());
        }
        assertEquals("meteor", data.card("meteor").kind());
        assertEquals("projectile", data.card("fireball").kind());
    }

    @Test
    void fireballExplodesAtWallAndHitsNearbyTarget() {
        Battle w = new Battle(data, shooterB, target);
        // 화염구는 x = 가운데로 곧장 위 벽까지. 상대는 옆으로 비켜 벽에 붙어 있어 직접은 안 맞는다.
        w.character(1).teleportForTest(Game.FIELD_WIDTH / 2.0 + 40, Game.BODY_HALF_H);
        w.character(0).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.FIELD_HEIGHT - Game.SPAWN_MARGIN);
        press(w, 0, Action.SKILL_3.bit());
        boolean exploded = false;
        int hits = 0;
        for (int i = 0; i < 90; i++) {
            w.tick(TICK_MS);
            hits += (int) w.lastHits().stream().filter(h -> h.skillId().equals("fireball")).count();
            exploded |= hasEffect(w, EffectKind.CARD_EXPLOSION);
        }
        assertTrue(exploded, "벽에 닿으면 터진다");
        assertEquals(1, hits, "폭발 범위 안이면 맞는다");
    }

    @Test
    void iceShardSlowsTarget() {
        Battle w = new Battle(data, shooterA, target);
        press(w, 0, Action.SKILL_1.bit());
        assertEquals(1, hitsBy(w, "ice_shard", 1000));
        // 1초 안에 맞았으니 1.5초 둔화가 아직 남아 있다
        assertTrue(w.character(1).has(StatusEffect.SLOW));
        assertTrue(hasEffect(w, EffectKind.SLOWED));
    }

    @Test
    void sparkPushesTargetTowardItsWall() {
        Battle w = new Battle(data, shooterA, target);
        // 스파크는 사거리가 짧다(260): 가까이 붙인다
        w.character(0).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.FIELD_HEIGHT / 2.0 + 60);
        w.character(1).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.FIELD_HEIGHT / 2.0 - 80);
        double before = w.character(1).y();
        press(w, 0, Action.SKILL_2.bit());
        assertEquals(1, hitsBy(w, "spark", 600));
        assertEquals(before - data.skill("spark").param("knockback"), w.character(1).y(), 0.01,
                "위쪽 상대는 위(자기 벽 쪽)로 밀린다");
    }

    @Test
    void meteorFallsWhereTargetStoodAndCanBeDodged() {
        Battle w = new Battle(data, shooterA, target);
        press(w, 0, Action.SKILL_3.bit());
        assertTrue(hasEffect(w, EffectKind.CARD_METEOR_WARN), "떨어질 자리 예고");
        assertEquals(1, hitsBy(w, "meteor", 1000), "가만히 있으면 맞는다");

        Battle dodge = new Battle(data, shooterA, target);
        press(dodge, 0, Action.SKILL_3.bit());
        dodge.input(1, Action.MOVE_LEFT.bit()); // 0.8초면 충분히 빠져나간다
        assertEquals(0, hitsBy(dodge, "meteor", 1000));
    }

    @Test
    void blinkJumpsInHeldDirectionOrBackward() {
        Battle w = new Battle(data, shooterB, target);
        double x = w.character(0).x();
        press(w, 0, Action.SKILL_1.bit() | Action.MOVE_LEFT.bit());
        double distance = data.skill("blink").range();
        assertTrue(x - w.character(0).x() >= distance - 1, "왼쪽으로 순간이동(이동 한 틱 포함)");
        assertTrue(hasEffect(w, EffectKind.CARD_BLINK));

        Battle back = new Battle(data, shooterB, target);
        back.character(0).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.FIELD_HEIGHT / 2.0 + 100);
        press(back, 0, Action.SKILL_1.bit());
        assertEquals(Game.FIELD_HEIGHT / 2.0 + 100 + distance, back.character(0).y(), 0.01, "안 누르면 뒤로");
    }

    @Test
    void hiddenBlinkIsNotSentToOpponent() {
        Battle w = new Battle(data, new Loadout("ryuheon", List.of("blink", "barrier", "fireball")), target);
        w.character(0).apply(StatusEffect.HIDDEN, 3000, 0);
        press(w, 0, Action.SKILL_1.bit());
        assertTrue(w.snapshot(0, 0).effects().stream().anyMatch(e -> e.kind() == EffectKind.CARD_BLINK), "본인은 보인다");
        assertFalse(w.snapshot(0, 1).effects().stream().anyMatch(e -> e.kind() == EffectKind.CARD_BLINK),
                "숨은 위치가 새지 않는다");
    }

    @Test
    void blinkCannotLeaveOwnHalf() {
        Battle w = new Battle(data, shooterB, target);
        w.character(0).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.ownMinY(0) + 10);
        press(w, 0, Action.SKILL_1.bit() | Action.MOVE_UP.bit());
        assertEquals(Game.ownMinY(0), w.character(0).y(), 0.01);
    }

    @Test
    void barrierAbsorbsDamageThenExpires() {
        Battle w = new Battle(data, shooterB, target);
        press(w, 0, Action.SKILL_2.bit());
        int shield = (int) data.skill("barrier").param("shield");
        assertEquals(shield, w.character(0).shield());
        assertTrue(hasEffect(w, EffectKind.CARD_BARRIER));
        int hp = w.character(0).hp();
        w.character(0).takeDamage(5);
        assertEquals(hp, w.character(0).hp(), "결계가 먼저 막는다");
        assertEquals(shield - 5, w.character(0).shield());
        // 상대(나자르) 공격이 닿지 않게 비켜선 채 지속 시간이 지나면 사라진다
        w.character(0).teleportForTest(Game.BODY_HALF_W, Game.FIELD_HEIGHT - Game.BODY_HALF_H);
        run(w, data.skill("barrier").param("durationMs") + 50);
        assertEquals(0, w.character(0).shield());
        assertFalse(hasEffect(w, EffectKind.CARD_BARRIER));
    }
}
