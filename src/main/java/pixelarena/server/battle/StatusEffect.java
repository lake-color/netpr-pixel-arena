package pixelarena.server.battle;

// 캐릭터에게 걸리는 버프·디버프
// - 걸기: GameCharacter.apply / 확인: value, hidden, empowered
// - value 뜻은 효과마다 다름(대부분 비율 0~1), 괄호 = 쓰는 기술
public enum StatusEffect {
    // ----- 디버프 -----
    ROOT { // 이동 불가(페르세포네 빔, 속박 덩굴), 같거나 긴 것만 덮어씀
        @Override
        void stack(double[] s, double ms, double value) {
            if (ms >= s[LEFT]) set(s, ms, value);
        }
    },
    SLOW { // 이동 속도 감소 비율(참격, 아이스 샤드, 역장), 시간은 긴 쪽·비율은 새 값
        @Override
        void stack(double[] s, double ms, double value) {
            s[LEFT] = Math.max(s[LEFT], ms);
            s[TOTAL] = Math.max(s[TOTAL], ms);
            s[VALUE] = value;
        }
    },
    VULNERABLE, // 받는 피해 증가 비율(나자르 촉수)

    // ----- 버프 -----
    HIDDEN, // 안 보임·기본 공격 멈춤, 끝나면 onStatusEnded(류헌 궁극기)
    MOVE_SPEED_UP, // 이동 속도 증가 비율(노바 궁극기)
    HASTE, // 이동 속도 증가 비율(질풍), MOVE_SPEED_UP 과 합산
    BARRIER, // 남은 보호막(수호 결계), 가장 먼저 깎임
    BASIC_COOLDOWN_DOWN, // 기본 공격 쿨타임 감소 비율(노바 궁극기)
    BASIC_DAMAGE_UP, // 기본 공격 피해 증가 비율(노바 궁극기)
    BASIC_RADIUS_UP, // 기본 공격 범위 증가 비율(노바 궁극기)
    EMPOWERED, // 오라 표시만(노바 궁극기), 질풍 등엔 안 뜨게 분리

    // ----- 기술이 직접 켜고 끄는 상태(시간 안 흐름) -----
    CHANNELING { // 이동·기본 공격 멈춤(페르세포네 왕좌)
        @Override
        boolean timed() {
            return false;
        }
    };

    // 칸: {남은 시간, 걸 때 시간, 값}
    static final int LEFT = 0;
    static final int TOTAL = 1;
    static final int VALUE = 2;

    // 기본: 시간·값 덮어씀
    void stack(double[] s, double ms, double value) {
        set(s, ms, value);
    }

    boolean timed() {
        return true;
    }

    private static void set(double[] s, double ms, double value) {
        s[LEFT] = ms;
        s[TOTAL] = ms;
        s[VALUE] = value;
    }
}
