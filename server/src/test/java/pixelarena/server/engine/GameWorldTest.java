package pixelarena.server.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import pixelarena.shared.data.CharacterDefinition;
import pixelarena.shared.data.GameData;
import pixelarena.shared.data.SkillCardDefinition;
import pixelarena.shared.data.SkillDefinition;
import pixelarena.shared.model.AbilitySlot;
import pixelarena.shared.model.GameEventType;
import pixelarena.shared.model.GameSnapshot;
import pixelarena.shared.model.InputAction;
import pixelarena.shared.model.PlayerSnapshot;
import pixelarena.shared.model.ProjectileSnapshot;
import pixelarena.shared.rules.FacingMode;
import pixelarena.shared.rules.GameRules;

class GameWorldTest {
    private static final double DT = 1000.0 / 30;

    /** 테스트 전용 데이터: 수치를 고정해 결과를 예측 가능하게 한다. */
    private static GameData testData() {
        SkillDefinition shot = new SkillDefinition("shot", "샷", "", "", 600, 10, 1000, 5, 2000, 1, 0);
        SkillDefinition big = new SkillDefinition("big", "큰샷", "", "", 600, 100, 5000, 5, 2000, 1, 0);
        SkillDefinition fan = new SkillDefinition("fan", "부채", "", "", 600, 1, 1000, 5, 2000, 3, 60);
        CharacterDefinition hero = new CharacterDefinition("hero", "영웅", "", "", 100, 300, 20, "shot", "big");
        return new GameData(List.of(shot, big, fan), List.of(hero), List.of(
                new SkillCardDefinition("c1", "카드1", "", "", "shot"),
                new SkillCardDefinition("c2", "카드2", "", "", "fan"),
                new SkillCardDefinition("c3", "카드3", "", "", "shot")));
    }

    private static GameWorld world(FacingMode mode) {
        return new GameWorld(testData(), List.of(
                new PlayerLoadout(0, "hero", List.of("c1", "c2", "c3")),
                new PlayerLoadout(1, "hero", List.of("c1", "c2", "c3"))), mode);
    }

    private static PlayerSnapshot player(GameWorld w, int slot) {
        return w.snapshot(1, 0).player(slot).orElseThrow();
    }

