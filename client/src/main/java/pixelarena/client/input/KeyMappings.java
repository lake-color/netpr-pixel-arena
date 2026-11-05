package pixelarena.client.input;

import java.awt.event.KeyEvent;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import pixelarena.shared.model.InputAction;

/**
 * 프로필별 키 매핑.
 *
 * <p>저장 범위는 미결정이므로 <b>임시로 실행 중에만 유지</b>한다(파일 저장 없음).
 * 기본 공격 키는 미결정이므로 기본값을 두지 않는다(설정 화면에서 지정 가능).
 */
public final class KeyMappings {

    /** 매핑 충돌 한 건: 같은 키를 쓰는 (프로필, 행동). */
    public record Conflict(InputProfile profile, InputAction action, KeyBinding key) {
    }

    private final Map<InputProfile, EnumMap<InputAction, KeyBinding>> bindings = new EnumMap<>(InputProfile.class);

    public KeyMappings() {
        resetAll();
    }

    public static EnumMap<InputAction, KeyBinding> defaults(InputProfile profile) {
        EnumMap<InputAction, KeyBinding> map = new EnumMap<>(InputAction.class);
        switch (profile) {
            case LOCAL_P1, MULTI -> {
                map.put(InputAction.MOVE_UP, KeyBinding.standard(KeyEvent.VK_W));
                map.put(InputAction.MOVE_LEFT, KeyBinding.standard(KeyEvent.VK_A));
                map.put(InputAction.MOVE_DOWN, KeyBinding.standard(KeyEvent.VK_S));
                map.put(InputAction.MOVE_RIGHT, KeyBinding.standard(KeyEvent.VK_D));
                map.put(InputAction.SKILL_1, KeyBinding.standard(KeyEvent.VK_J));
                map.put(InputAction.SKILL_2, KeyBinding.standard(KeyEvent.VK_K));
                map.put(InputAction.SKILL_3, KeyBinding.standard(KeyEvent.VK_L));
                map.put(InputAction.ULTIMATE, KeyBinding.standard(KeyEvent.VK_H));
            }
            case LOCAL_P2 -> {
                map.put(InputAction.MOVE_UP, KeyBinding.standard(KeyEvent.VK_UP));
                map.put(InputAction.MOVE_LEFT, KeyBinding.standard(KeyEvent.VK_LEFT));
                map.put(InputAction.MOVE_DOWN, KeyBinding.standard(KeyEvent.VK_DOWN));
                map.put(InputAction.MOVE_RIGHT, KeyBinding.standard(KeyEvent.VK_RIGHT));
                map.put(InputAction.SKILL_1, KeyBinding.numpad(KeyEvent.VK_NUMPAD0));
                map.put(InputAction.SKILL_2, KeyBinding.numpad(KeyEvent.VK_DECIMAL));
                map.put(InputAction.SKILL_3, KeyBinding.numpad(KeyEvent.VK_ENTER));
                map.put(InputAction.ULTIMATE, KeyBinding.numpad(KeyEvent.VK_NUMPAD1));
            }
        }
        // InputAction.BASIC_ATTACK: 키 미결정 → 기본 매핑 없음.
        return map;
    }

    public Optional<KeyBinding> get(InputProfile profile, InputAction action) {
        return Optional.ofNullable(bindings.get(profile).get(action));
    }

    public Map<InputAction, KeyBinding> view(InputProfile profile) {
        return Map.copyOf(bindings.get(profile));
    }

    public void set(InputProfile profile, InputAction action, KeyBinding key) {
        bindings.get(profile).put(action, key);
    }

    public void unbind(InputProfile profile, InputAction action) {
        bindings.get(profile).remove(action);
    }

    public void reset(InputProfile profile) {
        bindings.put(profile, defaults(profile));
    }

    public void resetAll() {
        for (InputProfile p : InputProfile.values()) {
            reset(p);
        }
    }

    /**
     * 충돌 목록. 같은 프로필 안의 중복과, 로컬 모드에서 동시에 쓰는 P1·P2 사이의 중복을 찾는다.
     * 멀티 프로필은 다른 PC에서 쓰므로 로컬 프로필과 비교하지 않는다.
     */
    public Set<Conflict> conflicts() {
        Set<Conflict> result = new LinkedHashSet<>();
        for (InputProfile p : InputProfile.values()) {
            collect(p, p, result);
        }
        collect(InputProfile.LOCAL_P1, InputProfile.LOCAL_P2, result);
        return result;
    }

    public Set<Conflict> conflicts(InputProfile profile) {
        Set<Conflict> result = new LinkedHashSet<>();
        for (Conflict c : conflicts()) {
            if (c.profile() == profile) {
                result.add(c);
            }
        }
        return result;
    }

    private void collect(InputProfile a, InputProfile b, Set<Conflict> out) {
        for (Map.Entry<InputAction, KeyBinding> ea : bindings.get(a).entrySet()) {
            for (Map.Entry<InputAction, KeyBinding> eb : bindings.get(b).entrySet()) {
                boolean sameEntry = a == b && ea.getKey() == eb.getKey();
                if (!sameEntry && ea.getValue().equals(eb.getValue())) {
                    out.add(new Conflict(a, ea.getKey(), ea.getValue()));
                    out.add(new Conflict(b, eb.getKey(), eb.getValue()));
                }
            }
        }
    }
}
