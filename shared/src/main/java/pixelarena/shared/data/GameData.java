package pixelarena.shared.data;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.function.Function;

/**
 * 캐릭터·스킬·카드 정의 저장소.
 *
 * <p>정의는 코드에 하드코딩하지 않고 {@code data/*.properties} 리소스에서 읽는다.
 * 새 캐릭터/카드를 추가할 때는 데이터 파일과 에셋만 추가하면 된다.
 */
public final class GameData {
    private final Map<String, SkillDefinition> skills;
    private final Map<String, CharacterDefinition> characters;
    private final Map<String, SkillCardDefinition> cards;

    public GameData(List<SkillDefinition> skills,
                    List<CharacterDefinition> characters,
                    List<SkillCardDefinition> cards) {
        this.skills = index(skills, SkillDefinition::id);
        this.characters = index(characters, CharacterDefinition::id);
        this.cards = index(cards, SkillCardDefinition::id);
        validateReferences();
    }

    /** 클래스패스의 기본 데이터 파일을 읽는다. */
    public static GameData loadDefault() {
        try {
            return new GameData(
                    parseSkills(load("data/skills.properties")),
                    parseCharacters(load("data/characters.properties")),
                    parseCards(load("data/cards.properties")));
        } catch (IOException e) {
            throw new IllegalStateException("게임 데이터 로드 실패", e);
        }
    }

    public SkillDefinition skill(String id) {
        SkillDefinition def = skills.get(id);
        if (def == null) {
            throw new IllegalArgumentException("알 수 없는 스킬: " + id);
        }
        return def;
    }

    public Optional<SkillDefinition> findSkill(String id) {
        return Optional.ofNullable(skills.get(id));
    }

    public Optional<CharacterDefinition> findCharacter(String id) {
        return Optional.ofNullable(characters.get(id));
    }

    public Optional<SkillCardDefinition> findCard(String id) {
        return Optional.ofNullable(cards.get(id));
    }

    public List<CharacterDefinition> characters() {
        return List.copyOf(characters.values());
    }

    public List<SkillCardDefinition> cards() {
        return List.copyOf(cards.values());
    }

    private void validateReferences() {
        for (CharacterDefinition c : characters.values()) {
            skill(c.basicAttackId());
            skill(c.ultimateId());
        }
        for (SkillCardDefinition card : cards.values()) {
            skill(card.skillId());
        }
    }

    private static <T> Map<String, T> index(List<T> items, Function<T, String> idOf) {
        Map<String, T> map = new LinkedHashMap<>();
        for (T item : items) {
            if (map.put(idOf.apply(item), item) != null) {
                throw new IllegalArgumentException("중복 ID: " + idOf.apply(item));
            }
        }
        return Collections.unmodifiableMap(map);
    }

    private static Properties load(String resource) throws IOException {
        InputStream in = GameData.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new IOException("리소스 없음: " + resource);
        }
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            Properties props = new Properties();
            props.load(reader);
            return props;
        }
    }

    static List<SkillDefinition> parseSkills(Properties p) {
        List<SkillDefinition> list = new ArrayList<>();
        for (String id : ids(p, "skills")) {
            Entry e = new Entry(p, "skill." + id);
            list.add(new SkillDefinition(id,
                    e.str("name"), e.str("description", ""), e.str("image", ""),
                    e.dbl("speed"), e.integer("damage"), e.integer("cooldownMs"),
                    e.dbl("radius"), e.dbl("range"),
                    (int) e.dbl("count", 1), e.dbl("spreadDegrees", 0)));
        }
        return list;
    }

    static List<CharacterDefinition> parseCharacters(Properties p) {
        List<CharacterDefinition> list = new ArrayList<>();
        for (String id : ids(p, "characters")) {
            Entry e = new Entry(p, "character." + id);
            list.add(new CharacterDefinition(id,
                    e.str("name"), e.str("description", ""), e.str("image", ""),
                    e.integer("maxHp"), e.dbl("moveSpeed"), e.dbl("radius"),
                    e.str("basicAttack"), e.str("ultimate")));
        }
        return list;
    }

    static List<SkillCardDefinition> parseCards(Properties p) {
        List<SkillCardDefinition> list = new ArrayList<>();
        for (String id : ids(p, "cards")) {
            Entry e = new Entry(p, "card." + id);
            list.add(new SkillCardDefinition(id,
                    e.str("name"), e.str("description", ""), e.str("image", ""), e.str("skill")));
        }
        return list;
    }

    private static List<String> ids(Properties p, String key) {
        List<String> ids = new ArrayList<>();
        for (String id : p.getProperty(key, "").split(",")) {
            if (!id.isBlank()) {
                ids.add(id.trim());
            }
        }
        return ids;
    }

    private record Entry(Properties props, String prefix) {
        String str(String key) {
            String v = props.getProperty(prefix + "." + key);
            if (v == null) {
                throw new IllegalArgumentException("필수 항목 누락: " + prefix + "." + key);
            }
            return v.trim();
        }

        String str(String key, String fallback) {
            return props.getProperty(prefix + "." + key, fallback).trim();
        }

        double dbl(String key) {
            return Double.parseDouble(str(key));
        }

        double dbl(String key, double fallback) {
            String v = props.getProperty(prefix + "." + key);
            return v == null ? fallback : Double.parseDouble(v.trim());
        }

        int integer(String key) {
            return Integer.parseInt(str(key));
        }
    }
}
