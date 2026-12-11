package pixelarena.server.battle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.EventType;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;
import pixelarena.server.battle.character.Persephone;

// 전투 규칙 확인: 네트워크 없이 Battle 을 직접 돌린다(1틱 = 1/60초).
// 위쪽은 모든 캐릭터 공통 규칙, 아래쪽은 캐릭터 5명의 기술. 카드는 CardSkillTest.
class BattleTest {
    static final double TICK_MS = 1000.0 / Game.TICK_RATE;
    private static final List<String> CARDS = List.of("fireball", "lance", "spark");
    private final GameData data = GameData.load();
    // 공통 규칙용 상대: 류헌 기본 공격(비도)은 정면 직선이라 옆으로 비켜서면 맞지 않는다.
    private final Loadout plain = new Loadout("ryuheon", CARDS);
    private final Loadout nova = new Loadout("nova", CARDS);
    private final Loadout ryuheon = new Loadout("ryuheon", CARDS);
    private final Loadout persephone = new Loadout("persephone", CARDS);
    private final Loadout oscar = new Loadout("oscar_crucia", CARDS);
    private final Loadout nazar = new Loadout("nazar", CARDS);

    // ===== 테스트 도구 =====

    static void run(Battle w, double ms) {
        for (int i = 0; i < Math.round(ms / TICK_MS); i++) {
            w.tick(TICK_MS);
        }
    }

    // 키를 한 틱만 누른다.
    static void press(Battle w, int slot, int mask) {
        w.input(slot, mask);
        w.tick(TICK_MS);
        w.input(slot, 0);
    }

    // ms 동안 skillId 로 맞은 횟수.
    static int hitsDuring(Battle w, String skillId, double ms) {
        int n = 0;
        for (int i = 0; i < Math.round(ms / TICK_MS); i++) {
            w.tick(TICK_MS);
            n += (int) w.lastHits().stream().filter(h -> h.skillId().equals(skillId)).count();
        }
        return n;
    }

    static List<Game.EffectView> effects(Battle w, EffectKind kind) {
        return w.snapshot(0).effects().stream().filter(e -> e.kind() == kind).toList();
    }

    // 궁극기만 볼 때: 대전 시작 쿨타임(최소 5초)을 건너뛰고 slot 이 궁극기를 쓴다.
    private static Battle useUltimate(Battle w, int slot) {
        w.character(slot).skipUltimateStartCooldown();
        press(w, slot, Action.ULTIMATE.bit());
        return w;
    }

    // 0.1초 동안 왼쪽으로 걸은 거리.
    private static double walk100ms(Battle w, int slot) {
        double x0 = w.character(slot).x();
        w.input(slot, Action.MOVE_LEFT.bit());
        run(w, 100);
        w.input(slot, 0);
        return Math.abs(w.character(slot).x() - x0);
    }

    private double normalWalk100ms(String characterId) {
        return data.character(characterId).moveSpeed() * Game.MOVE_SPEED_SCALE * 0.1;
    }

    // ===== 공통 규칙 =====

    @Test
    void 이동은_내_화면_기준이고_자기_진영_밖으로_못_나간다() {
        Battle w = new Battle(data, plain, plain);
        assertEquals(Game.FIELD_HEIGHT - Game.SPAWN_MARGIN, w.character(0).y(), 0.01, "1P는 아래에서 시작");
        assertEquals(Game.SPAWN_MARGIN, w.character(1).y(), 0.01, "2P는 위에서 시작");

        w.input(0, Action.MOVE_UP.bit() | Action.MOVE_RIGHT.bit());
        w.input(1, Action.MOVE_UP.bit() | Action.MOVE_RIGHT.bit());
        w.tick(TICK_MS);
        assertTrue(w.character(0).y() < Game.FIELD_HEIGHT - Game.SPAWN_MARGIN, "위 = 상대 쪽");
        assertTrue(w.character(1).y() > Game.SPAWN_MARGIN, "2P도 위 = 상대 쪽(화면이 180도 돌아가 있다)");
        assertTrue(w.character(0).x() > Game.FIELD_WIDTH / 2.0);
        assertTrue(w.character(1).x() < Game.FIELD_WIDTH / 2.0, "2P의 오른쪽은 월드의 왼쪽");

        run(w, 3000);
        assertEquals(Game.FIELD_HEIGHT / 2.0 + Game.BODY_HALF_H, w.character(0).y(), 0.01, "가운데 선에서 멈춘다");
        assertEquals(Game.FIELD_WIDTH - Game.BODY_HALF_W, w.character(0).x(), 0.01, "옆 벽에서 멈춘다");
    }

