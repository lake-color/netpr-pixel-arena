package pixelarena.client;

import com.sun.jna.Library;
import com.sun.jna.Native;
import java.awt.KeyEventDispatcher;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import pixelarena.common.Game.Action;

// 키 설정과 키보드 상태
// - 키 설정은 1P / 2P 따로 저장(Settings, encode / decode)
// - 대전 중 키 상태는 창 포커스와 관계없이 Windows에 직접 묻는다(useWindowsKeyState)
//   → 한 PC에 창 두 개를 띄워 같이 조작 가능
//   → 두 창이 같은 키를 보므로 먼저 뜬 창 = 1P, 다음 창 = 2P 로 기본 키를 나눈다
public final class Keys implements KeyEventDispatcher {

    // 물리 키 하나. 키 위치까지 저장해서 넘버패드 Enter와 일반 Enter를 구별한다.
    public record Key(int code, int location) {
        static Key of(int code) {
            return new Key(code, KeyEvent.KEY_LOCATION_STANDARD);
        }

        static Key numpad(int code) {
            return new Key(code, KeyEvent.KEY_LOCATION_NUMPAD);
        }

        // Num Lock이 꺼진 넘버패드(0 → Insert, . → Delete 등)도 켜진 상태와 같은 키로 맞춘다.
        public static Key from(KeyEvent e) {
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

        // 좁은 칸(HUD)용 짧은 이름: 넘버패드 1 → Num1, 왼쪽 Shift → Shift
        public String shortLabel() {
            String base = base();
            return location == KeyEvent.KEY_LOCATION_NUMPAD ? "Num" + base : base;
        }

        public String label() {
            String base = base();
            return switch (location) {
                case KeyEvent.KEY_LOCATION_NUMPAD -> "넘버패드 " + base;
                case KeyEvent.KEY_LOCATION_LEFT -> "왼쪽 " + base;
                case KeyEvent.KEY_LOCATION_RIGHT -> "오른쪽 " + base;
                default -> base;
            };
        }

        private String base() {
            return switch (code) {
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
        }
    }

    // 1P: WASD + J K L H / 2P: 방향키 + 넘버패드 1 2 3 0
    static Map<Action, Key> defaults(int player) {
        Map<Action, Key> map = new EnumMap<>(Action.class);
        if (player == 2) {
            map.put(Action.MOVE_UP, Key.of(KeyEvent.VK_UP));
            map.put(Action.MOVE_LEFT, Key.of(KeyEvent.VK_LEFT));
            map.put(Action.MOVE_DOWN, Key.of(KeyEvent.VK_DOWN));
            map.put(Action.MOVE_RIGHT, Key.of(KeyEvent.VK_RIGHT));
            map.put(Action.SKILL_1, Key.numpad(KeyEvent.VK_NUMPAD1));
            map.put(Action.SKILL_2, Key.numpad(KeyEvent.VK_NUMPAD2));
            map.put(Action.SKILL_3, Key.numpad(KeyEvent.VK_NUMPAD3));
            map.put(Action.ULTIMATE, Key.numpad(KeyEvent.VK_NUMPAD0));
            return map;
        }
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

    private int player = 1;
    private final Map<Action, Key> bindings = new EnumMap<>(defaults(1));
    private final Set<Key> held = new HashSet<>();
    private final Set<Key> pressedSincePoll = new HashSet<>(); // 프레임 사이의 짧은 탭도 놓치지 않도록

    Key get(Action a) {
        return bindings.get(a);
    }

    public String label(Action a) {
        Key k = bindings.get(a);
        return k == null ? "없음" : k.label();
    }

    public String shortLabel(Action a) {
        Key k = bindings.get(a);
        return k == null ? "-" : k.shortLabel();
    }

    public void set(Action a, Key k) {
        bindings.put(a, k);
    }

    public void reset() {
        bindings.clear();
        bindings.putAll(defaults(player));
    }

    int player() {
        return player;
    }

    // 저장용 문자열: "MOVE_UP=87:1,MOVE_LEFT=65:1,…"
    String encode() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Action, Key> e : bindings.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(e.getKey().name()).append('=').append(e.getValue().code()).append(':')
                    .append(e.getValue().location());
        }
        return sb.toString();
    }

    // encode() 로 만든 문자열을 읽는다. 잘못된 항목은 건너뛴다(그 행동은 지금 키 그대로).
    void decode(String s) {
        if (s == null || s.isBlank()) {
            return;
        }
        for (String part : s.split(",")) {
            try {
                String[] kv = part.split("=", 2);
                String[] cl = kv[1].split(":", 2);
                bindings.put(Action.valueOf(kv[0]), new Key(Integer.parseInt(cl[0]), Integer.parseInt(cl[1])));
            } catch (RuntimeException ignored) {
                // 건너뜀
            }
        }
    }

