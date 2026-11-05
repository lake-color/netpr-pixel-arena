package pixelarena.shared.data;

/**
 * 캐릭터 정의. 고유 기본 공격과 궁극기는 {@link SkillDefinition} ID로 참조한다.
 */
public record CharacterDefinition(
        String id,
        String name,
        String description,
        String image,
        int maxHp,
        double moveSpeed,
        double radius,
        String basicAttackId,
        String ultimateId) {
}
