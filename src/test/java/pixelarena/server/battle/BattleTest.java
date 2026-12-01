package pixelarena.server.battle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.EventType;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;
import pixelarena.server.battle.character.Persephone;

class BattleTest {
    private static final double TICK_MS = 1000.0 / Game.TICK_RATE;
    private static final List<String> CARDS = List.of("fireball", "lance", "spark");
    private final GameData data = GameData.load();
    // 공통 규칙 테스트용: 기본 공격(비도)이 정면 직선이라 옆으로 비켜서면 맞지 않는 캐릭터
    private final Loadout plain = new Loadout("ryuheon", CARDS);
    private final Loadout nova = new Loadout("nova", CARDS);
    private final Loadout ryuheon = new Loadout("ryuheon", CARDS);

    private Battle world() {
        return new Battle(data, plain, plain);
    }

    // 궁극기 동작만 볼 때: 대전 시작 쿨타임(최소 5초)을 건너뛴다.
    private static Battle ultReady(Battle w) {
        w.character(0).skipUltimateStartCooldown();
        w.character(1).skipUltimateStartCooldown();
        return w;
    }

    private static void run(Battle w, double ms) {
        for (int i = 0; i < Math.round(ms / TICK_MS); i++) {
            w.tick(TICK_MS);
        }
    }

    private static List<Game.EffectView> effects(Battle w, EffectKind kind) {
        return w.snapshot(0).effects().stream().filter(e -> e.kind() == kind).toList();
    }

    @Test
    void playersStartOnOppositeSides() {
        Game.Snapshot s = world().snapshot(0);
        assertEquals(Game.FIELD_HEIGHT - Game.SPAWN_MARGIN, s.player(0).y(), 0.01);
        assertEquals(Game.SPAWN_MARGIN, s.player(1).y(), 0.01);
    }

    @Test
    void moveUpMeansTowardEnemyForBothPlayersAtScaledSpeed() {
        Battle w = world();
        w.input(0, Action.MOVE_UP.bit());
        w.input(1, Action.MOVE_UP.bit());
        for (int i = 0; i < 6; i++) { // 0.1초
            w.tick(TICK_MS);
        }
        double moved = data.character("ryuheon").moveSpeed() * Game.MOVE_SPEED_SCALE * 0.1;
        Game.Snapshot s = w.snapshot(6);
        assertEquals(Game.FIELD_HEIGHT - Game.SPAWN_MARGIN - moved, s.player(0).y(), 0.5);
        assertEquals(Game.SPAWN_MARGIN + moved, s.player(1).y(), 0.5);
    }

    @Test
    void moveRightIsMirroredForTopPlayer() {
        Battle w = world();
        w.input(0, Action.MOVE_RIGHT.bit());
        w.input(1, Action.MOVE_RIGHT.bit());
        w.tick(TICK_MS);
        Game.Snapshot s = w.snapshot(1);
        assertTrue(s.player(0).x() > Game.FIELD_WIDTH / 2.0);
        assertTrue(s.player(1).x() < Game.FIELD_WIDTH / 2.0, "위쪽 플레이어는 화면이 180도 돌아가 있다");
    }

    @Test
    void playerStaysInsideField() {
        Battle w = world();
        w.input(0, Action.MOVE_DOWN.bit() | Action.MOVE_LEFT.bit());
        for (int i = 0; i < 120; i++) {
            w.tick(TICK_MS);
        }
        Game.PlayerView p = w.snapshot(0).player(0);
        assertEquals(Game.BODY_HALF_W, p.x(), 0.01);
        assertEquals(Game.FIELD_HEIGHT - Game.BODY_HALF_H, p.y(), 0.01);
    }

    @Test
    void playerCannotCrossTheMiddleLine() {
        Battle w = world();
        w.input(0, Action.MOVE_UP.bit());
        w.input(1, Action.MOVE_UP.bit());
        run(w, 3000);
        Game.Snapshot s = w.snapshot(0);
        assertEquals(Game.FIELD_HEIGHT / 2.0 + Game.BODY_HALF_H, s.player(0).y(), 0.01, "아래 플레이어는 가운데 선에서 멈춘다");
        assertEquals(Game.FIELD_HEIGHT / 2.0 - Game.BODY_HALF_H, s.player(1).y(), 0.01, "위 플레이어도");
    }

