package pixelarena.server.engine;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import pixelarena.shared.data.GameData;
import pixelarena.shared.rules.GameRules;

/** 캐릭터·카드 선택 검증. 서버가 최종 판단한다. */
public final class LoadoutValidator {
    private final GameData data;

    public LoadoutValidator(GameData data) {
        this.data = data;
    }

    /** 문제가 있으면 사용자에게 보여 줄 메시지를, 없으면 empty를 돌려준다. */
    public Optional<String> validateCharacter(String characterId) {
        if (characterId == null || data.findCharacter(characterId).isEmpty()) {
            return Optional.of("알 수 없는 캐릭터입니다: " + characterId);
        }
        return Optional.empty();
    }

    public Optional<String> validateCards(List<String> cardIds) {
        if (cardIds == null || cardIds.size() != GameRules.CARD_SLOTS) {
            return Optional.of("스킬 카드는 정확히 " + GameRules.CARD_SLOTS + "장을 선택해야 합니다.");
        }
        for (String id : cardIds) {
            if (data.findCard(id).isEmpty()) {
                return Optional.of("알 수 없는 카드입니다: " + id);
            }
        }
        if (!GameRules.ALLOW_DUPLICATE_CARDS && new HashSet<>(cardIds).size() != cardIds.size()) {
            return Optional.of("같은 카드를 중복으로 장착할 수 없습니다.");
        }
        return Optional.empty();
    }
}
