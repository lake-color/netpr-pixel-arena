package pixelarena.client;

import java.awt.KeyEventDispatcher;
import java.awt.event.KeyEvent;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import pixelarena.common.Game.Action;

// 키 설정과 키보드 상태. 설정은 실행 중에만 유지한다(저장은 후속 기능).
final class Keys implements KeyEventDispatcher {

    // 물리 키 하나. 키 위치까지 저장해서 넘버패드 Enter와 일반 Enter를 구별한다.
    record Key(int code, int location) {
        static Key of(int code) {
            return new Key(code, KeyEvent.KEY_LOCATION_STANDARD);
        }

        static Key numpad(int code) {
            return new Key(code, KeyEvent.KEY_LOCATION_NUMPAD);
        }

        // Num Lock이 꺼진 넘버패드(0 → Insert, . → Delete 등)도 켜진 상태와 같은 키로 맞춘다.
        static Key from(KeyEvent e) {
            int code = e.getKeyCode();
            int loc = e.getKeyLocation();
            if (loc == KeyEvent.KEY_LOCATION_NUMPAD) {
                code = switch (code) {
                    case KeyEvent.VK_INSERT -> KeyEvent.VK_NUMPAD0;
                    case KeyEvent.VK_DELETE -> KeyEvent.VK_DECIMAL;
                    case KeyEvent.VK_END -> KeyEvent.VK_NUMPAD1;
                    case KeyEvent.VK_DOWN, KeyEvent.VK_KP_DOWN -> KeyEvent.VK_NUMPAD2;
                    case KeyEvent.VK_PAGE_DOWN -> KeyEvent.VK_NUMPAD3;
                    case KeyEvent.VK_LEFT, KeyEvent.VK_KP_LEFT -> KeyEvent.VK_NUMPAD4;
                    case KeyEvent.VK_CLEAR, KeyEvent.VK_BEGIN -> KeyEvent.VK_NUMPAD5;
                    case KeyEvent.VK_RIGHT, KeyEvent.VK_KP_RIGHT -> KeyEvent.VK_NUMPAD6;
                    case KeyEvent.VK_HOME -> KeyEvent.VK_NUMPAD7;
                    case KeyEvent.VK_UP, KeyEvent.VK_KP_UP -> KeyEvent.VK_NUMPAD8;
                    case KeyEvent.VK_PAGE_UP -> KeyEvent.VK_NUMPAD9;
                    default -> code;
                };
                return numpad(code);
            }
            if (loc == KeyEvent.KEY_LOCATION_LEFT || loc == KeyEvent.KEY_LOCATION_RIGHT) {
                return new Key(code, loc);
            }
            return of(code);
        }

        String label() {
            String base = switch (code) {
                case KeyEvent.VK_UP -> "↑";
                case KeyEvent.VK_DOWN -> "↓";
                case KeyEvent.VK_LEFT -> "←";
                case KeyEvent.VK_RIGHT -> "→";
                case KeyEvent.VK_DECIMAL -> ".";
                case KeyEvent.VK_ENTER -> "Enter";
                case KeyEvent.VK_SPACE -> "Space";
                default -> code >= KeyEvent.VK_NUMPAD0 && code <= KeyEvent.VK_NUMPAD9
                        ? String.valueOf(code - KeyEvent.VK_NUMPAD0) : KeyEvent.getKeyText(code);
            };
            return switch (location) {
                case KeyEvent.KEY_LOCATION_NUMPAD -> "넘버패드 " + base;
                case KeyEvent.KEY_LOCATION_LEFT -> "왼쪽 " + base;
                case KeyEvent.KEY_LOCATION_RIGHT -> "오른쪽 " + base;
                default -> base;
            };
        }
    }

    static Map<Action, Key> defaults() {
        Map<Action, Key> map = new EnumMap<>(Action.class);
        map.put(Action.MOVE_UP, Key.of(KeyEvent.VK_W));
        map.put(Action.MOVE_LEFT, Key.of(KeyEvent.VK_A));
        map.put(Action.MOVE_DOWN, Key.of(KeyEvent.VK_S));
        map.put(Action.MOVE_RIGHT, Key.of(KeyEvent.VK_D));
        map.put(Action.SKILL_1, Key.of(KeyEvent.VK_J));
        map.put(Action.SKILL_2, Key.of(KeyEvent.VK_K));
        map.put(Action.SKILL_3, Key.of(KeyEvent.VK_L));
        map.put(Action.ULTIMATE, Key.of(KeyEvent.VK_H));
        return map;
    }

    private final Map<Action, Key> bindings = new EnumMap<>(defaults());
    private final Set<Key> held = new HashSet<>();
    private final Set<Key> pressedSincePoll = new HashSet<>(); // 프레임 사이의 짧은 탭도 놓치지 않도록

    Key get(Action a) {
        return bindings.get(a);
    }

    String label(Action a) {
        Key k = bindings.get(a);
        return k == null ? "없음" : k.label();
    }

    void set(Action a, Key k) {
        bindings.put(a, k);
    }

    void reset() {
        bindings.clear();
        bindings.putAll(defaults());
    }

    // 다른 행동과 같은 키를 쓰는 행동들.
    Set<Action> conflicts() {
        Set<Action> out = new LinkedHashSet<>();
        for (Map.Entry<Action, Key> a : bindings.entrySet()) {
            for (Map.Entry<Action, Key> b : bindings.entrySet()) {
                if (a.getKey() != b.getKey() && a.getValue().equals(b.getValue())) {
                    out.add(a.getKey());
                }
            }
        }
        return out;
    }

    // ===== 키보드 상태: 전역 디스패처로 눌린 키를 집합으로 관리해 동시 입력을 모두 반영한다 =====

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getID() == KeyEvent.KEY_PRESSED) {
            Key k = Key.from(e);
            held.add(k);
            pressedSincePoll.add(k);
        } else if (e.getID() == KeyEvent.KEY_RELEASED) {
            held.remove(Key.from(e));
        }
        return false;
    }

    // 현재 입력 비트 마스크. 호출할 때마다 짧은 탭 기록을 비운다.
    int poll() {
        int mask = 0;
        for (Map.Entry<Action, Key> e : bindings.entrySet()) {
            if (held.contains(e.getValue()) || pressedSincePoll.contains(e.getValue())) {
                mask |= e.getKey().bit();
            }
        }
        pressedSincePoll.clear();
        return mask;
    }

    // 창이 포커스를 잃으면 KEY_RELEASED가 안 올 수 있으므로 모두 뗀 것으로 본다.
    void clearHeld() {
        held.clear();
        pressedSincePoll.clear();
    }
}
