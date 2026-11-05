package pixelarena.shared.model;

/**
 * 플레이어가 가진 능력 슬롯. 기본 공격·궁극기(캐릭터 고유)와 스킬 1~3(카드)은 별개다.
 */
public enum AbilitySlot {
    BASIC(InputAction.BASIC_ATTACK, "기본"),
    SKILL_1(InputAction.SKILL_1, "스킬 1"),
    SKILL_2(InputAction.SKILL_2, "스킬 2"),
    SKILL_3(InputAction.SKILL_3, "스킬 3"),
    ULTIMATE(InputAction.ULTIMATE, "궁극기");

    private final InputAction action;
    private final String label;

    AbilitySlot(InputAction action, String label) {
        this.action = action;
        this.label = label;
    }

    public InputAction action() {
        return action;
    }

    public String label() {
        return label;
    }

    public static AbilitySlot cardSlot(int index) {
        return switch (index) {
            case 0 -> SKILL_1;
            case 1 -> SKILL_2;
            case 2 -> SKILL_3;
            default -> throw new IllegalArgumentException("카드 슬롯 범위 밖: " + index);
        };
    }
}
