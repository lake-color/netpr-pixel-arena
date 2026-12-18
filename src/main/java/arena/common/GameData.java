package arena.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;

// data/*.properties 읽기: 캐릭터, 캐릭터 기술, 카드 (카드도 기술 하나)
public final class GameData {

    // 기술 하나: 파일의 "<앞말><id>.<키>=값" 을 필요할 때 바로 읽음 (예: card.fireball.damage=12)
    public record Skill(String id, Properties file, String prefix) {
        public String text(String key) {
            return file.getProperty(prefix + key);
        }

        // 숫자 값, 없으면 0
        public double get(String key) {
            String value = text(key);
            return value == null ? 0 : Double.parseDouble(value);
        }

        public String name() {
            return text("name");
        }

        public String description() {
            return text("description");
        }

        public String icon() {
            return text("icon");
        }

        public String projectile() {
            return text("projectile");
        }

        // #RRGGBB, 없으면 0
        public int color() {
            String c = text("color");
            return c == null ? 0 : Integer.parseInt(c.substring(1), 16);
        }

        public int damage() {
            return (int) get("damage");
        }

        public int cooldownMs() {
            return (int) get("cooldownMs");
        }
    }

    public record Character(String id, String name, String description, int maxHp,
                            double moveSpeed, String basic, String ultimate) {
    }

    private final Map<String, Skill> skills = new HashMap<>();
    private final Map<String, Character> characters = new HashMap<>();
    private final List<String> characterIds;
    private final List<String> cardIds;

    private GameData(Properties skillFile, Properties cardFile, Properties characterFile) {
        for (String id : list(skillFile, "skills")) skills.put(id, new Skill(id, skillFile, "skill." + id + "."));
        cardIds = list(cardFile, "cards");
        for (String id : cardIds) skills.put(id, new Skill(id, cardFile, "card." + id + "."));
        characterIds = list(characterFile, "characters");
        for (String id : characterIds) characters.put(id, character(characterFile, id));
    }

    public static GameData load() {
        return new GameData(read("character_skills"), read("cards"), read("characters"));
    }

    // "a,b,c" 한 줄 → 목록
    private static List<String> list(Properties p, String key) {
        return List.of(p.getProperty(key).split(","));
    }

    private static Character character(Properties p, String id) {
        String k = "character." + id + ".";
        int maxHp = Integer.parseInt(p.getProperty(k + "maxHp"));
        double moveSpeed = Double.parseDouble(p.getProperty(k + "moveSpeed"));
        return new Character(id, p.getProperty(k + "name"), p.getProperty(k + "description"), maxHp, moveSpeed,
                p.getProperty(k + "basicAttack"), p.getProperty(k + "ultimate"));
    }

    private static Properties read(String name) {
        Properties p = new Properties();
        InputStream file = GameData.class.getResourceAsStream("/data/" + name + ".properties");
        if (file == null) throw new IllegalStateException("데이터 파일이 없음: " + name);
        try (InputStream in = file) {
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("데이터 파일을 못 읽음: " + name, e);
        }
        return p;
    }

    public Skill skill(String id) {
        return skills.get(id);
    }

    public Character character(String id) {
        return characters.get(id);
    }

    public List<String> characterIds() {
        return characterIds;
    }

    public List<String> cardIds() {
        return cardIds;
    }

    // 매칭·방에 들고 갈 설정 검사, 문제 없으면 null
    public String validate(Net.Loadout l) {
        if (l == null || character(l.characterId()) == null) return "캐릭터를 골라 주세요.";
        List<String> cards = l.cards();
        if (cards == null || cards.size() != Game.CARD_SLOTS || !cardIds.containsAll(cards)) return "카드 3장을 골라 주세요.";
        if (new HashSet<>(cards).size() != Game.CARD_SLOTS) return "같은 카드는 한 번만 넣을 수 있습니다.";
        return null;
    }
}
