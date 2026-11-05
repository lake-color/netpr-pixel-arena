package pixelarena.shared.model;

/** 서버가 확정한 투사체 상태(월드 좌표). */
public record ProjectileSnapshot(
        int id,
        int ownerSlot,
        String skillId,
        float x,
        float y,
        float vx,
        float vy,
        float radius) {
}