    @Test
    void 기본_공격은_자동으로_카드는_키를_누를_때만_나간다() {
        Battle w = new Battle(data, plain, plain);
        long basics = w.tick(TICK_MS).stream()
                .filter(e -> e.type() == EventType.ABILITY_USED && e.abilityId().equals("ryuheon_basic")).count();
        assertEquals(2, basics, "두 사람 모두 기본 공격이 자동으로 나간다");
        assertTrue(w.tick(TICK_MS).isEmpty(), "쿨타임 동안은 다시 안 나간다");

        w.input(0, Action.SKILL_1.bit());
        List<Net.Event> used = w.tick(TICK_MS);
        assertEquals(List.of("fireball"), used.stream().map(Net.Event::abilityId).toList(), "스킬 1 = 파이어볼");
        assertTrue(w.tick(TICK_MS).isEmpty(), "누르고 있어도 쿨타임 중에는 안 나간다");

        w.input(0, Action.SKILL_2.bit()); // 틱 사이에 눌렀다 뗀 짧은 입력도 놓치지 않는다
        w.input(0, 0);
        assertTrue(w.tick(TICK_MS).stream().anyMatch(e -> e.abilityId().equals("lance")));
    }

    @Test
    void 경기는_한쪽이_쓰러지거나_3분이_지나면_끝난다() {
        Battle ko = new Battle(data, plain, plain);
        ko.input(0, Action.SKILL_1.bit() | Action.SKILL_2.bit() | Action.SKILL_3.bit() | Action.ULTIMATE.bit());
        for (int i = 0; i < 60 * 120 && !ko.finished(); i++) {
            ko.tick(TICK_MS);
        }
        assertEquals(0, ko.winner(), "기술을 쓴 1P가 이긴다");
        assertEquals(0, ko.character(1).hp());

        Battle time = new Battle(data, plain, plain);
        time.input(0, Action.MOVE_LEFT.bit()); // 둘 다 비켜서서 아무도 안 맞는다
        time.input(1, Action.MOVE_LEFT.bit());
        run(time, Game.MATCH_TIME_MS - 100);
        assertFalse(time.finished(), "3분 전에는 끝나지 않는다");
        run(time, 200);
        assertTrue(time.finished());
        assertEquals(-1, time.winner(), "체력이 같으면 무승부");
        assertTrue(time.finishReason().startsWith("시간 종료"));
    }

    @Test
    void 궁극기는_시작_쿨타임이_지나야_쓸_수_있다() {
        Battle w = new Battle(data, plain, plain);
        int start = (int) Math.max(GameCharacter.MIN_ULTIMATE_START_COOLDOWN_MS,
                data.skill("ryuheon_ult").param("startCooldownMs"));
        int ult = Game.Ability.ULTIMATE.ordinal();
        assertEquals(start, w.snapshot(0).player(0).cooldownLeftMs().get(ult), "시작부터 쿨타임(최소 5초)");
        w.input(0, Action.ULTIMATE.bit());
        run(w, start - 100);
        assertTrue(w.snapshot(0).cutins().isEmpty(), "쿨타임 동안은 못 쓴다");
        run(w, 200);
        assertEquals(1, w.snapshot(0).cutins().size(), "쿨타임이 끝나면 쓴다");
        assertEquals(data.skill("ryuheon_ult").cooldownMs(), w.snapshot(0).player(0).cooldownTotalMs().get(ult),
                "쓴 뒤로는 원래 쿨타임");
    }

