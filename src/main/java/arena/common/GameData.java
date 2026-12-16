package arena.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

// data/*.properties 읽기: 캐릭터, 캐릭터 기술, 카드(카드도 기술 하나)
public final class GameData {

    // 카드 쓰는 방식(kind 없으면 PROJECTILE)
    public enum Kind {
        PROJECTILE, METEOR, BLINK, BARRIER, HEAL, HASTE, CHARACTER
    }

    // 기술 하나. 숫자 키는 전부 params(damage, cooldownMs, speed, radius …)
    public record Skill(String id, String name, String description, String icon, String projectile, Kind kind,
                        int color, Map<String, Double> params) {
        public double get(String key) {
            return params.getOrDefault(key, 0.0);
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
    private final Map<String, Character> characters = new LinkedHashMap<>();
    private final List<String> cardIds = new ArrayList<>();

    public static GameData load() {
        GameData d = new GameData();
        Properties skillFile = read("character_skills");
        for (String id : skillFile.getProperty("skills").split(",")) {
            d.skills.put(id, skill(skillFile, "skill.", id, Kind.CHARACTER));
        }
        Properties cardFile = read("cards");
        for (String id : cardFile.getProperty("cards").split(",")) {
            Kind kind = Kind.valueOf(cardFile.getProperty("card." + id + ".kind", "projectile").toUpperCase());
            d.skills.put(id, skill(cardFile, "card.", id, kind));
            d.cardIds.add(id);
        }
        Properties characterFile = read("characters");
        for (String id : characterFile.getProperty("characters").split(",")) {
            d.characters.put(id, character(characterFile, id));
        }
        return d;
    }

    private static Character character(Properties p, String id) {
        String k = "character." + id + ".";
        int maxHp = Integer.parseInt(p.getProperty(k + "maxHp"));
        double moveSpeed = Double.parseDouble(p.getProperty(k + "moveSpeed"));
        return new Character(id, p.getProperty(k + "name"), p.getProperty(k + "description"), maxHp, moveSpeed,
                p.getProperty(k + "basicAttack"), p.getProperty(k + "ultimate"));
    }

    private static Skill skill(Properties p, String prefix, String id, Kind kind) {
        String k = prefix + id + ".";
        Map<String, Double> params = new HashMap<>();
        for (String key : p.stringPropertyNames()) {
            String value = p.getProperty(key);
            boolean number = value.matches("-?\\d+(\\.\\d+)?"); // 글자 값(name, icon …)은 건너뜀
            if (key.startsWith(k) && number) params.put(key.substring(k.length()), Double.parseDouble(value));
        }
        String description = p.getProperty(k + "description", "").replace("\\n", "\n"); // 파일에 적은 \n = 줄 바꿈
        String color = p.getProperty(k + "color"); // #RRGGBB, 없으면 0
        int rgb = color == null ? 0 : Integer.parseInt(color.substring(1), 16);
        return new Skill(id, p.getProperty(k + "name"), description, p.getProperty(k + "icon"), p.getProperty(k + "projectile"),
                kind, rgb, params);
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
        return List.copyOf(characters.keySet());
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
