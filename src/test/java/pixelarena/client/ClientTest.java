package pixelarena.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Canvas;
import java.awt.event.KeyEvent;
import java.util.Set;
import org.junit.jupiter.api.Test;
import pixelarena.client.battle.BattleScreen;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;

// 클라이언트 핵심 확인
// - 키 입력: 동시 입력·짧은 탭, 키 설정 저장·충돌
// - 시점: 1P든 2P든 내 캐릭터는 아래
class ClientTest {
    private static final Canvas SOURCE = new Canvas();

    private static KeyEvent key(int id, int code, int location) {
        return new KeyEvent(SOURCE, id, 0, 0, code, KeyEvent.CHAR_UNDEFINED, location);
    }

    // 넘버패드 Enter 구분, 동시 입력·짧은 탭 전달
    @Test
    void 키_입력() {
        Keys.Key main = Keys.Key.from(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ENTER, KeyEvent.KEY_LOCATION_STANDARD));
        Keys.Key pad = Keys.Key.from(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ENTER, KeyEvent.KEY_LOCATION_NUMPAD));
        assertNotEquals(main, pad);
        assertEquals("넘버패드 Enter", pad.label());
        assertEquals(Keys.Key.numpad(KeyEvent.VK_NUMPAD0),
                Keys.Key.from(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_INSERT, KeyEvent.KEY_LOCATION_NUMPAD)));

        Keys keys = new Keys();
        keys.dispatchKeyEvent(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_W, KeyEvent.KEY_LOCATION_STANDARD));
        keys.dispatchKeyEvent(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_D, KeyEvent.KEY_LOCATION_STANDARD));
        keys.dispatchKeyEvent(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_J, KeyEvent.KEY_LOCATION_STANDARD));
        keys.dispatchKeyEvent(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_J, KeyEvent.KEY_LOCATION_STANDARD)); // 짧은 탭
        assertEquals(Action.MOVE_UP.bit() | Action.MOVE_RIGHT.bit() | Action.SKILL_1.bit(), keys.poll());
        assertEquals(Action.MOVE_UP.bit() | Action.MOVE_RIGHT.bit(), keys.poll(), "탭은 한 번만");
        keys.clearHeld();
        assertEquals(0, keys.poll());
    }

    // 저장 문자열로 되돌아오고, 같은 키를 두 행동에 쓰면 충돌
    @Test
    void 키_설정_저장과_충돌() {
        Keys keys = new Keys();
        keys.set(Action.SKILL_1, Keys.Key.numpad(KeyEvent.VK_NUMPAD5));
        Keys loaded = new Keys();
        loaded.decode(keys.encode() + ",잘못된항목,ULTIMATE=x:1");
        assertEquals(keys.encode(), loaded.encode(), "잘못된 항목은 건너뛰고 나머지는 그대로");
        assertTrue(loaded.conflicts().isEmpty());
        loaded.set(Action.SKILL_2, Keys.Key.numpad(KeyEvent.VK_NUMPAD5));
        assertEquals(Set.of(Action.SKILL_1, Action.SKILL_2), loaded.conflicts());
    }

    @Test
    void 내_캐릭터는_항상_아래에_보인다() {
        double mid = Game.FIELD_HEIGHT / 2.0;
        double[] spawnY = {Game.FIELD_HEIGHT - Game.SPAWN_MARGIN, Game.SPAWN_MARGIN}; // 슬롯 0 = 아래, 1 = 위
        for (int me = 0; me < 2; me++) {
            assertTrue(BattleScreen.viewY(me, spawnY[me]) > mid, "슬롯 " + me + ": 내 캐릭터는 아래쪽");
            assertTrue(BattleScreen.viewY(me, spawnY[1 - me]) < mid, "슬롯 " + me + ": 상대는 위쪽");
        }
        assertEquals(100, BattleScreen.viewX(0, 100), 0.001);
        assertEquals(Game.FIELD_WIDTH - 100, BattleScreen.viewX(1, 100), 0.001); // 180도 돌려 봄
    }
}
