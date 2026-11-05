package pixelarena.client.input;

import java.awt.KeyEventDispatcher;
import java.awt.event.KeyEvent;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import pixelarena.shared.model.InputAction;

/**
 * 키보드 전체 상태 추적기.
 *
 * <p>컴포넌트 단위 KeyListener가 아니라 {@link java.awt.KeyboardFocusManager} 전역 디스패처로 등록해
 * 눌린 키를 <b>집합</b>으로 관리한다. 그래서 로컬 모드에서 두 사람이 동시에 여러 키를 눌러도 모두 반영된다.
 *
 * <p>모든 메서드는 EDT에서 호출된다(디스패처와 Swing Timer 모두 EDT).
 */
public final class KeyboardState implements KeyEventDispatcher {
    private final Set<KeyBinding> held = new HashSet<>();
    /** 마지막 poll 이후 눌렸던 키. 프레임 사이의 짧은 탭을 놓치지 않기 위함. */
    private final Set<KeyBinding> pressedSincePoll = new HashSet<>();

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        switch (e.getID()) {
            case KeyEvent.KEY_PRESSED -> {
                KeyBinding key = KeyBinding.from(e);
                held.add(key);
                pressedSincePoll.add(key);
            }
            case KeyEvent.KEY_RELEASED -> held.remove(KeyBinding.from(e));
            default -> {
                // KEY_TYPED 무시
            }
        }
        return false;
    }

    /** 매핑 기준으로 현재 입력 비트 마스크를 계산한다. 래치는 {@link #endPoll}에서 비운다. */
    public int mask(Map<InputAction, KeyBinding> mapping) {
        int mask = 0;
        for (Map.Entry<InputAction, KeyBinding> e : mapping.entrySet()) {
            if (held.contains(e.getValue()) || pressedSincePoll.contains(e.getValue())) {
                mask |= e.getKey().bit();
            }
        }
        return mask;
    }

    /** 이번 프레임의 모든 프로필 poll이 끝나면 호출한다. */
    public void endPoll() {
        pressedSincePoll.clear();
    }

    /** 창이 포커스를 잃으면 KEY_RELEASED가 오지 않을 수 있으므로 전부 뗀 것으로 처리한다. */
    public void clear() {
        held.clear();
        pressedSincePoll.clear();
    }
}
