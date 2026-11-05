package pixelarena.shared.model;

import java.util.List;

/**
 * 서버가 확정한 한 플레이어의 상태(월드 좌표). abilityIds / cooldown 배열은 {@link AbilitySlot} 순서.
 */
public record PlayerSnapshot(
        int slot,
        String characterId,
        float x,
        float y,
        float facingX,
        float facingY,
        int hp,
        int maxHp,
        List<String> abilityIds,
        List<Integer> cooldownRemainingMs,
        List<Integer> cooldownTotalMs) {

    public Side side() {
        return Side.ofSlot(slot);
    }

    public String abilityId(AbilitySlot slot) {
        return abilityIds.get(slot.ordinal());
    }

    public int remainingMs(AbilitySlot slot) {
        return cooldownRemainingMs.get(slot.ordinal());
    }

    public int totalMs(AbilitySlot slot) {
        return cooldownTotalMs.get(slot.ordinal());
    }
}