    @Test
    void 궁극기를_쓰면_컷인_동안_모두_멈추고_상대도_궁극기로_끼어들_수_있다() {
        Battle w = new Battle(data, plain, plain);
        w.character(0).skipUltimateStartCooldown();
        w.character(1).skipUltimateStartCooldown();
        w.input(0, Action.ULTIMATE.bit() | Action.MOVE_LEFT.bit());
        w.tick(TICK_MS);
        w.input(0, Action.MOVE_LEFT.bit());
        Game.Snapshot frozen = w.snapshot(0);
        assertEquals(Game.ULT_FREEZE_MS, frozen.freezeLeftMs(), 1);
        run(w, 1000);
        Game.Snapshot mid = w.snapshot(0);
        assertEquals(frozen.player(0).x(), mid.player(0).x(), 0.001, "멈춘 동안은 못 움직인다");
        assertEquals(frozen.timeLeftMs(), mid.timeLeftMs(), "경기 시간도 멈춘다");

        press(w, 1, Action.ULTIMATE.bit());
        Game.Snapshot both = w.snapshot(0);
        assertEquals(Game.ULT_FREEZE_MS, both.freezeLeftMs(), 1, "상대 궁극기가 정지 시간을 다시 채운다");
        assertEquals(List.of(0, 1), both.cutins().stream().map(Game.CutinView::slot).toList());
        run(w, Game.ULT_FREEZE_MS + 50);
        assertEquals(0, w.snapshot(0).freezeLeftMs());
        assertTrue(w.character(0).x() < mid.player(0).x(), "정지가 끝나면 다시 움직인다");
    }

    @Test
    void 피해는_받는_피해_증가_다음_보호막_다음_체력_순서() {
        Battle w = useUltimate(new Battle(data, persephone, plain), 0); // 페르세포네 궁극기 = 보호막
        GameCharacter p = w.character(0);
        int shield = (int) data.skill("persephone_ult").param("shield");
        assertEquals(shield, p.shield());
        int hp = p.hp();
        p.apply(StatusEffect.VULNERABLE, 10000, 0.5);
        w.damage(w.character(1), p, "test", 10, 0, 0); // 10 → 15, 보호막이 먼저 막는다
        assertEquals(hp, p.hp());
        assertEquals(shield - 15, p.shield());
        w.damage(w.character(1), p, "test", 100, 0, 0); // 150: 남은 보호막만큼 막고 나머지는 체력
        assertEquals(0, p.shield());
        assertEquals(Math.max(0, hp - (150 - (shield - 15))), p.hp());
    }

    @Test
    void 잘못된_캐릭터_카드_조합은_거절한다() {
        assertEquals(12, data.cards().size(), "카드는 12장");
        assertNull(data.validate(nova));
        assertNotNull(data.validate(null));
        assertNotNull(data.validate(new Loadout("nobody", CARDS)), "없는 캐릭터");
        assertNotNull(data.validate(new Loadout("nova", List.of("fireball", "lance"))), "카드 2장");
        assertNotNull(data.validate(new Loadout("nova", List.of("fireball", "lance", "nothing"))), "없는 카드");
        assertNotNull(data.validate(new Loadout("nova", List.of("fireball", "fireball", "lance"))), "같은 카드 두 장");
    }

    // ===== 노바: 상대 자리에 조준선 → 잠시 뒤 그 자리 폭발 =====

