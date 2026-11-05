package pixelarena.shared.model;

import java.util.List;
import java.util.Optional;

/** 한 틱의 서버 권위 게임 상태. */
public record GameSnapshot(
        int sessionId,
        long tick,
        List<PlayerSnapshot> players,
        List<ProjectileSnapshot> projectiles) {

    public Optional<PlayerSnapshot> player(int slot) {
        return players.stream().filter(p -> p.slot() == slot).findFirst();
    }
}