    @Test
    void playersStartOnOppositeSides() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        assertTrue(player(w, 0).y() > GameRules.FIELD_HEIGHT / 2.0, "슬롯 0은 월드 아래쪽");
        assertTrue(player(w, 1).y() < GameRules.FIELD_HEIGHT / 2.0, "슬롯 1은 월드 위쪽");
    }

    @Test
    void moveUpMeansTowardEnemyForBothSides() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        float southY = player(w, 0).y();
        float northY = player(w, 1).y();
        w.applyInput(0, InputAction.MOVE_UP.bit());
        w.applyInput(1, InputAction.MOVE_UP.bit());
        w.tick(DT);
        assertTrue(player(w, 0).y() < southY, "SOUTH의 '위'는 월드 -y");
        assertTrue(player(w, 1).y() > northY, "NORTH의 '위'는 월드 +y (화면 180도 회전)");
    }

    @Test
    void moveRightIsMirroredForNorthPlayer() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        float southX = player(w, 0).x();
        float northX = player(w, 1).x();
        w.applyInput(0, InputAction.MOVE_RIGHT.bit());
        w.applyInput(1, InputAction.MOVE_RIGHT.bit());
        w.tick(DT);
        assertTrue(player(w, 0).x() > southX);
        assertTrue(player(w, 1).x() < northX, "NORTH 화면의 오른쪽은 월드 -x");
    }

    @Test
    void skillFiresForwardFromCurrentPosition() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        w.applyInput(0, InputAction.SKILL_1.bit());
        w.applyInput(1, InputAction.SKILL_1.bit());
        List<WorldEvent> events = w.tick(DT);
        assertEquals(2, events.stream().filter(e -> e.type() == GameEventType.ABILITY_USED).count());

        GameSnapshot snap = w.snapshot(1, 1);
        ProjectileSnapshot south = snap.projectiles().stream().filter(p -> p.ownerSlot() == 0).findFirst().orElseThrow();
        ProjectileSnapshot north = snap.projectiles().stream().filter(p -> p.ownerSlot() == 1).findFirst().orElseThrow();
        assertTrue(south.vy() < 0, "SOUTH 투사체는 위(월드 -y)로");
        assertTrue(north.vy() > 0, "NORTH 투사체는 아래(월드 +y)로");
        assertEquals(player(w, 0).x(), south.x(), 0.01, "발사 위치는 캐릭터 현재 위치 기준");
    }

    @Test
    void cooldownBlocksRefireUntilExpired() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        w.applyInput(0, InputAction.SKILL_1.bit());
        w.tick(DT);
        int fired = 0;
        for (int i = 0; i < 20; i++) { // 약 0.67초 < 쿨타임 1초
            fired += (int) w.tick(DT).stream().filter(e -> e.type() == GameEventType.ABILITY_USED).count();
        }
        assertEquals(0, fired);
        assertTrue(player(w, 0).remainingMs(AbilitySlot.SKILL_1) > 0);
        for (int i = 0; i < 15; i++) {
            fired += (int) w.tick(DT).stream().filter(e -> e.type() == GameEventType.ABILITY_USED).count();
        }
        assertEquals(1, fired, "쿨타임이 끝나면 다시 발사");
    }

    @Test
    void shortTapBetweenTicksStillFires() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        w.applyInput(0, InputAction.SKILL_2.bit());
        w.applyInput(0, 0); // 틱 전에 이미 뗌
        List<WorldEvent> events = w.tick(DT);
        assertEquals(1, events.stream().filter(e -> e.type() == GameEventType.ABILITY_USED).count());
        assertEquals(3, w.snapshot(1, 1).projectiles().size(), "부채꼴 스킬은 3발");
    }

    @Test
    void projectileHitsEnemyAndEndsGame() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        w.applyInput(0, InputAction.ULTIMATE.bit());
        boolean hit = false;
        for (int i = 0; i < 120 && !w.isFinished(); i++) {
            hit |= w.tick(DT).stream().anyMatch(e -> e.type() == GameEventType.HIT && e.slot() == 1);
            w.applyInput(0, 0);
        }
        assertTrue(hit);
        assertTrue(w.isFinished());
        assertEquals(0, w.winnerSlot());
        assertEquals(0, player(w, 1).hp());
    }

    @Test
    void ownProjectileNeverHitsOwner() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        w.applyInput(0, InputAction.SKILL_1.bit());
        for (int i = 0; i < 5; i++) {
            w.tick(DT);
        }
        assertEquals(100, player(w, 0).hp());
    }

    @Test
    void lastMoveDirectionFacingFollowsMovement() {
        GameWorld w = world(FacingMode.LAST_MOVE_DIRECTION);
        w.applyInput(0, InputAction.MOVE_RIGHT.bit());
        w.tick(DT);
        w.applyInput(0, InputAction.SKILL_1.bit());
        w.tick(DT);
        ProjectileSnapshot p = w.snapshot(1, 2).projectiles().get(0);
        assertTrue(p.vx() > 0 && Math.abs(p.vy()) < 1e-3);
    }

    @Test
    void playersStayInsideField() {
        GameWorld w = world(FacingMode.TOWARD_ENEMY_SIDE);
        w.applyInput(0, InputAction.MOVE_DOWN.bit() | InputAction.MOVE_LEFT.bit());
        for (int i = 0; i < 200; i++) {
            w.tick(DT);
        }
        PlayerSnapshot p = player(w, 0);
        assertEquals(20, p.x(), 0.01);
        assertEquals(GameRules.FIELD_HEIGHT - 20, p.y(), 0.01);
        assertFalse(w.isFinished());
    }
}