    @Test
    void basicAttackFiresAutomaticallyWithoutInput() {
        Battle w = world();
        List<Net.Event> events = w.tick(TICK_MS);
        long basics = events.stream()
                .filter(e -> e.type() == EventType.ABILITY_USED && e.abilityId().equals("ryuheon_basic")).count();
        assertEquals(2, basics, "두 플레이어 모두 자동 발사");
        // 쿨타임 동안은 다시 나가지 않는다
        assertTrue(w.tick(TICK_MS).isEmpty());
    }

    @Test
    void skillFiresOnlyWhenKeyPressedAndRespectsCooldown() {
        Battle w = world();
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
        Battle w = world();
        w.tick(TICK_MS);
        w.input(0, Action.SKILL_2.bit());
        w.input(0, 0);
        assertTrue(w.tick(TICK_MS).stream().anyMatch(e -> e.abilityId().equals("lance")));
    }

    @Test
    void projectilesHitAndFightEndsWithWinner() {
        Battle w = world();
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
        Battle w = world();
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

    // ===== 노바 =====

    @Test
    void novaAimIsFixedWhereTargetWasAndCanBeDodged() {
        Battle w = new Battle(data, nova, plain);
        w.tick(TICK_MS);
        List<Game.EffectView> aims = effects(w, EffectKind.NOVA_AIM);
        assertEquals(1, aims.size(), "조준선은 상대 위치에 생긴다");
        assertEquals(Game.FIELD_WIDTH / 2.0, aims.get(0).x(), 0.01);
        assertEquals(Game.SPAWN_MARGIN, aims.get(0).y(), 0.01);
        w.input(1, Action.MOVE_LEFT.bit()); // 비켜선다
        run(w, data.skill("nova_basic").param("aimDelayMs"));
        assertTrue(w.snapshot(0).player(1).x() != aims.get(0).x(), "상대는 움직였다");
        assertEquals(data.character("ryuheon").maxHp(), w.snapshot(0).player(1).hp(), "고정된 조준선이라 피했다");
        assertEquals(1, effects(w, EffectKind.NOVA_BLAST).size(), "격발은 조준선 자리에서");
    }

    @Test
    void novaAimHitsStandingTargetAfterDelay() {
        Battle w = new Battle(data, nova, plain);
        boolean hit = false;
        for (int i = 0; i < 60 && !hit; i++) {
            w.tick(TICK_MS);
            hit = w.lastHits().stream().anyMatch(h -> h.skillId().equals("nova_basic"));
        }
        assertTrue(hit);
    }

    @Test
    void novaUltimateEmpowersMoveSpeed() {
        Battle w = ultReady(new Battle(data, nova, plain));
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, 0);
        assertTrue(w.snapshot(0).player(0).empowered());
        run(w, Game.ULT_FREEZE_MS); // 궁극기 정지가 끝난 뒤부터 움직인다
        double y0 = w.snapshot(0).player(0).y();
        w.input(0, Action.MOVE_UP.bit());
        run(w, 100);
        double expected = data.character("nova").moveSpeed() * (1 + data.skill("nova_ult").param("moveSpeedPercent") / 100)
                * Game.MOVE_SPEED_SCALE * 0.1;
        assertEquals(y0 - expected, w.snapshot(0).player(0).y(), 1.0);
        // 상대가 쓰러지면 경기가 끝나 시간이 멈추므로, 조준 대기(aimDelayMs)마다 상대를 좌우 끝으로 옮겨 다 빗나가게 한다.
        int dodgeTicks = (int) Math.round(data.skill("nova_basic").param("aimDelayMs") / TICK_MS);
        int ticks = (int) Math.round(data.skill("nova_ult").param("durationMs") / TICK_MS);
        for (int i = 0; i < ticks; i++) {
            if (i % dodgeTicks == 0) {
                GameCharacter target = w.character(1);
                target.teleportForTest(i / dodgeTicks % 2 == 0 ? 30 : Game.FIELD_WIDTH - 30, target.y());
            }
            w.tick(TICK_MS);
        }
        assertFalse(w.finished(), "상대는 살아 있다");
        assertFalse(w.snapshot(0).player(0).empowered(), "시간이 지나면 강화가 끝난다");
    }

    // ===== 류헌 =====

