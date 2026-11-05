package pixelarena.shared.model;

import java.util.List;

/** 대기실에서 한 자리의 상태. 미선택 값은 빈 문자열/빈 목록. */
public record LobbySlot(
        int slot,
        boolean connected,
        String playerName,
        String characterId,
        List<String> cardIds,
        boolean ready) {
}
