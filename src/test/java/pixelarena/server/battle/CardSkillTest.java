package pixelarena.server.battle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pixelarena.server.battle.BattleTest.hitsDuring;
import static pixelarena.server.battle.BattleTest.press;
import static pixelarena.server.battle.BattleTest.run;

import java.util.List;
import org.junit.jupiter.api.Test;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;

// 스킬 카드 12장 확인. 1P(노바)가 카드를 쓰고, 2P(나자르)가 맞는다. 도구는 BattleTest 것을 쓴다.
class CardSkillTest {
    private final GameData data = GameData.load();
    private final Loadout target = new Loadout("nazar", List.of("fireball", "lance", "spark"));

    // 1P가 cards 를 들고 시작한 전투.
    private Battle battle(String... cards) {
        return new Battle(data, new Loadout("nova", List.of(cards)), target);
    }

    private static boolean shows(Battle w, int viewer, EffectKind kind) {
        return w.snapshot(0, viewer).effects().stream().anyMatch(e -> e.kind() == kind);
    }

    private static final int SKILL_1 = Action.SKILL_1.bit();

    @Test
    void 파이어볼은_벽에_닿으면_터져_주변에_피해() {
        Battle w = battle("fireball", "lance", "spark");
        // 정면으로 곧장 벽까지 간다. 상대는 옆으로 비켜 벽에 붙어 있어 직접은 안 맞는다.
        w.character(1).teleportForTest(Game.FIELD_WIDTH / 2.0 + 40, Game.BODY_HALF_H);
        press(w, 0, SKILL_1);
        assertEquals(1, hitsDuring(w, "fireball", 1500), "폭발 범위 안이면 맞는다");
    }