    // 다른 행동과 같은 키를 쓰는 행동들.
    public Set<Action> conflicts() {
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
    public int poll() {
        int mask = 0;
        for (Map.Entry<Action, Key> e : bindings.entrySet()) {
            if (held.contains(e.getValue()) || pressedSincePoll.contains(e.getValue()) || windowsDown(e.getValue())) {
                mask |= e.getKey().bit();
            }
        }
        pressedSincePoll.clear();
        return mask;
    }

    // 창이 포커스를 잃으면 KEY_RELEASED가 안 올 수 있으므로 모두 뗀 것으로 본다.
    public void clearHeld() {
        held.clear();
        pressedSincePoll.clear();
    }

    // ===== 창 포커스와 관계없이 키 상태 읽기 (Windows GetAsyncKeyState) =====
    // poll() 은 대전 화면에서만 부르므로, 다른 창에 포커스가 있어도 키를 읽는 것은 대전 중뿐이다.

    private interface User32 extends Library {
        short GetAsyncKeyState(int vKey);
    }

    private User32 user32;              // null = 포커스 받은 창만 입력을 받는 원래 방식
    private static FileLock playerLock; // 1P/2P 자리. 프로세스가 끝날 때까지 쥐고 있는다

    // 실행할 때 한 번. Windows가 아니거나 못 읽으면 원래 방식 그대로(1P 키).
    void useWindowsKeyState() {
        if (!System.getProperty("os.name", "").startsWith("Windows")) {
            return;
        }
        try {
            user32 = Native.load("user32", User32.class);
        } catch (Throwable e) {
            System.err.println("키 상태를 직접 읽을 수 없어 포커스 받은 창만 입력을 받습니다: " + e);
            return;
        }
        player = claimPlayer();
        reset();
    }

    // 임시 폴더의 잠금 파일로 1P/2P를 정한다. 먼저 잡은 창이 1P. 셋째 창부터는 1P 키를 같이 쓴다.
    private static int claimPlayer() {
        for (int p = 1; p <= 2; p++) {
            Path file = Path.of(System.getProperty("java.io.tmpdir"), "pixel-arena-player-" + p + ".lock");
            try {
                FileChannel ch = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                FileLock lock = ch.tryLock();
                if (lock != null) {
                    playerLock = lock;
                    return p;
                }
                ch.close();
            } catch (IOException | OverlappingFileLockException ignored) {
                // 다음 번호로
            }
        }
        return 1;
    }

    private boolean windowsDown(Key k) {
        int vk = user32 == null ? 0 : windowsKey(k);
        return vk != 0 && (user32.GetAsyncKeyState(vk) & 0x8000) != 0;
    }

    // Java 키 코드 → Windows 가상 키 코드. 글자·숫자·방향키·넘버패드·F키 등은 값이 같다.
    // 넘버패드 키는 Num Lock이 켜져 있어야 읽힌다. 넘버패드 Enter는 일반 Enter와 구별하지 못한다.
    static int windowsKey(Key k) {
        int code = k.code();
        boolean right = k.location() == KeyEvent.KEY_LOCATION_RIGHT;
        boolean left = k.location() == KeyEvent.KEY_LOCATION_LEFT;
        return switch (code) {
            case KeyEvent.VK_SHIFT -> right ? 0xA1 : left ? 0xA0 : 0x10;
            case KeyEvent.VK_CONTROL -> right ? 0xA3 : left ? 0xA2 : 0x11;
            case KeyEvent.VK_ALT -> right ? 0xA5 : left ? 0xA4 : 0x12;
            case KeyEvent.VK_ENTER -> 0x0D;
            case KeyEvent.VK_COMMA -> 0xBC;
            case KeyEvent.VK_MINUS -> 0xBD;
            case KeyEvent.VK_PERIOD -> 0xBE;
            case KeyEvent.VK_SLASH -> 0xBF;
            case KeyEvent.VK_SEMICOLON -> 0xBA;
            case KeyEvent.VK_EQUALS -> 0xBB;
            case KeyEvent.VK_OPEN_BRACKET -> 0xDB;
            case KeyEvent.VK_BACK_SLASH -> 0xDC;
            case KeyEvent.VK_CLOSE_BRACKET -> 0xDD;
            case KeyEvent.VK_QUOTE -> 0xDE;
            case KeyEvent.VK_BACK_QUOTE -> 0xC0;
            case KeyEvent.VK_INSERT -> 0x2D;
            case KeyEvent.VK_DELETE -> 0x2E;
            case KeyEvent.VK_PRINTSCREEN -> 0x2C;
            case KeyEvent.VK_SEPARATOR -> 0x6C;
            case KeyEvent.VK_WINDOWS -> 0x5B;
            case KeyEvent.VK_CONTEXT_MENU -> 0x5D;
            default -> code >= 0x08 && code <= 0x87 ? code : 0; // 두 체계가 같은 값을 쓰는 구간만
        };
    }
}