    @Test
    void ryuheonHiddenIsNotSentToOpponentAndNovaAimsAtRandomSpot() {
        Battle w = ultReady(new Battle(data, nova, ryuheon));
        w.input(1, Action.ULTIMATE.bit());
        w.tick(TICK_MS); // 노바는 첫 틱에 이미 조준(류헌이 숨기 전)
        w.input(1, 0);
        assertNull(w.snapshot(1, 0).player(1), "노바 화면에는 류헌 위치가 오지 않는다");
        assertTrue(w.snapshot(1, 1).player(1).hidden(), "류헌 본인 화면에는 온다");
        run(w, Game.ULT_FREEZE_MS); // 정지 동안은 숨은 시간도 줄지 않는다
        assertNull(w.snapshot(1, 0).player(1));
        boolean novaFired = false;
        boolean ryuheonThrew = false;
        double hideMs = data.skill("ryuheon_ult").param("durationMs");
        for (int i = 0; i < Math.round(hideMs / TICK_MS) - 2; i++) {
            for (Net.Event e : w.tick(TICK_MS)) {
                novaFired |= e.abilityId().equals("nova_basic") && e.type() == EventType.ABILITY_USED;
                ryuheonThrew |= e.abilityId().equals("ryuheon_basic") && e.type() == EventType.ABILITY_USED;
            }
        }
        assertTrue(novaFired, "숨은 상대에게도 쏜다(상대 진영 안 무작위 위치)");
        assertFalse(ryuheonThrew, "숨은 동안 류헌 기본 공격도 멈춘다");
        for (Game.EffectView a : effects(w, EffectKind.NOVA_AIM)) {
            assertTrue(a.y() <= Game.FIELD_HEIGHT / 2.0, "조준선은 상대 진영 안");
        }
        run(w, 100);
        assertNotNull(w.snapshot(1, 0).player(1), "숨음이 끝나면 다시 보낸다");
    }

