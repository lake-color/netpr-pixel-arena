package pixelarena.client.input;

/** 키 설정 묶음. 한 키보드를 나눠 쓰는 P1·P2 프로필. */
public enum InputProfile {
    LOCAL_P1("플레이어 1"),
    LOCAL_P2("플레이어 2");

    private final String label;

    InputProfile(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
