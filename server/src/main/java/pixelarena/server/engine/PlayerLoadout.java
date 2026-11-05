package pixelarena.server.engine;

import java.util.List;

/** 대기실에서 확정된 한 플레이어의 선택(캐릭터 1개 + 카드 3장). */
public record PlayerLoadout(int slot, String characterId, List<String> cardIds) {
    public PlayerLoadout {
        cardIds = List.copyOf(cardIds);
    }
}
