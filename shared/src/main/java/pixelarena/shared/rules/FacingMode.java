package pixelarena.shared.rules;

/**
 * 스킬 '앞쪽' 방향 결정 방식 후보 (명세 4.3 / 10장 3번, 미결정).
 */
public enum FacingMode {
    /** 항상 상대 진영 쪽(내 화면 기준 위쪽)으로 발사. */
    TOWARD_ENEMY_SIDE,
    /** 캐릭터가 마지막으로 이동한 방향으로 발사. 처음에는 상대 진영 방향. */
    LAST_MOVE_DIRECTION
}
