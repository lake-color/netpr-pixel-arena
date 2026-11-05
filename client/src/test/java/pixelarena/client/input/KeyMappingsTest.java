package pixelarena.client.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.KeyEvent;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pixelarena.shared.model.InputAction;

class KeyMappingsTest {

    @Test
    void localDefaultsMatchSpecTable() {
        Map<InputAction, KeyBinding> p1 = KeyMappings.defaults(InputProfile.LOCAL_P1);
        assertEquals(KeyBinding.standard(KeyEvent.VK_W), p1.get(InputAction.MOVE_UP));
        assertEquals(KeyBinding.standard(KeyEvent.VK_A), p1.get(InputAction.MOVE_LEFT));
        assertEquals(KeyBinding.standard(KeyEvent.VK_S), p1.get(InputAction.MOVE_DOWN));
        assertEquals(KeyBinding.standard(KeyEvent.VK_D), p1.get(InputAction.MOVE_RIGHT));
        assertEquals(KeyBinding.standard(KeyEvent.VK_J), p1.get(InputAction.SKILL_1));
        assertEquals(KeyBinding.standard(KeyEvent.VK_K), p1.get(InputAction.SKILL_2));
        assertEquals(KeyBinding.standard(KeyEvent.VK_L), p1.get(InputAction.SKILL_3));
        assertEquals(KeyBinding.standard(KeyEvent.VK_H), p1.get(InputAction.ULTIMATE));

        Map<InputAction, KeyBinding> p2 = KeyMappings.defaults(InputProfile.LOCAL_P2);
        assertEquals(KeyBinding.standard(KeyEvent.VK_UP), p2.get(InputAction.MOVE_UP));
        assertEquals(KeyBinding.standard(KeyEvent.VK_LEFT), p2.get(InputAction.MOVE_LEFT));
        assertEquals(KeyBinding.standard(KeyEvent.VK_DOWN), p2.get(InputAction.MOVE_DOWN));
        assertEquals(KeyBinding.standard(KeyEvent.VK_RIGHT), p2.get(InputAction.MOVE_RIGHT));
        assertEquals(KeyBinding.numpad(KeyEvent.VK_NUMPAD0), p2.get(InputAction.SKILL_1));
        assertEquals(KeyBinding.numpad(KeyEvent.VK_DECIMAL), p2.get(InputAction.SKILL_2));
        assertEquals(KeyBinding.numpad(KeyEvent.VK_ENTER), p2.get(InputAction.SKILL_3));
        assertEquals(KeyBinding.numpad(KeyEvent.VK_NUMPAD1), p2.get(InputAction.ULTIMATE));
    }

    @Test
    void multiDefaultsAreWasdJklH() {
        assertEquals(KeyMappings.defaults(InputProfile.LOCAL_P1), KeyMappings.defaults(InputProfile.MULTI));
    }

    @Test
    void basicAttackHasNoDefaultKey() {
        for (InputProfile p : InputProfile.values()) {
            assertFalse(KeyMappings.defaults(p).containsKey(InputAction.BASIC_ATTACK));
        }
    }

    @Test
    void defaultsHaveNoConflicts() {
        assertTrue(new KeyMappings().conflicts().isEmpty());
    }

    @Test
    void detectsConflictWithinProfile() {
        KeyMappings m = new KeyMappings();
        m.set(InputProfile.MULTI, InputAction.SKILL_1, KeyBinding.standard(KeyEvent.VK_K));
        assertEquals(2, m.conflicts(InputProfile.MULTI).size());
        assertTrue(m.conflicts(InputProfile.LOCAL_P1).isEmpty());
    }

    @Test
    void detectsConflictBetweenLocalPlayers() {
        KeyMappings m = new KeyMappings();
        m.set(InputProfile.LOCAL_P2, InputAction.ULTIMATE, KeyBinding.standard(KeyEvent.VK_H));
        assertFalse(m.conflicts(InputProfile.LOCAL_P1).isEmpty());
        assertFalse(m.conflicts(InputProfile.LOCAL_P2).isEmpty());
        assertTrue(m.conflicts(InputProfile.MULTI).isEmpty(), "멀티는 다른 PC이므로 로컬과 비교하지 않음");
    }

    @Test
    void numpadEnterAndMainEnterDoNotConflict() {
        KeyMappings m = new KeyMappings();
        m.set(InputProfile.LOCAL_P1, InputAction.BASIC_ATTACK, KeyBinding.standard(KeyEvent.VK_ENTER));
        assertTrue(m.conflicts().isEmpty());
    }

    @Test
    void resetRestoresDefaults() {
        KeyMappings m = new KeyMappings();
        m.set(InputProfile.LOCAL_P1, InputAction.SKILL_1, KeyBinding.standard(KeyEvent.VK_Q));
        m.unbind(InputProfile.LOCAL_P1, InputAction.MOVE_UP);
        m.reset(InputProfile.LOCAL_P1);
        assertEquals(KeyMappings.defaults(InputProfile.LOCAL_P1), m.view(InputProfile.LOCAL_P1));
    }
}
