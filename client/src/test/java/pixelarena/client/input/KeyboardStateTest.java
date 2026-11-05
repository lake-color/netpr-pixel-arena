package pixelarena.client.input;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Canvas;
import java.awt.event.KeyEvent;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pixelarena.shared.model.InputAction;

class KeyboardStateTest {
    private final Canvas source = new Canvas();

    private KeyEvent event(int id, int keyCode, int location) {
        return new KeyEvent(source, id, 0L, 0, keyCode, KeyEvent.CHAR_UNDEFINED, location);
    }

    private void press(KeyboardState k, int code, int location) {
        k.dispatchKeyEvent(event(KeyEvent.KEY_PRESSED, code, location));
    }

    private void release(KeyboardState k, int code, int location) {
        k.dispatchKeyEvent(event(KeyEvent.KEY_RELEASED, code, location));
    }

    @Test
    void twoPlayersCanHoldKeysSimultaneously() {
        KeyboardState k = new KeyboardState();
        Map<InputAction, KeyBinding> p1 = KeyMappings.defaults(InputProfile.LOCAL_P1);
        Map<InputAction, KeyBinding> p2 = KeyMappings.defaults(InputProfile.LOCAL_P2);

        press(k, KeyEvent.VK_W, KeyEvent.KEY_LOCATION_STANDARD);
        press(k, KeyEvent.VK_D, KeyEvent.KEY_LOCATION_STANDARD);
        press(k, KeyEvent.VK_J, KeyEvent.KEY_LOCATION_STANDARD);
        press(k, KeyEvent.VK_LEFT, KeyEvent.KEY_LOCATION_STANDARD);
        press(k, KeyEvent.VK_ENTER, KeyEvent.KEY_LOCATION_NUMPAD);

        assertEquals(InputAction.MOVE_UP.bit() | InputAction.MOVE_RIGHT.bit() | InputAction.SKILL_1.bit(), k.mask(p1));
        assertEquals(InputAction.MOVE_LEFT.bit() | InputAction.SKILL_3.bit(), k.mask(p2));
    }

    @Test
    void mainEnterDoesNotTriggerNumpadEnterBinding() {
        KeyboardState k = new KeyboardState();
        press(k, KeyEvent.VK_ENTER, KeyEvent.KEY_LOCATION_STANDARD);
        assertEquals(0, k.mask(KeyMappings.defaults(InputProfile.LOCAL_P2)));
    }

    @Test
    void numLockOffNumpadZeroStillTriggersSkill1() {
        KeyboardState k = new KeyboardState();
        press(k, KeyEvent.VK_INSERT, KeyEvent.KEY_LOCATION_NUMPAD);
        assertEquals(InputAction.SKILL_1.bit(), k.mask(KeyMappings.defaults(InputProfile.LOCAL_P2)));
    }

    @Test
    void quickTapIsVisibleForOnePoll() {
        KeyboardState k = new KeyboardState();
        Map<InputAction, KeyBinding> p1 = KeyMappings.defaults(InputProfile.LOCAL_P1);
        press(k, KeyEvent.VK_K, KeyEvent.KEY_LOCATION_STANDARD);
        release(k, KeyEvent.VK_K, KeyEvent.KEY_LOCATION_STANDARD);
        assertEquals(InputAction.SKILL_2.bit(), k.mask(p1));
        k.endPoll();
        assertEquals(0, k.mask(p1));
    }
}