    @Test
    void 노바_조준선은_생긴_자리에_고정돼_비켜서면_피한다() {
        Battle stand = new Battle(data, nova, plain);
        assertTrue(hitsDuring(stand, "nova_basic", 1000) > 0, "가만히 있으면 맞는다");

        Battle dodge = new Battle(data, nova, plain);
        dodge.tick(TICK_MS);
        Game.EffectView aim = effects(dodge, EffectKind.NOVA_AIM).get(0);
        assertEquals(Game.FIELD_WIDTH / 2.0, aim.x(), 0.01, "조준선은 상대가 서 있던 자리");
        dodge.input(1, Action.MOVE_LEFT.bit());
        run(dodge, data.skill("nova_basic").param("aimDelayMs"));
        assertEquals(data.character("ryuheon").maxHp(), dodge.character(1).hp(), "비켜서면 안 맞는다");
    }

    @Test
    void 노바_궁극기는_이동_속도를_올리고_시간이_지나면_끝난다() {
        Battle w = useUltimate(new Battle(data, nova, plain), 0);
        assertTrue(w.snapshot(0).player(0).empowered(), "강화 오라");
        run(w, Game.ULT_FREEZE_MS);
        double fast = normalWalk100ms("nova") * (1 + data.skill("nova_ult").param("moveSpeedPercent") / 100);
        assertEquals(fast, walk100ms(w, 0), 1.0);
        // 상대가 쓰러지면 경기가 끝나 시간이 멈추므로, 조준선이 생길 때마다 상대를 좌우 끝으로 옮겨 피하게 한다.
        int dodgeTicks = (int) Math.round(data.skill("nova_basic").param("aimDelayMs") / TICK_MS);
        for (int i = 0; i < Math.round(data.skill("nova_ult").param("durationMs") / TICK_MS); i++) {
            if (i % dodgeTicks == 0) {
                w.character(1).teleportForTest(i / dodgeTicks % 2 == 0 ? 30 : Game.FIELD_WIDTH - 30, w.character(1).y());
            }
            w.tick(TICK_MS);
        }
        assertFalse(w.finished());
        assertFalse(w.snapshot(0).player(0).empowered(), "시간이 지나면 끝");
    }

    // ===== 류헌: 비도(벽에 박힘 → 피격선 → 회수), 궁극기 = 숨었다가 9칸 일격 =====

    @Test
    void 류헌_비도는_부채꼴로_벽에_박혔다가_돌아오며_다시_벤다() {
        Battle w = new Battle(data, ryuheon, plain);
        GameData.Skill s = data.skill("ryuheon_basic");
        // 왼쪽 비도가 지나가는 자리에 상대를 세운다
        double a = -Math.toRadians(s.spreadDegrees()) / 2;
        GameCharacter me = w.character(0);
        double hx = me.x() + s.param("muzzleX");
        double hy = me.y() - Game.BODY_HALF_H;
        w.character(1).teleportForTest(hx + Math.sin(a) * 280, hy - Math.cos(a) * 280);
        int flyHits = 0;
        int returnHits = 0;
        Set<String> stuckAt = new HashSet<>();
        for (int i = 0; i < Math.round((s.param("castMs") + s.cooldownMs() + 400) / TICK_MS); i++) {
            w.tick(TICK_MS);
            for (Battle.Hit h : w.lastHits()) {
                if (h.skillId().equals(s.id()) && h.attacker() == 0) {
                    if (stuckAt.isEmpty()) {
                        flyHits++;
                    } else {
                        returnHits++;
                    }
                }
            }
            for (Game.EffectView e : effects(w, EffectKind.RYUHEON_STUCK)) {
                if (e.ownerSlot() == 0) {
                    stuckAt.add(Math.round(e.x()) + "," + Math.round(e.y()));
                }
            }
        }
        assertEquals(s.count(), stuckAt.size(), "비도마다 따로 벽에 박힌다");
        assertTrue(stuckAt.stream().anyMatch(p -> p.startsWith("0,")), "왼쪽 비도는 왼쪽 벽에");
        assertEquals(1, flyHits, "날아가며 한 번");
        assertEquals(1, returnHits, "돌아오며 한 번 더");
    }

