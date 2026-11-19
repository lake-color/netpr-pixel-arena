package pixelarena.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.EventType;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

class GameWorldTest {
    private static final double TICK_MS = 1000.0 / Game.TICK_RATE;
    private final GameData data = GameData.load();
    private final Loadout nova = new Loadout("nova", List.of("fireball", "lance", "spark"));

    private GameWorld world() {
        return new GameWorld(data, nova, nova);
    }

    @Test
    void playersStartOnOppositeSides() {
        Game.Snapshot s = world().snapshot(0);
        assertEquals(Game.FIELD_HEIGHT - Game.SPAWN_MARGIN, s.player(0).y(), 0.01);
        assertEquals(Game.SPAWN_MARGIN, s.player(1).y(), 0.01);
    }

    @Test
    void moveUpMeansTowardEnemyForBothPlayersAtFiveTimesSpeed() {
        GameWorld w = world();
        w.input(0, Action.MOVE_UP.bit());
        w.input(1, Action.MOVE_UP.bit());
        for (int i = 0; i < 6; i++) { // 0.1초
            w.tick(TICK_MS);
        }
        // 스트라이커 이동 속도 240 × 5배 × 0.1초 = 120
        Game.Snapshot s = w.snapshot(6);
        assertEquals(Game.FIELD_HEIGHT - Game.SPAWN_MARGIN - 120, s.player(0).y(), 0.5);
        assertEquals(Game.SPAWN_MARGIN + 120, s.player(1).y(), 0.5);
    }

    @Test
    void moveRightIsMirroredForTopPlayer() {
        GameWorld w = world();
        w.input(0, Action.MOVE_RIGHT.bit());
        w.input(1, Action.MOVE_RIGHT.bit());
        w.tick(TICK_MS);
        Game.Snapshot s = w.snapshot(1);
        assertTrue(s.player(0).x() > Game.FIELD_WIDTH / 2.0);
        assertTrue(s.player(1).x() < Game.FIELD_WIDTH / 2.0, "위쪽 플레이어는 화면이 180도 돌아가 있다");
    }

    @Test
    void playerStaysInsideField() {
        GameWorld w = world();
        w.input(0, Action.MOVE_DOWN.bit() | Action.MOVE_LEFT.bit());
        for (int i = 0; i < 120; i++) {
            w.tick(TICK_MS);
        }
        Game.PlayerView p = w.snapshot(0).player(0);
        assertEquals(Game.BODY_HALF_W, p.x(), 0.01);
        assertEquals(Game.FIELD_HEIGHT - Game.BODY_HALF_H, p.y(), 0.01);
    }

    @Test
    void basicAttackFiresAutomaticallyWithoutInput() {
        GameWorld w = world();
        List<Net.Event> events = w.tick(TICK_MS);
        long basics = events.stream()
                .filter(e -> e.type() == EventType.ABILITY_USED && e.abilityId().equals("striker_basic")).count();
        assertEquals(2, basics, "두 플레이어 모두 자동 발사");
        // 쿨타임(1초) 동안은 다시 나가지 않는다
        assertTrue(w.tick(TICK_MS).isEmpty());
    }

    @Test
    void skillFiresOnlyWhenKeyPressedAndRespectsCooldown() {
        GameWorld w = world();
        w.tick(TICK_MS);
        w.input(0, Action.SKILL_1.bit());
        List<Net.Event> events = w.tick(TICK_MS);
        assertEquals(1, events.size());
        assertEquals("fireball", events.get(0).abilityId());
        assertEquals(0, events.get(0).slot());
        assertTrue(w.tick(TICK_MS).isEmpty(), "쿨타임 중에는 다시 발사되지 않는다");
        assertEquals(1, w.snapshot(0).projectiles().stream().filter(p -> p.skillId().equals("fireball")).count());
    }

    @Test
    void shortTapBetweenTicksIsNotLost() {
        GameWorld w = world();
        w.tick(TICK_MS);
        w.input(0, Action.SKILL_2.bit());
        w.input(0, 0);
        assertTrue(w.tick(TICK_MS).stream().anyMatch(e -> e.abilityId().equals("lance")));
    }

    @Test
    void projectilesHitAndFightEndsWithWinner() {
        GameWorld w = world();
        int all = Action.SKILL_1.bit() | Action.SKILL_2.bit() | Action.SKILL_3.bit() | Action.ULTIMATE.bit();
        w.input(0, all); // 제자리에서 사격 (랜스·파이어볼은 시작 거리에서 닿는다)
        boolean hit = false;
        for (int i = 0; i < 60 * 120 && !w.finished(); i++) {
            w.tick(TICK_MS);
            hit |= !w.lastHits().isEmpty();
        }
        assertTrue(hit);
        assertTrue(w.finished());
        assertEquals(0, w.winner());
        assertEquals(0, w.snapshot(0).player(1).hp());
    }

    @Test
    void timeLimitWithEqualHpIsDraw() {
        GameWorld w = world();
        // 둘 다 자기 화면 왼쪽으로 비켜서면 서로 다른 줄에 서서 아무도 안 맞는다.
        w.input(0, Action.MOVE_LEFT.bit());
        w.input(1, Action.MOVE_LEFT.bit());
        int ticks = Game.MATCH_TIME_MS * Game.TICK_RATE / 1000;
        for (int i = 0; i < ticks - 1; i++) {
            w.tick(TICK_MS);
        }
        assertTrue(!w.finished(), "3분 전에는 끝나지 않는다");
        w.tick(TICK_MS);
        assertTrue(w.finished());
        assertEquals(-1, w.winner());
        assertTrue(w.finishReason().startsWith("시간 종료"));
    }

    @Test
    void loadoutValidation() {
        assertNull(data.validate(nova));
        assertNotNull(data.validate(null));
        assertNotNull(data.validate(new Loadout("nobody", List.of("fireball", "lance", "spark"))));
        assertNotNull(data.validate(new Loadout("nova", List.of("fireball", "lance"))));
        assertNotNull(data.validate(new Loadout("nova", List.of("fireball", "lance", "nothing"))));
        assertNotNull(data.validate(new Loadout("nova", List.of("fireball", "fireball", "lance"))));
    }
}
