package pixelarena.server.battle;

// 캐릭터에게 걸리는 버프/디버프. 거는 쪽은 GameCharacter.apply, 확인은 has / value.
// 값(value)은 효과마다 뜻이 다르다(비율 0~1 등). 캐릭터 이름은 지금 쓰는 곳의 예시일 뿐이다.
public enum StatusEffect {

    // ===== 디버프 =====

    // 이동 불가. 더 길거나 같은 속박만 덮어쓴다. (예: 페르세포네 빔)
    ROOT(Kind.DEBUFF) {
        @Override
        void stack(double[] s, double ms, double value) {
            if (ms >= s[LEFT]) {
                s[LEFT] = ms;
                s[TOTAL] = ms;
            }
            s[VALUE] = value;
        }
    },
    // 이동 속도 감소, 값 = 줄어드는 비율. 시간은 긴 쪽, 비율은 새 값. (예: 페르세포네 참격)
    SLOW(Kind.DEBUFF) {
        @Override
        void stack(double[] s, double ms, double value) {
            s[LEFT] = Math.max(s[LEFT], ms);
            s[TOTAL] = Math.max(s[TOTAL], ms);
            s[VALUE] = value;
        }
    },
    // 받는 피해 증가, 값 = 늘어나는 비율. 중첩 없음: 다시 걸면 시간과 값을 새로 덮어쓴다. (예: 나자르 촉수)
    VULNERABLE(Kind.DEBUFF),

    // ===== 버프 =====

    // 상대에게 위치가 보이지 않고 기본 공격이 멈춘다. 끝나는 순간 onStatusEnded. (예: 류헌 궁극기)
    HIDDEN(Kind.BUFF),
    // 이동 속도 증가, 값 = 늘어나는 비율. (예: 노바 궁극기)
    MOVE_SPEED_UP(Kind.BUFF),
    // 기본 공격 쿨타임 감소, 값 = 줄어드는 비율. (예: 노바 궁극기)
    BASIC_COOLDOWN_DOWN(Kind.BUFF),
    // 기본 공격 피해 증가, 값 = 늘어나는 비율. (예: 노바 궁극기)
    BASIC_DAMAGE_UP(Kind.BUFF),
    // 기본 공격 범위 증가, 값 = 늘어나는 비율. (예: 노바 궁극기)
    BASIC_RADIUS_UP(Kind.BUFF),
    // 궁극기 강화 상태 표시(화면 오라, PlayerView.empowered). 수치 효과는 없다.
    // 이속·쿨타임 같은 수치 버프만 받은 캐릭터에는 오라가 뜨지 않도록 따로 둔다. (예: 노바 궁극기)
    EMPOWERED(Kind.BUFF),

    // ===== 기술 중 상태 (시간 없이 기술이 켜고 끈다) =====

    // 이동·기본 공격 멈춤. (예: 페르세포네 궁극기 왕좌)
    CHANNELING(Kind.SELF);

    public enum Kind { BUFF, DEBUFF, SELF }

    // 효과 하나의 저장 칸: {남은 시간, 걸 때 시간(진행도용), 값}
    static final int LEFT = 0;
    static final int TOTAL = 1;
    static final int VALUE = 2;

    public final Kind kind;

    StatusEffect(Kind kind) {
        this.kind = kind;
    }

    // 걸기. 기본: 시간·값을 새로 덮어쓴다. 이미 걸려 있을 때 다르게 처리하는 효과만 바꾼다.
    void stack(double[] s, double ms, double value) {
        s[LEFT] = ms;
        s[TOTAL] = ms;
        s[VALUE] = value;
    }

    // 시간이 흐르는 효과인가. CHANNELING처럼 기술이 직접 끄는 효과는 false.
    boolean timed() {
        return kind != Kind.SELF;
    }
}
