package pixelarena.client.input;

/** 키 설정 묶음. 로컬은 P1/P2를 분리하고, 멀티는 각 PC의 자기 설정 하나를 쓴다. */
public enum InputProfile {
    LOCAL_P1("로컬 플레이어 1"),
    LOCAL_P2("로컬 플레이어 2"),
    MULTI("멀티 (내 PC)");

    private final String label;

    InputProfile(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isLocal() {
        return this == LOCAL_P1 || this == LOCAL_P2;
    }
}
