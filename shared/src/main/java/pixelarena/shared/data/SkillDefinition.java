package pixelarena.shared.data;

/**
 * 투사체형 능력 정의. 캐릭터 기본 공격·궁극기와 카드 스킬이 모두 이 형식을 쓴다.
 *
 * @param image         에셋 경로(assets/ 기준). 없으면 클라이언트가 임시 도형으로 그린다.
 * @param speed         투사체 속도(월드 단위/초)
 * @param range         최대 사거리(월드 단위)
 * @param count         한 번에 발사하는 투사체 수
 * @param spreadDegrees 투사체가 여러 개일 때 전체 부채꼴 각도
 */
public record SkillDefinition(
        String id,
        String name,
        String description,
        String image,
        double speed,
        int damage,
        int cooldownMs,
        double radius,
        double range,
        int count,
        double spreadDegrees) {
}