    @Test
    void ryuheonUltimateStrikesNineCellCentersOfEnemyHalf() {
        Battle w = ultReady(new Battle(data, ryuheon, plain));
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, 0);
        boolean ultHit = false;
        double total = Game.ULT_FREEZE_MS + data.skill("ryuheon_ult").param("durationMs");
        for (int i = 0; i < Math.round(total / TICK_MS) + 2; i++) {
            w.tick(TICK_MS);
            ultHit |= w.lastHits().stream().anyMatch(h -> h.skillId().equals("ryuheon_ult"));
        }
        List<Game.EffectView> strikes = effects(w, EffectKind.RYUHEON_STRIKE);
        assertEquals(9, strikes.size());
        double cellH = Game.FIELD_HEIGHT / 2.0 / 3;
        for (Game.EffectView s : strikes) {
            assertTrue(s.y() < Game.FIELD_HEIGHT / 2.0, "상대(위쪽) 진영에만");
            double col = s.x() / (Game.FIELD_WIDTH / 3.0) - 0.5;
            double row = s.y() / cellH - 0.5;
            assertEquals(Math.round(col), col, 1e-4, "칸 중심 x");
            assertEquals(Math.round(row), row, 1e-4, "칸 중심 y");
        }
        assertTrue(ultHit, "가운데 위 칸 중심 근처에 서 있던 상대가 맞는다");
    }

    @Test
    void ryuheonDaggersFanOutStickToWallsThenReturnAlongLine() {
        Battle w = new Battle(data, ryuheon, plain);
        GameData.Skill s = data.skill("ryuheon_basic");
        // 왼쪽(내 화면 기준) 비도가 지나가는 자리에 상대를 세운다: 던지는 손에서 정면 기준 -spread/2 방향으로 dist 만큼
        double a = -Math.toRadians(s.spreadDegrees()) / 2;
        GameCharacter me = w.character(0);
        double hx = me.x() + s.param("muzzleX");
        double hy = me.y() - Game.BODY_HALF_H;
        double dist = 280;
        w.character(1).teleportForTest(hx + Math.sin(a) * dist, hy - Math.cos(a) * dist);
        int flyHits = 0;
        int returnHits = 0;
        java.util.Set<String> stuckAt = new java.util.HashSet<>();
        double until = s.param("castMs") + s.cooldownMs() + 400; // 첫 비도: 던짐 프레임 → 날아감 → 박힘 → 피격선 → 회수
        for (int i = 0; i < Math.round(until / TICK_MS); i++) {
            w.tick(TICK_MS);
            for (Battle.Hit h : w.lastHits()) {
                if (h.skillId().equals("ryuheon_basic") && h.attacker() == 0) { // 상대도 류헌이라 내 비도만 센다
                    // 날아갈 때·돌아올 때 피해가 같을 수 있으므로 벽에 박히기 전/후로 나눈다
                    if (stuckAt.isEmpty()) {
                        flyHits++;
                    } else {
                        returnHits++;
                    }
                }
            }
            for (Game.EffectView e : effects(w, EffectKind.RYUHEON_STUCK)) {
                if (e.ownerSlot() == 0) {
                    boolean onWall = Math.abs(e.x()) < 1e-3 || Math.abs(e.x() - Game.FIELD_WIDTH) < 1e-3
                            || Math.abs(e.y()) < 1e-3;
                    assertTrue(onWall, "벽에 박힌다: " + e.x() + ", " + e.y());
                    stuckAt.add(Math.round(e.x()) + "," + Math.round(e.y()));
                }
            }
        }
        assertEquals(s.count(), stuckAt.size(), "비도마다 따로 벽에 박힌다");
        assertTrue(stuckAt.stream().anyMatch(p -> p.startsWith("0,")), "왼쪽 비도는 왼쪽 벽에");
        assertTrue(stuckAt.stream().anyMatch(p -> p.startsWith(Game.FIELD_WIDTH + ",")), "오른쪽 비도는 오른쪽 벽에");
        assertEquals(1, flyHits, "지나가는 비도 하나만 날아가며 맞힌다");
        assertEquals(1, returnHits, "피격선 위에 서 있으면 회수할 때 맞는다");
    }

    // ===== 페르세포네 =====

    private final Loadout persephone = new Loadout("persephone", CARDS);

    @Test
    void persephoneBeamHitRootsTargetImmediately() {
        Battle w = new Battle(data, persephone, plain);
        GameData.Skill s = data.skill("persephone_basic");
        w.tick(TICK_MS);
        assertTrue(effects(w, EffectKind.PERSEPHONE_BEAM).isEmpty(), "빔은 발사 프레임(castMs)에 나간다");
        boolean beamHit = false;
        for (int i = 0; i < Math.round(s.param("castMs") / TICK_MS) + 1 && !beamHit; i++) {
            w.tick(TICK_MS);
            beamHit = w.lastHits().stream().anyMatch(h -> h.skillId().equals(s.id()) && h.damage() == s.damage());
        }
        assertTrue(beamHit, "정면에 서 있는 상대가 빔에 맞는다");
        List<Game.EffectView> beam = effects(w, EffectKind.PERSEPHONE_BEAM);
        assertEquals(1, beam.size());
        assertEquals(beam.get(0).x(), beam.get(0).x2(), 1e-4, "곧게(손끝 줄)");
        assertEquals(1, effects(w, EffectKind.PERSEPHONE_BURST).size(), "맞은 즉시 꽃 이펙트");
        assertEquals(1, effects(w, EffectKind.PERSEPHONE_ROOT).size(), "맞은 즉시 속박");
        double x0 = w.snapshot(0).player(1).x();
        w.input(1, Action.MOVE_LEFT.bit());
        run(w, s.param("rootMs") - 100);
        assertEquals(x0, w.snapshot(0).player(1).x(), 0.001, "속박 중에는 움직이지 못한다");
        run(w, 200);
        assertTrue(w.snapshot(0).player(1).x() != x0, "속박이 풀리면 움직인다");
    }

    @Test
    void persephoneUltimateSlashesThroughTargetThenFinalSlash() {
        Battle w = ultReady(new Battle(data, persephone, plain, new java.util.Random(1)));
        GameData.Skill u = data.skill("persephone_ult");
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, Action.MOVE_LEFT.bit()); // 왕좌에 앉아 있어 움직이지 않는다
        run(w, Game.ULT_FREEZE_MS);
        assertTrue(effects(w, EffectKind.PERSEPHONE_SLASH_WARN).isEmpty(), "컷신(정지) 동안에는 참격이 없다");
        run(w, u.param("firstSlashDelayMs") - 50);
        assertTrue(effects(w, EffectKind.PERSEPHONE_SLASH_WARN).isEmpty(), "컷신이 끝나고 잠시 뒤에 시작");
        double px = w.snapshot(0).player(0).x();
        int slashHits = 0;
        int finalHits = 0;
        java.util.Set<Float> warnLines = new java.util.HashSet<>();
        boolean slowed = false;
        double finalAt = Persephone.finalAt(u);
        for (int i = 0; i < Math.round((finalAt + 50) / TICK_MS) + 2; i++) {
            w.tick(TICK_MS);
            for (Game.EffectView e : effects(w, EffectKind.PERSEPHONE_SLASH_WARN)) {
                warnLines.add(e.y());
                assertTrue(e.x() == 0 && e.x2() == Game.FIELD_WIDTH, "좌우 벽을 잇는다");
                assertTrue(e.y() <= Game.FIELD_HEIGHT / 2.0 && e.y2() <= Game.FIELD_HEIGHT / 2.0, "상대 진영 안에만");
                assertTrue(Math.abs(e.y2() - e.y()) > 1, "대각선");
            }
            for (Battle.Hit h : w.lastHits()) {
                if (h.skillId().equals("persephone_ult")) {
                    if (h.damage() == (int) u.param("slashDamage")) {
                        slashHits++;
                        slowed = true;
                    } else if (h.damage() == u.damage()) {
                        finalHits++;
                    }
                }
            }
            if (!effects(w, EffectKind.PERSEPHONE_NIGHT).isEmpty()) {
                assertEquals(px, w.snapshot(0).player(0).x(), 0.001, "왕좌에 앉은 동안은 움직이지 않는다");
            }
        }
        assertEquals((int) u.param("slashCount"), slashHits, "가만히 선 상대는 참격마다 맞는다");
        assertTrue(slowed);
        assertEquals(1, finalHits, "마지막 큰 참격");
        assertTrue(effects(w, EffectKind.PERSEPHONE_NIGHT).isEmpty(), "끝나면 밤이 걷힌다");
        assertEquals((int) u.param("slashCount"), warnLines.size(), "참격마다 예고선");
    }

    @Test
    void persephoneSlowOnlyFromUltimateSlashes() {
        Battle w = ultReady(new Battle(data, persephone, plain, new java.util.Random(2)));
        GameData.Skill u = data.skill("persephone_ult");
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, 0);
        // 첫 참격이 벤 뒤, 시작할 때 맞은 기본 공격 속박(rootMs)이 풀린 시점
        run(w, Game.ULT_FREEZE_MS + u.param("firstSlashDelayMs") + u.param("slashWarnMs") + 400);
        assertTrue(effects(w, EffectKind.PERSEPHONE_ROOT).isEmpty());
        double x0 = w.snapshot(0).player(1).x();
        w.input(1, Action.MOVE_LEFT.bit());
        run(w, 100);
        double moved = Math.abs(w.snapshot(0).player(1).x() - x0);
        double normal = data.character("ryuheon").moveSpeed() * Game.MOVE_SPEED_SCALE * 0.1;
        assertEquals(normal * (1 - u.param("slowPercent") / 100), moved, 1.5, "참격에 맞으면 둔화");
    }

    @Test
    void persephoneSlashesHiddenTargetAtRandomPlaceAndNoLeak() {
        Battle w = ultReady(new Battle(data, persephone, ryuheon, new java.util.Random(3)));
        w.input(1, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(1, 0);
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, 0);
        run(w, Game.ULT_FREEZE_MS + data.skill("persephone_ult").param("firstSlashDelayMs") + 50);
        assertNull(w.snapshot(1, 0).player(1), "류헌은 숨어 있다");
        List<Game.EffectView> warns = w.snapshot(1, 0).effects().stream()
                .filter(e -> e.kind() == EffectKind.PERSEPHONE_SLASH_WARN).toList();
        assertEquals(1, warns.size(), "숨어도 참격은 무작위 위치로 나간다");
        assertTrue(warns.get(0).y() <= Game.FIELD_HEIGHT / 2.0 && warns.get(0).y2() <= Game.FIELD_HEIGHT / 2.0);
    }

    // ===== 오스카 크루시아 =====

    private final Loadout oscar = new Loadout("oscar_crucia", CARDS);
    private final Loadout nazar = new Loadout("nazar", CARDS);

    private static long hitCount(Battle w, String skillId) {
        return w.lastHits().stream().filter(h -> h.skillId().equals(skillId)).count();
    }

    // 기술이 나가는 틱까지 진행한다.
    private static void runUntilUsed(Battle w, String skillId) {
        for (int i = 0; i < 600; i++) {
            if (w.tick(TICK_MS).stream().anyMatch(e -> e.type() == EventType.ABILITY_USED
                    && e.abilityId().equals(skillId))) {
                return;
            }
        }
        throw new AssertionError(skillId + " 가 나가지 않았다");
    }

    // 기술이 맞는 틱까지 진행한다.
    private static void runUntilHit(Battle w, String skillId) {
        for (int i = 0; i < 600; i++) {
            w.tick(TICK_MS);
            if (hitCount(w, skillId) > 0) {
                return;
            }
        }
        throw new AssertionError(skillId + " 가 맞지 않았다");
    }

    @Test
    void oscarLaserGoesToWallThenRefractsBothWaysAt45Degrees() {
        GameData.Skill s = data.skill("oscar_crucia_basic");
        Battle w = new Battle(data, oscar, plain);
        double bx = Game.FIELD_WIDTH / 2.0 + s.param("muzzleX"); // 슬롯 0: 내 화면 = 월드
        w.character(1).teleportForTest(bx, Game.SPAWN_MARGIN); // 지팡이 줄 정면
        w.tick(TICK_MS);
        assertTrue(effects(w, EffectKind.OSCAR_LASER).isEmpty(), "공격 동작 시작: 발사 프레임 전에는 아직 안 나간다");
        run(w, s.param("castMs"));
        assertEquals(1, hitCount(w, "oscar_crucia_basic"), "발사 프레임에 지팡이 줄 정면의 상대가 첫 줄기에 맞는다");
        List<Game.EffectView> beams = effects(w, EffectKind.OSCAR_LASER);
        assertEquals(3, beams.size(), "첫 줄기 + 굴절 두 줄기");
        assertEquals(bx, beams.get(0).x(), 0.01, "지팡이 줄(muzzleX)에서 나간다");
        assertEquals(bx, beams.get(0).x2(), 0.01);
        assertEquals(0, beams.get(0).y2(), 0.01, "상대 진영 벽까지");
        for (Game.EffectView b : beams.subList(1, 3)) {
            assertEquals(0, b.y(), 0.01, "벽에 닿은 자리에서 굴절");
            assertEquals(Math.abs(b.x2() - b.x()), Math.abs(b.y2() - b.y()), 0.01, "45도");
            assertTrue(b.x2() == 0 || b.x2() == Game.FIELD_WIDTH, "옆벽까지");
        }
    }

    @Test
    void laserSegmentHitboxIsCutAtBothEnds() {
        GameCharacter target = new Battle(data, oscar, plain).character(1);
        double width = data.skill("oscar_crucia_basic").param("beamWidth");
        target.teleportForTest(200, 68); // 굴절 줄기 (132, 0) → (264, 132) 위
        assertTrue(Hitbox.segment(132, 0, 264, 132, width, target));
        assertFalse(Hitbox.segment(132, 552, 132, 0, width, target), "첫 줄기(x = 132)에서는 비켜선 자리");
        target.teleportForTest(160, 120);
        assertFalse(Hitbox.segment(132, 0, 264, 132, width, target), "줄기에서 떨어진 자리");
        target.teleportForTest(40, 230);
        assertFalse(Hitbox.segment(132, 0, 0, 132, width, target), "선을 늘린 자리여도 선분 끝을 넘으면 안 맞는다");
    }

    @Test
    void oscarUltimateFieldTicksAndSlowsWhileLaserStaysTheSame() {
        GameData.Skill ult = data.skill("oscar_crucia_ult");
        Battle w = ultReady(new Battle(data, oscar, plain));
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, 0);
        run(w, Game.ULT_FREEZE_MS);
        assertEquals(1, effects(w, EffectKind.OSCAR_FIELD).size(), "상대 진영에 역장");
        runUntilUsed(w, "oscar_crucia_basic");
        run(w, data.skill("oscar_crucia_basic").param("castMs"));
        assertEquals(3, effects(w, EffectKind.OSCAR_LASER).stream().filter(e -> e.progress() < 0.1).count(),
                "궁극기 중에도 굴절은 1회(1 + 2 줄기)");
        // 둔화: 역장 안에서 0.1초 이동 거리
        double x0 = w.snapshot(0).player(1).x();
        w.input(1, Action.MOVE_LEFT.bit());
        run(w, 100);
        w.input(1, 0);
        double moved = Math.abs(w.snapshot(0).player(1).x() - x0);
        double normal = data.character("ryuheon").moveSpeed() * Game.MOVE_SPEED_SCALE * 0.1;
        assertEquals(normal * (1 - ult.param("slowPercent") / 100), moved, 1.0);
        // 지속 피해
        int ticks = 0;
        for (int i = 0; i < Math.round(ult.param("tickMs") * 2 / TICK_MS) + 1; i++) {
            w.tick(TICK_MS);
            ticks += (int) w.lastHits().stream().filter(h -> h.skillId().equals(ult.id())
                    && h.damage() == (int) ult.param("tickDamage")).count();
        }
        assertTrue(ticks >= 2, "tickMs 마다 지속 피해");
        run(w, ult.param("durationMs"));
        assertTrue(effects(w, EffectKind.OSCAR_FIELD).isEmpty(), "시간이 지나면 역장이 사라진다");
    }

    // ===== 나자르 =====

    @Test
    void nazarTentacleHitsFixedSpotFromWallAndMakesTargetVulnerable() {
        GameData.Skill s = data.skill("nazar_basic");
        Battle w = new Battle(data, nazar, plain);
        w.tick(TICK_MS);
        assertTrue(effects(w, EffectKind.NAZAR_TENTACLE_WARN).isEmpty(), "시전 프레임 전에는 예고가 없다");
        run(w, s.param("castMs"));
        List<Game.EffectView> warn = effects(w, EffectKind.NAZAR_TENTACLE_WARN);
        assertEquals(1, warn.size());
        assertEquals(0, warn.get(0).y(), 0.01, "상대 진영 벽에서");
        assertEquals(Game.SPAWN_MARGIN, warn.get(0).y2(), 0.01, "상대 위치까지");
        int hp = w.character(1).hp();
        runUntilHit(w, s.id());
        assertEquals(hp - s.damage(), w.character(1).hp());
        assertEquals(1, effects(w, EffectKind.NAZAR_MARK).size(), "받는 피해 증가 표시");
        hp = w.character(1).hp();
        runUntilHit(w, s.id());
        int boosted = (int) Math.round(s.damage() * (1 + s.param("vulnerablePercent") / 100));
        assertEquals(hp - boosted, w.character(1).hp(), "중첩 없이 한 번만 증가");
    }

    @Test
    void nazarTentacleCanBeDodged() {
        Battle w = new Battle(data, nazar, plain);
        w.tick(TICK_MS);
        run(w, data.skill("nazar_basic").param("castMs")); // 시전 프레임에 위치 고정
        w.input(1, Action.MOVE_LEFT.bit());
        run(w, data.skill("nazar_basic").param("delayMs") + 50);
        assertEquals(1, effects(w, EffectKind.NAZAR_TENTACLE).size(), "촉수는 나갔다");
        assertEquals(data.character("ryuheon").maxHp(), w.character(1).hp(), "고정한 자리라 비켜서면 피한다");
    }

    @Test
    void nazarLinkReducesIgnoresSmallDamageAndReflectsOriginal() {
        GameData.Skill ult = data.skill("nazar_ult");
        Battle w = ultReady(new Battle(data, nazar, plain));
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, 0);
        run(w, Game.ULT_FREEZE_MS);
        GameCharacter n = w.character(0);
        GameCharacter o = w.character(1);
        assertEquals(1, effects(w, EffectKind.NAZAR_LINK).size(), "실 표시");
        int nHp = n.hp();
        int oHp = o.hp();
        w.damage(o, n, "test", 10, 0, 0);
        assertEquals(nHp - (int) Math.round(10 * (1 - ult.param("reductionPercent") / 100)), n.hp(), "경감");
        assertEquals(oHp - (int) Math.round(10 * ult.param("reflectPercent") / 100), o.hp(), "줄이기 전 피해 기준 반사");
        nHp = n.hp();
        oHp = o.hp();
        w.damage(o, n, "test", 4, 0, 0); // 4 → 2 (ignoreBelow 이하) → 무시
        assertEquals(nHp, n.hp(), "작은 피해는 무시");
        assertEquals(oHp - (int) Math.round(4 * ult.param("reflectPercent") / 100), o.hp(), "무시돼도 반사는 그대로");
        run(w, ult.param("durationMs") + 100);
        assertTrue(effects(w, EffectKind.NAZAR_LINK).isEmpty(), "시간이 지나면 실이 끊긴다");
        nHp = n.hp();
        w.damage(o, n, "test", 10, 0, 0);
        assertEquals(nHp - 10, n.hp());
    }

    // ===== 피해 계산 순서 / 페르세포네 보호막 =====

    @Test
    void vulnerabilityAppliesFirstAndShieldAbsorbsBeforeHp() {
        Battle w = ultReady(new Battle(data, persephone, plain));
        GameCharacter p = w.character(0);
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, 0);
        int shield = (int) data.skill("persephone_ult").param("shield");
        assertEquals(shield, w.snapshot(0).player(0).shield(), "궁극기를 쓰면 보호막");
        int hp = p.hp();
        p.apply(StatusEffect.VULNERABLE, 10000, 0.5);
        w.damage(w.character(1), p, "test", 10, 0, 0); // 10 → 15, 보호막이 먼저
        assertEquals(hp, p.hp());
        assertEquals(shield - 15, p.shield());
        w.damage(w.character(1), p, "test", 100, 0, 0); // 150: 남은 보호막만큼 막고 나머지는 체력
        assertEquals(0, p.shield());
        assertEquals(Math.max(0, hp - (150 - (shield - 15))), p.hp());
    }

    @Test
    void persephoneShieldVanishesWhenUltimateEnds() {
        GameData.Skill ult = data.skill("persephone_ult");
        Battle w = ultReady(new Battle(data, persephone, plain));
        w.input(0, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(0, 0);
        assertTrue(w.snapshot(0).player(0).shield() > 0);
        run(w, Game.ULT_FREEZE_MS + ult.param("firstSlashDelayMs") + Persephone.finalAt(ult) + 100);
        assertEquals(0, w.snapshot(0).player(0).shield(), "궁극기가 끝나면 남은 보호막도 사라진다");
    }

    // ===== 궁극기 정지 =====

    @Test
    void ultimateStartsOnCooldownOfAtLeastFiveSeconds() {
        Battle w = world();
        int start = (int) Math.max(GameCharacter.MIN_ULTIMATE_START_COOLDOWN_MS,
                data.skill("ryuheon_ult").param("startCooldownMs"));
        assertTrue(start >= 5000);
        Game.PlayerView p = w.snapshot(0).player(0);
        int ult = p.cooldownLeftMs().size() - 1; // 궁극기 칸은 마지막
        assertEquals(start, p.cooldownLeftMs().get(ult), "시작부터 쿨타임");
        assertEquals(start, p.cooldownTotalMs().get(ult), "HUD 전체 길이도 시작 쿨타임");
        w.input(0, Action.ULTIMATE.bit());
        run(w, start - 100);
        assertTrue(w.snapshot(0).cutins().isEmpty(), "시작 쿨타임 동안은 궁극기를 못 쓴다");
        run(w, 200);
        assertEquals(1, w.snapshot(0).cutins().size(), "쿨타임이 끝나면 쓸 수 있다");
        Game.PlayerView after = w.snapshot(0).player(0);
        assertEquals(data.skill("ryuheon_ult").cooldownMs(), after.cooldownTotalMs().get(ult),
                "쓴 뒤로는 원래 쿨타임");
    }

    @Test
    void ultimateFreezesWorldAndOpponentUltimateRefillsFreeze() {
        Battle w = ultReady(world());
        w.tick(TICK_MS);
        Game.Snapshot before = w.snapshot(1);
        w.input(0, Action.ULTIMATE.bit() | Action.MOVE_LEFT.bit());
        w.tick(TICK_MS);
        w.input(0, Action.MOVE_LEFT.bit());
        Game.Snapshot frozen = w.snapshot(2);
        assertEquals(Game.ULT_FREEZE_MS, frozen.freezeLeftMs(), 1);
        assertEquals(1, frozen.cutins().size());
        assertEquals(0, frozen.cutins().get(0).slot());
        run(w, 1000);
        Game.Snapshot mid = w.snapshot(3);
        assertEquals(frozen.player(0).x(), mid.player(0).x(), 0.001, "멈춘 동안은 움직이지 않는다");
        assertEquals(frozen.timeLeftMs(), mid.timeLeftMs(), "남은 경기 시간도 멈춘다");
        assertEquals(frozen.player(0).cooldownLeftMs(), mid.player(0).cooldownLeftMs(), "쿨타임도 멈춘다");
        // 멈춘 동안 상대도 궁극기를 쓸 수 있고, 정지 시간을 다시 채운다.
        w.input(1, Action.ULTIMATE.bit());
        w.tick(TICK_MS);
        w.input(1, 0);
        Game.Snapshot both = w.snapshot(4);
        assertEquals(Game.ULT_FREEZE_MS, both.freezeLeftMs(), 1);
        assertEquals(List.of(0, 1), both.cutins().stream().map(Game.CutinView::slot).toList());
        run(w, Game.ULT_FREEZE_MS + 50);
        Game.Snapshot after = w.snapshot(5);
        assertEquals(0, after.freezeLeftMs());
        assertTrue(after.cutins().isEmpty());
        assertTrue(after.player(0).x() < mid.player(0).x(), "정지가 끝나면 다시 움직인다");
        assertTrue(before.timeLeftMs() > after.timeLeftMs());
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
