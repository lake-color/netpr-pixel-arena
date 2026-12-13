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

// 전투 핵심 규칙 확인(네트워크 없이 Battle 을 직접 돌림, 1틱 = 1/60초)
// - 이동 · 공격 · 승패 · 궁극기 정지 · 피해 순서
// - 숨은 상대 정보가 새지 않는다
class BattleTest {
    static final double TICK_MS = 1000.0 / Game.TICK_RATE;
    private static final List<String> CARDS = List.of("fireball", "lance", "spark");
    private final GameData data = GameData.load();
    // 공통 규칙용 상대: 류헌 기본 공격(비도)은 정면 직선이라 옆으로 비켜서면 맞지 않는다.
    private final Loadout plain = new Loadout("ryuheon", CARDS);
    private final Loadout nova = new Loadout("nova", CARDS);
    private final Loadout ryuheon = new Loadout("ryuheon", CARDS);
    private final Loadout persephone = new Loadout("persephone", CARDS);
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

    static List<Game.EffectView> effects(Battle w, EffectKind kind) {
        return w.snapshot(0).effects().stream().filter(e -> e.kind() == kind).toList();
    }

    // 궁극기만 볼 때: 대전 시작 쿨타임(최소 5초)을 건너뛰고 slot 이 궁극기를 쓴다.
    private static Battle useUltimate(Battle w, int slot) {
        w.character(slot).skipUltimateStartCooldown();
        press(w, slot, Action.ULTIMATE.bit());
        return w;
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

    // ===== 노바: 상대 자리에 조준선 → 잠시 뒤 그 자리 폭발 =====

    // ===== 류헌: 비도(벽에 박힘 → 피격선 → 회수), 궁극기 = 숨었다가 9칸 일격 =====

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

    // ===== 페르세포네: 장미 빔(속박), 궁극기 = 왕좌 + 대각선 참격 + 마지막 큰 참격 =====

    // ===== 오스카: 레이저가 벽에서 45도로 두 갈래 굴절, 궁극기 = 상대 진영 역장 =====

    // ===== 나자르: 고정한 자리에 촉수(받는 피해 증가), 궁극기 = 실(피해 감소·반사) =====

    // 숨은 동안 쓴 블링크·회복의 자리는 상대 화면에 보내지 않는다(숨은 위치가 새지 않게).
    @Test
    void 숨은_동안_쓴_블링크와_회복은_상대_화면에_안_보인다() {
        Battle w = new Battle(data, new Loadout("ryuheon", List.of("blink", "heal", "spark")), nazar);
        w.character(0).apply(StatusEffect.HIDDEN, 5000, 0);
        w.character(0).takeDamage(20);
        press(w, 0, Action.SKILL_1.bit());
        press(w, 0, Action.SKILL_2.bit());
        for (EffectKind kind : List.of(EffectKind.CARD_BLINK, EffectKind.CARD_HEAL)) {
            assertTrue(w.snapshot(0, 0).effects().stream().anyMatch(e -> e.kind() == kind), kind + ": 본인은 보인다");
            assertTrue(w.snapshot(0, 1).effects().stream().noneMatch(e -> e.kind() == kind),
                    kind + ": 숨은 위치가 새지 않는다");
        }
    }
}
