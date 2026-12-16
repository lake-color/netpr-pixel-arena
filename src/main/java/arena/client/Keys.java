package arena.client;

import arena.common.Game.Action;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.prefs.Preferences;

// 키 설정과 키 읽기
// - 키 = 스캔 코드(+0x100 확장 키): 넘버패드 Enter ≠ Enter, Num Lock 과 관계없이 넘버패드가 같음
// - Windows 저수준 훅으로 창 포커스와 관계없이 읽음(한 PC 에 클라이언트 둘)
// - 1P / 2P 설정을 따로 저장
public final class Keys {
    public static final int ESC = 0x01;
    private static final int[][] DEFAULTS = {
            {0x11, 0x1F, 0x1E, 0x20, 0x24, 0x25, 0x26, 0x23},            // W S A D, J K L, H
            {0x148, 0x150, 0x14B, 0x14D, 0x4F, 0x50, 0x51, 0x52}};      // 방향키, 넘버패드 1 2 3, 0
    private static final Map<Integer, String> NAMES = new HashMap<>();

    static {
        putRow(0x02, "1234567890");
        putRow(0x10, "QWERTYUIOP");
        putRow(0x1E, "ASDFGHJKL");
        putRow(0x2C, "ZXCVBNM");
        int[] pad = {0x52, 0x4F, 0x50, 0x51, 0x4B, 0x4C, 0x4D, 0x47, 0x48, 0x49};
        for (int i = 0; i < 10; i++) NAMES.put(pad[i], "넘버패드 " + i);
        NAMES.put(0x53, "넘버패드 .");
        NAMES.put(0x11C, "넘버패드 Enter");
        NAMES.put(0x4E, "넘버패드 +");
        NAMES.put(0x4A, "넘버패드 -");
        NAMES.put(0x37, "넘버패드 *");
        NAMES.put(0x135, "넘버패드 /");
        NAMES.put(0x148, "↑");
        NAMES.put(0x150, "↓");
        NAMES.put(0x14B, "←");
        NAMES.put(0x14D, "→");
        NAMES.put(0x39, "Space");
        NAMES.put(0x1C, "Enter");
        NAMES.put(0x0F, "Tab");
        NAMES.put(0x2A, "왼쪽 Shift");
        NAMES.put(0x36, "오른쪽 Shift");
        NAMES.put(0x1D, "왼쪽 Ctrl");
        NAMES.put(0x11D, "오른쪽 Ctrl");
        NAMES.put(0x38, "왼쪽 Alt");
        NAMES.put(0x28, "'");
        NAMES.put(0x33, ",");
        NAMES.put(0x34, ".");
        NAMES.put(0x35, "/");
        NAMES.put(0x1A, "[");
        NAMES.put(0x1B, "]");
        NAMES.put(0x0C, "-");
        NAMES.put(0x0D, "=");
        NAMES.put(0x2B, "\\");
        NAMES.put(0x29, "`");
        NAMES.put(0x0E, "Backspace");
        NAMES.put(0x152, "Insert");
        NAMES.put(0x153, "Delete");
        NAMES.put(0x147, "Home");
        NAMES.put(0x14F, "End");
        NAMES.put(0x149, "Page Up");
        NAMES.put(0x151, "Page Down");
    }

    // 키보드 한 줄: 스캔 코드가 왼쪽부터 1씩 늘어남
    private static void putRow(int first, String row) {
        for (int i = 0; i < row.length(); i++) NAMES.put(first + i, String.valueOf(row.charAt(i)));
    }

    public final int player; // 0 = 1P, 1 = 2P
    private final Preferences prefs;
    private final int[] boundKeys; // 행동 순서대로 키
    private final Set<Integer> held = new HashSet<>();
    private volatile IntConsumer capture; // 키 설정 창이 다음 키를 기다림

    public Keys(int player) {
        this.player = player;
        this.prefs = Preferences.userNodeForPackage(Keys.class).node("keys" + (player + 1));
        boundKeys = new int[Action.values().length];
        for (Action a : Action.values()) boundKeys[a.ordinal()] = prefs.getInt(a.name(), DEFAULTS[player][a.ordinal()]);
        startHook();
    }

    public static String keyName(int key) {
        return NAMES.getOrDefault(key, String.format("키 %X", key));
    }

    // HUD 용 짧은 이름(넘버패드 0 → Num0)
    public String shortName(Action a) {
        return keyName(a).replace("넘버패드 ", "Num").replace("왼쪽 ", "").replace("오른쪽 ", "");
    }

    public int keyOf(Action a) {
        return boundKeys[a.ordinal()];
    }

    public String keyName(Action a) {
        return keyName(keyOf(a));
    }

    public void bind(Action a, int key) {
        boundKeys[a.ordinal()] = key;
        prefs.putInt(a.name(), key);
    }

    public void reset() {
        for (Action a : Action.values()) bind(a, DEFAULTS[player][a.ordinal()]);
    }

    // 두 행동에 같은 키
    public boolean duplicated(Action a) {
        return Arrays.stream(boundKeys).filter(k -> k == keyOf(a)).count() > 1;
    }

    public boolean anyDuplicated() {
        return Arrays.stream(boundKeys).distinct().count() < boundKeys.length;
    }

    // 다음에 누르는 키 하나를 넘김(null = 취소)
    public void captureNextKey(IntConsumer next) {
        capture = next;
    }

    // 누르고 있는 행동들(행동마다 비트 하나, 서버로 보냄)
    public synchronized int pressedActions() {
        int bits = 0;
        for (Action a : Action.values()) {
            if (held.contains(keyOf(a))) bits |= a.bit();
        }
        return bits;
    }

    public synchronized boolean isHeld(int key) {
        return held.contains(key);
    }

    private synchronized void keyEvent(int key, boolean down) {
        if (!down) {
            held.remove(key);
            return;
        }
        held.add(key);
        IntConsumer c = capture;
        if (c == null) return;
        capture = null;
        c.accept(key);
    }

    // 저수준 키보드 훅: 메시지 루프가 있는 스레드에서만 동작
    private void startHook() {
        Thread t = new Thread(() -> {
            try {
                WinDef.HMODULE module = Kernel32.INSTANCE.GetModuleHandle(null);
                WinUser.LowLevelKeyboardProc proc = (code, wParam, info) -> {
                    if (code >= 0) {
                        int msg = wParam.intValue();
                        boolean down = msg == WinUser.WM_KEYDOWN || msg == WinUser.WM_SYSKEYDOWN;
                        boolean extended = (info.flags & 1) != 0;
                        keyEvent(info.scanCode | (extended ? 0x100 : 0), down);
                    }
                    WinDef.LPARAM lParam = new WinDef.LPARAM(Pointer.nativeValue(info.getPointer()));
                    return User32.INSTANCE.CallNextHookEx(null, code, wParam, lParam); // 다른 프로그램도 키를 받게
                };
                User32.INSTANCE.SetWindowsHookEx(WinUser.WH_KEYBOARD_LL, proc, module, 0);
                WinUser.MSG msg = new WinUser.MSG();
                while (User32.INSTANCE.GetMessage(msg, null, 0, 0) > 0) {
                    User32.INSTANCE.TranslateMessage(msg);
                    User32.INSTANCE.DispatchMessage(msg);
                }
            } catch (LinkageError notWindows) { // JNA 가 Windows 함수를 못 찾음
                // Windows 가 아니면 키를 못 읽음
            }
        }, "keyboard-hook");
        t.setDaemon(true);
        t.start();
    }
}
