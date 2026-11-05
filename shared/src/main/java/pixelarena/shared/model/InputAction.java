package pixelarena.shared.model;

/**
 * 플레이어 입력 행동. 비트 마스크로 서버에 전송한다.
 *
 * <p>이동 방향은 <b>플레이어 자신의 화면 기준</b>이다(위 = 상대 진영 쪽).
 * 월드 방향으로의 변환은 서버가 진영 정보로 단 한 번만 수행한다.
 */
public enum InputAction {
    MOVE_UP("위로 이동"),
    MOVE_LEFT("왼쪽 이동"),
    MOVE_DOWN("아래로 이동"),
    MOVE_RIGHT("오른쪽 이동"),
    SKILL_1("스킬 1"),
    SKILL_2("스킬 2"),
    SKILL_3("스킬 3"),
    ULTIMATE("궁극기"),
    /** 기본 공격. 키는 미결정이므로 기본 매핑이 없다. */
    BASIC_ATTACK("기본 공격");

    private final String label;

    InputAction(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public int bit() {
        return 1 << ordinal();
    }

    public boolean isIn(int mask) {
        return (mask & bit()) != 0;
    }
}
