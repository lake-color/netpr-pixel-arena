package pixelarena.client.input;

import static java.awt.event.KeyEvent.KEY_LOCATION_NUMPAD;
import static java.awt.event.KeyEvent.KEY_LOCATION_STANDARD;
import static java.awt.event.KeyEvent.KEY_LOCATION_UNKNOWN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.awt.event.KeyEvent;
import org.junit.jupiter.api.Test;

class KeyBindingTest {

    @Test
    void numpadEnterDiffersFromMainEnter() {
        KeyBinding numpadEnter = KeyBinding.normalize(KeyEvent.VK_ENTER, KEY_LOCATION_NUMPAD);
        KeyBinding mainEnter = KeyBinding.normalize(KeyEvent.VK_ENTER, KEY_LOCATION_STANDARD);
        assertNotEquals(numpadEnter, mainEnter);
        assertEquals("넘버패드 Enter", numpadEnter.displayName());
        assertEquals("Enter", mainEnter.displayName());
    }

    @Test
    void numpadKeysMatchRegardlessOfNumLock() {
        // Num Lock 켜짐 / 꺼짐 상태에서 같은 물리 키가 같은 바인딩이 되어야 한다.
        assertEquals(KeyBinding.normalize(KeyEvent.VK_NUMPAD0, KEY_LOCATION_NUMPAD),
                KeyBinding.normalize(KeyEvent.VK_INSERT, KEY_LOCATION_NUMPAD));
        assertEquals(KeyBinding.normalize(KeyEvent.VK_DECIMAL, KEY_LOCATION_NUMPAD),
                KeyBinding.normalize(KeyEvent.VK_DELETE, KEY_LOCATION_NUMPAD));
        assertEquals(KeyBinding.normalize(KeyEvent.VK_NUMPAD1, KEY_LOCATION_NUMPAD),
                KeyBinding.normalize(KeyEvent.VK_END, KEY_LOCATION_NUMPAD));
    }

    @Test
    void dedicatedArrowsAreNotNumpadArrows() {
        KeyBinding arrowUp = KeyBinding.normalize(KeyEvent.VK_UP, KEY_LOCATION_STANDARD);
        KeyBinding numpad8 = KeyBinding.normalize(KeyEvent.VK_UP, KEY_LOCATION_NUMPAD);
        assertNotEquals(arrowUp, numpad8);
        assertEquals(KeyBinding.numpad(KeyEvent.VK_NUMPAD8), numpad8);
    }

    @Test
    void mainInsertAndDeleteAreNotNumpadKeys() {
        assertNotEquals(KeyBinding.numpad(KeyEvent.VK_NUMPAD0), KeyBinding.normalize(KeyEvent.VK_INSERT, KEY_LOCATION_STANDARD));
        assertNotEquals(KeyBinding.numpad(KeyEvent.VK_DECIMAL), KeyBinding.normalize(KeyEvent.VK_DELETE, KEY_LOCATION_STANDARD));
    }

    @Test
    void unknownLocationIsTreatedAsStandard() {
        assertEquals(KeyBinding.standard(KeyEvent.VK_J), KeyBinding.normalize(KeyEvent.VK_J, KEY_LOCATION_UNKNOWN));
    }
}