    @Test
    void 류헌이_숨으면_상대_화면에_안_보이고_노바는_아무_데나_쏜다() {
        Battle w = new Battle(data, nova, ryuheon);
        w.tick(TICK_MS); // 노바는 첫 틱에 이미 조준(류헌이 숨기 전)
        useUltimate(w, 1);
        assertNull(w.snapshot(1, 0).player(1), "노바 화면에는 류헌 위치가 오지 않는다");
        assertTrue(w.snapshot(1, 1).player(1).hidden(), "류헌 본인 화면에는 온다");
        run(w, Game.ULT_FREEZE_MS);
        boolean novaFired = false;
        boolean ryuheonThrew = false;
        for (int i = 0; i < Math.round(data.skill("ryuheon_ult").param("durationMs") / TICK_MS) - 3; i++) {
            for (Net.Event e : w.tick(TICK_MS)) {
                boolean used = e.type() == EventType.ABILITY_USED;
                novaFired |= used && e.abilityId().equals("nova_basic");
                ryuheonThrew |= used && e.abilityId().equals("ryuheon_basic");
            }
        }
        assertTrue(novaFired, "숨은 상대에게도 쏜다(상대 진영 아무 데나)");
        assertFalse(ryuheonThrew, "숨은 동안 류헌 기본 공격은 멈춘다");
        effects(w, EffectKind.NOVA_AIM).forEach(e -> assertTrue(e.y() <= Game.FIELD_HEIGHT / 2.0, "조준선은 상대 진영 안"));
        run(w, 100);
        assertNotNull(w.snapshot(1, 0).player(1), "숨음이 끝나면 다시 보인다");
    }

    @Test
    void 류헌_궁극기는_숨음이_끝날_때_상대_진영_9칸을_벤다() {
        Battle w = useUltimate(new Battle(data, ryuheon, plain), 0);
        int ultHits = hitsDuring(w, "ryuheon_ult", Game.ULT_FREEZE_MS + data.skill("ryuheon_ult").param("durationMs") + 50);
        List<Game.EffectView> strikes = effects(w, EffectKind.RYUHEON_STRIKE);
        assertEquals(9, strikes.size());
        double cellW = Game.FIELD_WIDTH / 3.0;
        double cellH = Game.FIELD_HEIGHT / 6.0;
        for (Game.EffectView s : strikes) {
            assertTrue(s.y() < Game.FIELD_HEIGHT / 2.0, "상대(위쪽) 진영에만");
            assertEquals(0.5, s.x() / cellW % 1, 1e-4, "칸 가운데");
            assertEquals(0.5, s.y() / cellH % 1, 1e-4, "칸 가운데");
        }
        assertEquals(1, ultHits, "여러 칸에 걸쳐도 한 번만 맞는다");
    }

    // ===== 페르세포네: 장미 빔(속박), 궁극기 = 왕좌 + 대각선 참격 + 마지막 큰 참격 =====

    @Test
    void 페르세포네_빔에_맞으면_바로_속박된다() {
        Battle w = new Battle(data, persephone, plain);
        GameData.Skill s = data.skill("persephone_basic");
        assertTrue(hitsDuring(w, s.id(), s.param("castMs") + 50) > 0, "정면의 상대가 맞는다");
        assertEquals(1, effects(w, EffectKind.PERSEPHONE_ROOT).size(), "맞은 즉시 속박");
        assertEquals(0, walk100ms(w, 1), 0.001, "속박 중에는 못 움직인다");
        run(w, s.param("rootMs"));
        assertTrue(walk100ms(w, 1) > 0, "풀리면 움직인다");
    }

