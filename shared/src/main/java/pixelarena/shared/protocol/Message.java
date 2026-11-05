package pixelarena.shared.protocol;

import java.util.List;
import pixelarena.shared.model.GameEventType;
import pixelarena.shared.model.GameSnapshot;
import pixelarena.shared.model.LobbySlot;

/**
 * 클라이언트-서버 메시지 (명세 6.2 초안 기반).
 *
 * <p>직렬화 형식은 {@link MessageCodec} 참고. 메시지 이름은 명세의 제안을 따르고,
 * 구현에 필요한 WELCOME / GAME_START / ERROR 를 추가했다.
 */
public sealed interface Message {

    // ===== 클라이언트 → 서버 =====

    /** 세션 참가 요청. 서버는 WELCOME으로 세션 ID와 슬롯을 알려 준다. */
    record Join(String playerName) implements Message {
    }

    record SelectCharacter(String characterId) implements Message {
    }

    /** 카드 ID 목록. 순서대로 스킬 1, 2, 3 슬롯에 장착된다. */
    record SelectCards(List<String> cardIds) implements Message {
    }

    record Ready(boolean ready) implements Message {
    }

    /**
     * 입력 상태. {@code heldMask}는 {@link pixelarena.shared.model.InputAction} 비트 마스크이며
     * 이동 방향은 플레이어 화면 기준이다.
     */
    record Input(int sessionId, int slot, int seq, int heldMask) implements Message {
    }

    // ===== 서버 → 클라이언트 =====

    record Welcome(int sessionId, int slot) implements Message {
    }

    record LobbyState(int sessionId, List<LobbySlot> slots) implements Message {
    }

    record GameStart(int sessionId) implements Message {
    }

    record GameState(GameSnapshot snapshot) implements Message {
    }

    record GameEvent(int sessionId, GameEventType type, int slot, String abilityId, float x, float y)
            implements Message {
    }

    /** {@code winnerSlot}이 -1이면 무승부 또는 승자 없음. */
    record GameResult(int sessionId, int winnerSlot, String reason) implements Message {
    }

    record Error(String text) implements Message {
    }
}
