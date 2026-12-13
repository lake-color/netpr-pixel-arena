package pixelarena.server.battle;

// 캐릭터에게 걸리는 버프·디버프
// - 걸기: GameCharacter.apply / 확인: has, value
// - value 의 뜻은 효과마다 다르다(대부분 비율 0~1). 괄호 안은 지금 쓰는 기술
public enum StatusEffect {
    // ----- 디버프 -----
    ROOT {          // 이동 불가 (페르세포네 빔, 속박 덩굴). 더 길거나 같은 속박만 덮어쓴다.
        @Override
        void stack(double[] s, double ms, double value) {
            if (ms >= s[LEFT]) {
                set(s, ms, value);
            }
        }
    },
    SLOW {          // 이동 속도 감소 비율 (참격, 아이스 샤드, 오스카 역장). 시간은 긴 쪽, 비율은 새 값.
        @Override
        void stack(double[] s, double ms, double value) {
            s[LEFT] = Math.max(s[LEFT], ms);
            s[TOTAL] = Math.max(s[TOTAL], ms);
            s[VALUE] = value;
        }
    },
    VULNERABLE,     // 받는 피해 증가 비율 (나자르 촉수)

    // ----- 버프 -----
    HIDDEN,              // 상대에게 안 보이고 기본 공격이 멈춘다. 끝나는 순간 onStatusEnded (류헌 궁극기)
    MOVE_SPEED_UP,       // 이동 속도 증가 비율 (노바 궁극기)
    HASTE,               // 이동 속도 증가 비율 (질풍 카드). MOVE_SPEED_UP 과 더해진다
    BARRIER,             // 남은 보호막 양 (수호 결계 카드). 다른 보호막보다 먼저 깎이고, 다 깎이면 끝난다
    BASIC_COOLDOWN_DOWN, // 기본 공격 쿨타임 감소 비율 (노바 궁극기)
    BASIC_DAMAGE_UP,     // 기본 공격 피해 증가 비율 (노바 궁극기)
    BASIC_RADIUS_UP,     // 기본 공격 범위 증가 비율 (노바 궁극기)
    EMPOWERED,           // 강화 오라 표시만 (노바 궁극기). 수치 버프와 따로 둬서 질풍 등에는 오라가 안 뜨게 한다

    // ----- 기술이 직접 켜고 끄는 상태(시간이 흐르지 않음) -----
    CHANNELING {    // 이동·기본 공격 멈춤 (페르세포네 왕좌)
        @Override
        boolean timed() {
            return false;
        }
    };

    // 효과 하나의 칸: {남은 시간, 걸 때 시간(진행도용), 값}
    static final int LEFT = 0;
    static final int TOTAL = 1;
    static final int VALUE = 2;

    // 다시 걸 때: 기본은 시간·값을 새로 덮어쓴다.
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
