package pixelarena.shared.data;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import pixelarena.shared.rules.GameRules;

class GameDataTest {

    @Test
    void loadsDefaultData() {
        GameData data = GameData.loadDefault();
        assertFalse(data.characters().isEmpty());
        assertTrue(data.cards().size() >= GameRules.CARD_SLOTS, "카드는 최소 3장 이상이어야 선택 가능");
    }

    @Test
    void characterAbilitiesAreSeparateFromCardSkills() {
        GameData data = GameData.loadDefault();
        Set<String> cardSkills = data.cards().stream().map(SkillCardDefinition::skillId).collect(Collectors.toSet());
        for (CharacterDefinition c : data.characters()) {
            assertNotEquals(c.basicAttackId(), c.ultimateId());
            assertFalse(cardSkills.contains(c.basicAttackId()), "기본 공격은 카드 스킬과 별개");
            assertFalse(cardSkills.contains(c.ultimateId()), "궁극기는 카드 스킬과 별개");
        }
    }

    @Test
    void rejectsDanglingReference() {
        CharacterDefinition broken = new CharacterDefinition("x", "X", "", "", 100, 100, 10, "missing", "missing");
        assertThrows(IllegalArgumentException.class, () -> new GameData(List.of(), List.of(broken), List.of()));
    }
}