    @Test
    void 페르세포네_궁극기는_참격마다_둔화시키고_큰_참격_뒤_보호막과_함께_끝난다() {
        Battle w = useUltimate(new Battle(data, persephone, plain, new Random(1)), 0);
        GameData.Skill u = data.skill("persephone_ult");
        assertTrue(w.character(0).shield() > 0, "궁극기 동안 보호막");
        w.input(0, Action.MOVE_LEFT.bit()); // 왕좌에 앉아 있어 움직이지 않는다
        double px = w.character(0).x();
        run(w, Game.ULT_FREEZE_MS + u.param("firstSlashDelayMs") - 50);
        assertTrue(effects(w, EffectKind.PERSEPHONE_SLASH_WARN).isEmpty(), "컷인이 끝나고 잠시 뒤에 시작");
        int slashHits = 0;
        int finalHits = 0;
        boolean slowed = false;
        for (int i = 0; i < Math.round((Persephone.finalAt(u) + 50) / TICK_MS) + 2; i++) {
            w.tick(TICK_MS);
            if (!effects(w, EffectKind.PERSEPHONE_NIGHT).isEmpty()) {
                assertEquals(px, w.character(0).x(), 0.001, "왕좌에 앉은 동안은 못 움직인다");
            }
            for (Game.EffectView e : effects(w, EffectKind.PERSEPHONE_SLASH_WARN)) {
                assertTrue(e.x() == 0 && e.x2() == Game.FIELD_WIDTH, "참격 예고선은 좌우 벽을 잇는다");
                assertTrue(e.y() <= Game.FIELD_HEIGHT / 2.0 && e.y2() <= Game.FIELD_HEIGHT / 2.0, "상대 진영 안");
                assertNotEquals(e.y(), e.y2(), 1, "대각선");
            }
            for (Battle.Hit h : w.lastHits()) {
                if (h.skillId().equals(u.id()) && h.damage() == (int) u.param("slashDamage")) {
                    slashHits++;
                    slowed |= w.character(1).has(StatusEffect.SLOW);
                } else if (h.skillId().equals(u.id()) && h.damage() == u.damage()) {
                    finalHits++;
                }
            }
        }
        assertEquals((int) u.param("slashCount"), slashHits, "가만히 선 상대는 참격마다 맞는다");
        assertTrue(slowed, "참격에 맞으면 둔화");
        assertEquals(1, finalHits, "마지막 큰 참격");
        assertEquals(0, w.character(0).shield(), "끝나면 남은 보호막도 사라진다");
    }

    @Test
    void 페르세포네_참격은_숨은_상대에게도_아무_데나_나간다() {
        Battle w = new Battle(data, persephone, ryuheon, new Random(3));
        useUltimate(w, 1);
        useUltimate(w, 0);
        run(w, Game.ULT_FREEZE_MS + data.skill("persephone_ult").param("firstSlashDelayMs") + 50);
        assertNull(w.snapshot(1, 0).player(1), "류헌은 숨어 있다");
        assertEquals(1, w.snapshot(1, 0).effects().stream()
                .filter(e -> e.kind() == EffectKind.PERSEPHONE_SLASH_WARN).count(), "참격 예고는 나간다");
    }

    // ===== 오스카: 레이저가 벽에서 45도로 두 갈래 굴절, 궁극기 = 상대 진영 역장 =====

    @Test
    void 오스카_레이저는_벽에서_양쪽으로_45도_굴절한다() {
        GameData.Skill s = data.skill("oscar_crucia_basic");
        Battle w = new Battle(data, oscar, plain);
        double bx = Game.FIELD_WIDTH / 2.0 + s.param("muzzleX");
        w.character(1).teleportForTest(bx, Game.SPAWN_MARGIN); // 지팡이 줄 정면
        assertEquals(1, hitsDuring(w, s.id(), s.param("castMs") + TICK_MS), "발사 프레임에 정면의 상대가 맞는다");
        List<Game.EffectView> beams = effects(w, EffectKind.OSCAR_LASER);
        assertEquals(3, beams.size(), "첫 줄기 + 굴절 두 줄기");
        assertEquals(0, beams.get(0).y2(), 0.01, "상대 진영 벽까지");
        for (Game.EffectView b : beams.subList(1, 3)) {
            assertEquals(Math.abs(b.x2() - b.x()), Math.abs(b.y2() - b.y()), 0.01, "45도");
            assertTrue(b.x2() == 0 || b.x2() == Game.FIELD_WIDTH, "옆벽까지");
        }
        // 판정은 선분 끝에서 잘린다: 선을 늘린 자리여도 끝을 넘으면 안 맞는다
        GameCharacter t = w.character(1);
        t.teleportForTest(40, 230);
        assertFalse(Hitbox.segment(132, 0, 0, 132, s.param("beamWidth"), t));
    }

