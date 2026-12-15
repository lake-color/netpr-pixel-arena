package pixelarena.client;

import java.util.HashMap;
import java.util.Map;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

// 다음 실행에도 남는 설정
// - 닉네임, 음소거, 키 설정, 덱, 캐릭터
// - Preferences(Windows 레지스트리), 못 쓰면 이번 실행 메모리에만
public final class Settings {
    private final Preferences prefs; // null = 메모리에만
    private final Map<String, String> memory = new HashMap<>();

    private Settings(Preferences prefs) {
        this.prefs = prefs;
    }

    static Settings load() {
        try {
            Preferences p = Preferences.userRoot().node("pixelarena");
            p.keys(); // 읽을 수 있는지 확인
            return new Settings(p);
        } catch (BackingStoreException | SecurityException e) {
            return new Settings(null);
        }
    }

    public String get(String key, String def) {
        if (prefs == null) return memory.getOrDefault(key, def);
        try {
            return prefs.get(key, def);
        } catch (IllegalStateException e) {
            return def;
        }
    }

    public void put(String key, String value) {
        if (prefs == null) {
            memory.put(key, value);
            return;
        }
        if (value.equals(get(key, null))) return; // 같은 값은 안 씀
        try {
            prefs.put(key, value);
            prefs.flush();
        } catch (BackingStoreException | IllegalStateException ignored) {
            // 저장 못 해도 이번 실행엔 씀
        }
    }

    boolean getBoolean(String key, boolean def) {
        return Boolean.parseBoolean(get(key, String.valueOf(def)));
    }
}
