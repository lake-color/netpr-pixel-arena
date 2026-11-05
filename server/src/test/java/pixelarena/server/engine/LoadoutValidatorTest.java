package pixelarena.server.engine;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import pixelarena.shared.data.GameData;

class LoadoutValidatorTest {
    private final LoadoutValidator validator = new LoadoutValidator(GameData.loadDefault());

    @Test
    void acceptsExactlyThreeDistinctCards() {
        assertTrue(validator.validateCards(List.of("fireball", "lance", "spark")).isEmpty());
    }

    @Test
    void rejectsWrongCardCount() {
        assertTrue(validator.validateCards(List.of("fireball", "lance")).isPresent());
        assertTrue(validator.validateCards(List.of("fireball", "lance", "spark", "ice_shard")).isPresent());
    }

    @Test
    void rejectsUnknownOrDuplicateCards() {
        assertTrue(validator.validateCards(List.of("fireball", "lance", "nope")).isPresent());
        assertTrue(validator.validateCards(List.of("fireball", "fireball", "spark")).isPresent());
    }

    @Test
    void validatesCharacter() {
        assertTrue(validator.validateCharacter("striker").isEmpty());
        assertTrue(validator.validateCharacter("nobody").isPresent());
    }
}
