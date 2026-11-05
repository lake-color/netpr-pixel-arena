package pixelarena.shared.rules;

/**
 * 게임 전역 규칙 상수.
 *
 * <p><b>이 클래스의 수치는 전부 임시값이다.</b> 명세(10장)에서 미결정으로 남긴 항목이므로
 * 확정되면 이곳만 바꾸면 되도록 한곳에 모아 둔다.
 */
public final class GameRules {
    private GameRules() {
    }

    /** 논리 전장 너비(월드 단위). 임시값. */
    public static final int FIELD_WIDTH = 600;
    /** 논리 전장 높이(월드 단위). 세로로 긴 전장. 임시값. */
    public static final int FIELD_HEIGHT = 1000;

    /** 서버 시뮬레이션 틱 수(초당). 임시값. */
    public static final int TICK_RATE = 30;
    /** 서버 상태(GAME_STATE) 전송은 매 틱 1회. 보간·예측 없음. 임시값. */
    public static final int SNAPSHOT_EVERY_N_TICKS = 1;

    /** 각 플레이어가 장착하는 스킬 카드 수(명세 확정 사항). */
    public static final int CARD_SLOTS = 3;
    /** 같은 카드 중복 장착 허용 여부. 미결정 → 임시값으로 금지. */
    public static final boolean ALLOW_DUPLICATE_CARDS = false;

    /** 시작 위치: 자기 진영 끝에서 떨어진 거리. 임시값. */
    public static final int SPAWN_MARGIN = 120;

    /** 스킬 '앞쪽' 결정 기준. 미결정 → 임시값으로 상대 진영 방향 고정. */
    public static final FacingMode FACING_MODE = FacingMode.TOWARD_ENEMY_SIDE;

    /** 기본 서버 포트. 임시값. */
    public static final int DEFAULT_PORT = 7777;

    /** 기본 전장 스킨 ID. 스킨 선택 주체 미결정 → 임시값. */
    public static final String DEFAULT_ARENA_SKIN = "default";

    public static double tickMillis() {
        return 1000.0 / TICK_RATE;
    }
}
