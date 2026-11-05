package pixelarena.server.engine;

import pixelarena.shared.model.GameEventType;

/** 한 틱 동안 발생한 게임 사건(월드 좌표). */
public record WorldEvent(GameEventType type, int slot, String abilityId, double x, double y) {
}