    @Test
    void 오스카_궁극기_역장은_지속_피해와_둔화를_준다() {
        GameData.Skill ult = data.skill("oscar_crucia_ult");
        Battle w = useUltimate(new Battle(data, oscar, plain), 0);
        run(w, Game.ULT_FREEZE_MS);
        assertEquals(1, effects(w, EffectKind.OSCAR_FIELD).size(), "상대 진영에 역장");
        assertEquals(normalWalk100ms("ryuheon") * (1 - ult.param("slowPercent") / 100), walk100ms(w, 1), 1.0, "둔화");
        assertTrue(hitsDuring(w, ult.id(), ult.param("tickMs") * 2 + TICK_MS) >= 2, "tickMs 마다 피해");
        run(w, ult.param("durationMs"));
        assertTrue(effects(w, EffectKind.OSCAR_FIELD).isEmpty(), "시간이 지나면 사라진다");
    }

    // ===== 나자르: 고정한 자리에 촉수(받는 피해 증가), 궁극기 = 실(피해 감소·반사) =====

    @Test
    void 나자르_촉수는_고정한_자리를_때리고_받는_피해를_늘린다() {
        GameData.Skill s = data.skill("nazar_basic");
        Battle dodge = new Battle(data, nazar, plain);
        run(dodge, s.param("castMs") + TICK_MS); // 시전 프레임에 위치가 고정된다
        dodge.input(1, Action.MOVE_LEFT.bit());
        assertEquals(0, hitsDuring(dodge, s.id(), s.param("delayMs") + 50), "비켜서면 피한다");

        Battle w = new Battle(data, nazar, plain);
        int hp = w.character(1).hp();
        assertEquals(1, hitsDuring(w, s.id(), s.param("castMs") + s.param("delayMs") + 50));
        assertEquals(hp - s.damage(), w.character(1).hp());
        assertTrue(w.character(1).has(StatusEffect.VULNERABLE), "받는 피해 증가");
        hp = w.character(1).hp();
        assertEquals(1, hitsDuring(w, s.id(), s.cooldownMs()), "다음 촉수");
        int boosted = (int) Math.round(s.damage() * (1 + s.param("vulnerablePercent") / 100));
        assertEquals(hp - boosted, w.character(1).hp(), "다음 촉수는 더 아프다(중첩 없음)");
    }

    @Test
    void 나자르_실은_피해를_줄이고_작은_피해는_무시하고_반사한다() {
        GameData.Skill ult = data.skill("nazar_ult");
        Battle w = useUltimate(new Battle(data, nazar, plain), 0);
        run(w, Game.ULT_FREEZE_MS);
        GameCharacter n = w.character(0);
        GameCharacter o = w.character(1);
        int nHp = n.hp();
        int oHp = o.hp();
        w.damage(o, n, "test", 10, 0, 0);
        assertEquals(nHp - (int) Math.round(10 * (1 - ult.param("reductionPercent") / 100)), n.hp(), "줄어든다");
        assertEquals(oHp - (int) Math.round(10 * ult.param("reflectPercent") / 100), o.hp(), "줄이기 전 피해로 반사");
        nHp = n.hp();
        w.damage(o, n, "test", 4, 0, 0);
        assertEquals(nHp, n.hp(), "작은 피해는 무시");
        run(w, ult.param("durationMs") + 100);
        nHp = n.hp();
        w.damage(o, n, "test", 10, 0, 0);
        assertEquals(nHp - 10, n.hp(), "실이 끊기면 그대로 받는다");
    }
}
