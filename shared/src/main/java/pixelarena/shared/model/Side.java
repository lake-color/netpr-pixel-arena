package pixelarena.shared.model;

/**
 * 논리 전장에서의 진영.
 *
 * <p>월드 좌표는 화면 좌표처럼 y가 아래로 증가한다. SOUTH 진영은 월드 아래쪽(y가 큼),
 * NORTH 진영은 월드 위쪽에서 시작한다. 화면에서는 각 플레이어가 언제나 자기 진영을 아래로 본다
 * (클라이언트의 ViewTransform 담당).
 */
public enum Side {
    SOUTH,
    NORTH;

    public static Side ofSlot(int slot) {
        return slot == 0 ? SOUTH : NORTH;
    }

    public Side opposite() {
        return this == SOUTH ? NORTH : SOUTH;
    }

    /** 상대 진영을 향하는 월드 기준 y 방향(-1 또는 +1). */
    public int forwardY() {
        return this == SOUTH ? -1 : 1;
    }

    /**
     * 플레이어 시점의 방향 벡터 부호. 화면 기준 '위'를 월드 방향으로 바꿀 때 곱한다.
     * SOUTH는 화면=월드, NORTH는 180도 회전이므로 x·y 모두 반전.
     */
    public int viewToWorldSign() {
        return this == SOUTH ? 1 : -1;
    }
}