    @Test
    void 맞히면_아이스_샤드는_둔화_덩굴은_속박_스파크는_밀어내기() {
        Battle ice = battle("ice_shard", "lance", "spark");
        press(ice, 0, SKILL_1);
        assertEquals(1, hitsDuring(ice, "ice_shard", 1000));
        assertTrue(ice.character(1).has(StatusEffect.SLOW));

        Battle vine = battle("vine_snare", "lance", "spark");
        press(vine, 0, SKILL_1);
        assertEquals(1, hitsDuring(vine, "vine_snare", 1000));
        assertTrue(vine.character(1).has(StatusEffect.ROOT));

        Battle spark = battle("spark", "lance", "fireball");
        spark.character(0).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.FIELD_HEIGHT / 2.0 + 60); // 사거리가 짧아 붙인다
        spark.character(1).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.FIELD_HEIGHT / 2.0 - 80);
        double y0 = spark.character(1).y();
        press(spark, 0, SKILL_1);
        assertEquals(1, hitsDuring(spark, "spark", 600));
        assertEquals(y0 - data.skill("spark").param("knockback"), spark.character(1).y(), 0.01, "자기 벽 쪽으로 밀린다");
    }

    @Test
    void 메테오는_상대가_서_있던_자리에_떨어져_비켜서면_피한다() {
        Battle stand = battle("meteor", "lance", "spark");
        press(stand, 0, SKILL_1);
        assertTrue(shows(stand, 0, EffectKind.CARD_METEOR_WARN), "떨어질 자리 예고");
        assertEquals(1, hitsDuring(stand, "meteor", 1000));

        Battle dodge = battle("meteor", "lance", "spark");
        press(dodge, 0, SKILL_1);
        dodge.input(1, Action.MOVE_LEFT.bit());
        assertEquals(0, hitsDuring(dodge, "meteor", 1000));
    }

    @Test
    void 유도구는_상대_쪽으로_휘지만_숨은_상대는_쫓지_않는다() {
        Battle w = battle("homing_orb", "lance", "spark");
        w.character(1).teleportForTest(Game.FIELD_WIDTH / 2.0 + 90, Game.SPAWN_MARGIN); // 곧게 가면 빗나가는 자리
        press(w, 0, SKILL_1);
        assertEquals(1, hitsDuring(w, "homing_orb", 3000));

        Battle hidden = battle("homing_orb", "lance", "spark");
        hidden.character(1).teleportForTest(Game.FIELD_WIDTH / 2.0 + 90, Game.SPAWN_MARGIN);
        hidden.character(1).apply(StatusEffect.HIDDEN, 5000, 0);
        press(hidden, 0, SKILL_1);
        assertEquals(0, hitsDuring(hidden, "homing_orb", 3000));
    }

    @Test
    void 블링크는_누르는_방향으로_안_누르면_뒤로_자기_진영_안에서만() {
        double range = data.skill("blink").range();
        Battle left = battle("blink", "lance", "spark");
        double x0 = left.character(0).x();
        press(left, 0, SKILL_1 | Action.MOVE_LEFT.bit());
        assertTrue(x0 - left.character(0).x() >= range - 1, "왼쪽으로");

        Battle back = battle("blink", "lance", "spark");
        back.character(0).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.FIELD_HEIGHT / 2.0 + 100);
        press(back, 0, SKILL_1);
        assertEquals(Game.FIELD_HEIGHT / 2.0 + 100 + range, back.character(0).y(), 0.01, "안 누르면 뒤로");

        Battle edge = battle("blink", "lance", "spark");
        edge.character(0).teleportForTest(Game.FIELD_WIDTH / 2.0, Game.ownMinY(0) + 10);
        press(edge, 0, SKILL_1 | Action.MOVE_UP.bit());
        assertEquals(Game.ownMinY(0), edge.character(0).y(), 0.01, "가운데 선을 못 넘는다");
    }

    @Test
    void 회복은_최대_체력까지만() {
        Battle w = battle("heal", "lance", "spark");
        w.character(0).teleportForTest(Game.BODY_HALF_W, Game.FIELD_HEIGHT - Game.BODY_HALF_H); // 상대 공격 밖
        w.character(0).takeDamage(30);
        int hp = w.character(0).hp();
        press(w, 0, SKILL_1);
        assertEquals(hp + (int) data.skill("heal").param("heal"), w.character(0).hp());
        Battle full = battle("heal", "lance", "spark");
        press(full, 0, SKILL_1);
        assertEquals(data.character("nova").maxHp(), full.character(0).hp(), "가득 차 있으면 넘치지 않는다");
    }

    @Test
    void 질풍은_잠시_더_빠르게_하고_노바_궁극기_이속을_지우지_않는다() {
        Battle slow = battle("haste", "lance", "spark");
        Battle fast = battle("haste", "lance", "spark");
        press(fast, 0, SKILL_1);
        double x0 = slow.character(0).x();
        slow.input(0, Action.MOVE_LEFT.bit());
        fast.input(0, Action.MOVE_LEFT.bit());
        run(slow, 300);
        run(fast, 300);
        assertTrue(x0 - fast.character(0).x() > (x0 - slow.character(0).x()) * 1.3, "더 멀리 간다");
        run(fast, data.skill("haste").param("durationMs"));
        assertFalse(fast.character(0).has(StatusEffect.HASTE), "시간이 지나면 끝");

        Battle ult = battle("haste", "lance", "spark");
        ult.character(0).skipUltimateStartCooldown();
        press(ult, 0, Action.ULTIMATE.bit());
        run(ult, Game.ULT_FREEZE_MS + 100);
        press(ult, 0, SKILL_1);
        run(ult, data.skill("haste").param("durationMs") + 200);
        assertTrue(ult.character(0).has(StatusEffect.MOVE_SPEED_UP), "질풍이 끝나도 궁극기 이속은 남는다");
    }

    @Test
    void 수호_결계는_먼저_피해를_막고_시간이_지나면_사라진다() {
        Battle w = battle("barrier", "lance", "spark");
        press(w, 0, SKILL_1);
        int shield = (int) data.skill("barrier").param("shield");
        assertEquals(shield, w.character(0).shield());
        int hp = w.character(0).hp();
        w.character(0).takeDamage(5);
        assertEquals(hp, w.character(0).hp(), "결계가 먼저 막는다");
        assertEquals(shield - 5, w.character(0).shield());
        w.character(0).teleportForTest(Game.BODY_HALF_W, Game.FIELD_HEIGHT - Game.BODY_HALF_H); // 상대 공격 밖
        run(w, data.skill("barrier").param("durationMs") + 50);
        assertEquals(0, w.character(0).shield());
    }

    @Test
    void 숨은_동안_쓴_블링크와_회복은_상대_화면에_안_보인다() {
        Battle w = new Battle(data, new Loadout("ryuheon", List.of("blink", "heal", "spark")), target);
        w.character(0).apply(StatusEffect.HIDDEN, 5000, 0);
        w.character(0).takeDamage(20);
        press(w, 0, SKILL_1);
        press(w, 0, Action.SKILL_2.bit());
        for (EffectKind kind : List.of(EffectKind.CARD_BLINK, EffectKind.CARD_HEAL)) {
            assertTrue(shows(w, 0, kind), kind + ": 본인은 보인다");
            assertFalse(shows(w, 1, kind), kind + ": 숨은 위치가 새지 않는다");
        }
    }
}
