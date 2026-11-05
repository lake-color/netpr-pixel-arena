package pixelarena.shared.data;

/** 스킬 카드 정의. 카드는 발동할 {@link SkillDefinition}을 참조한다. */
public record SkillCardDefinition(
        String id,
        String name,
        String description,
        String image,
        String skillId) {
}
