package pixelarena.client.input;

import java.awt.event.KeyEvent;

/**
 * 물리 키 하나. 키 코드와 키 위치(일반/넘버패드)를 함께 저장해
 * 넘버패드 Enter와 일반 Enter처럼 같은 코드의 다른 키를 구별한다.
 */
public record KeyBinding(int keyCode, int location) {

    public static KeyBinding standard(int keyCode) {
        return new KeyBinding(keyCode, KeyEvent.KEY_LOCATION_STANDARD);
    }

    public static KeyBinding numpad(int keyCode) {
        return new KeyBinding(keyCode, KeyEvent.KEY_LOCATION_NUMPAD);
    }

    public static KeyBinding from(KeyEvent e) {
        return normalize(e.getKeyCode(), e.getKeyLocation());
    }

    /**
     * 키 이벤트 값을 정규화한다.
     *
     * <ul>
     *   <li>Num Lock이 꺼져 있으면 넘버패드 0은 Insert, '.'은 Delete, 1은 End 등으로 들어온다.
     *       넘버패드 위치에서 온 이런 코드를 Num Lock이 켜진 상태의 코드로 바꿔,
     *       Num Lock 상태와 관계없이 같은 바인딩으로 동작하게 한다.</li>
     *   <li>VK_KP_* (일부 플랫폼의 넘버패드 방향키)도 넘버패드 숫자로 바꾼다.</li>
     *   <li>Enter는 위치를 유지해 일반 Enter와 넘버패드 Enter를 구별한다.</li>
     * </ul>
     */
    public static KeyBinding normalize(int keyCode, int location) {
        int code = switch (keyCode) {
            case KeyEvent.VK_KP_UP -> KeyEvent.VK_NUMPAD8;
            case KeyEvent.VK_KP_DOWN -> KeyEvent.VK_NUMPAD2;
            case KeyEvent.VK_KP_LEFT -> KeyEvent.VK_NUMPAD4;
            case KeyEvent.VK_KP_RIGHT -> KeyEvent.VK_NUMPAD6;
            default -> keyCode;
        };
        if (code != keyCode) {
            return numpad(code);
        }
        if (location == KeyEvent.KEY_LOCATION_NUMPAD) {
            code = switch (keyCode) {
                case KeyEvent.VK_INSERT -> KeyEvent.VK_NUMPAD0;
                case KeyEvent.VK_DELETE -> KeyEvent.VK_DECIMAL;
                case KeyEvent.VK_END -> KeyEvent.VK_NUMPAD1;
                case KeyEvent.VK_DOWN -> KeyEvent.VK_NUMPAD2;
                case KeyEvent.VK_PAGE_DOWN -> KeyEvent.VK_NUMPAD3;
                case KeyEvent.VK_LEFT -> KeyEvent.VK_NUMPAD4;
                case KeyEvent.VK_CLEAR, KeyEvent.VK_BEGIN -> KeyEvent.VK_NUMPAD5;
                case KeyEvent.VK_RIGHT -> KeyEvent.VK_NUMPAD6;
                case KeyEvent.VK_HOME -> KeyEvent.VK_NUMPAD7;
                case KeyEvent.VK_UP -> KeyEvent.VK_NUMPAD8;
                case KeyEvent.VK_PAGE_UP -> KeyEvent.VK_NUMPAD9;
                default -> keyCode;
            };
            return numpad(code);
        }
        // 좌/우 Shift·Ctrl 위치 구분은 유지하고, 그 외(UNKNOWN 포함)는 STANDARD로 통일한다.
        if (location == KeyEvent.KEY_LOCATION_LEFT || location == KeyEvent.KEY_LOCATION_RIGHT) {
            return new KeyBinding(code, location);
        }
        return standard(code);
    }

    public boolean isNumpad() {
        return location == KeyEvent.KEY_LOCATION_NUMPAD;
    }

    /** 설정 화면·HUD에 보여 줄 이름. 예: "J", "넘버패드 Enter". */
    public String displayName() {
        String base = switch (keyCode) {
            case KeyEvent.VK_UP -> "↑";
            case KeyEvent.VK_DOWN -> "↓";
            case KeyEvent.VK_LEFT -> "←";
            case KeyEvent.VK_RIGHT -> "→";
            case KeyEvent.VK_DECIMAL -> ".";
            case KeyEvent.VK_ENTER -> "Enter";
            case KeyEvent.VK_SPACE -> "Space";
            default -> {
                if (keyCode >= KeyEvent.VK_NUMPAD0 && keyCode <= KeyEvent.VK_NUMPAD9) {
                    yield String.valueOf(keyCode - KeyEvent.VK_NUMPAD0);
                }
                yield KeyEvent.getKeyText(keyCode);
            }
        };
        return switch (location) {
            case KeyEvent.KEY_LOCATION_NUMPAD -> "넘버패드 " + base;
            case KeyEvent.KEY_LOCATION_LEFT -> "왼쪽 " + base;
            case KeyEvent.KEY_LOCATION_RIGHT -> "오른쪽 " + base;
            default -> base;
        };
    }
}
