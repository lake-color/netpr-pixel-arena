package pixelarena.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

// 캐릭터·스킬·카드 정의. 수치는 data/*.properties 에서 읽는다(캐릭터·카드 수와 수치는 미결정 → 임시값).
public final class GameData {

    // 기본 공격·궁극기·카드 스킬 공용 투사체 정의.
    public record Skill(String id, String name, String description, String image,
                        double speed, int damage, int cooldownMs, double radius, double range,
                        int count, double spreadDegrees) {
    }

    public record Character(String id, String name, String description, String image,
                            int maxHp, double moveSpeed, double radius, String basicAttackId, String ultimateId) {
    }

    public record Card(String id, String name, String image, String skillId) {
    }

    private final Map<String, Skill> skills = new LinkedHashMap<>();
    private final Map<String, Character> characters = new LinkedHashMap<>();
    private final Map<String, Card> cards = new LinkedHashMap<>();

    private GameData() {
    }

    public static GameData load() {
        GameData data = new GameData();
        Properties sp = read("data/skills.properties");
        for (String id : ids(sp, "skills")) {
            String k = "skill." + id + ".";
            data.skills.put(id, new Skill(id, req(sp, k + "name"), sp.getProperty(k + "description", ""),
                    sp.getProperty(k + "image", ""), num(sp, k + "speed"), (int) num(sp, k + "damage"),
                    (int) num(sp, k + "cooldownMs"), num(sp, k + "radius"), num(sp, k + "range"),
                    Integer.parseInt(sp.getProperty(k + "count", "1").trim()),
                    Double.parseDouble(sp.getProperty(k + "spreadDegrees", "0").trim())));
        }
        Properties cp = read("data/characters.properties");
        for (String id : ids(cp, "characters")) {
            String k = "character." + id + ".";
            data.characters.put(id, new Character(id, req(cp, k + "name"), cp.getProperty(k + "description", ""),
                    cp.getProperty(k + "image", ""), (int) num(cp, k + "maxHp"), num(cp, k + "moveSpeed"),
                    num(cp, k + "radius"), data.skill(req(cp, k + "basicAttack")).id(),
                    data.skill(req(cp, k + "ultimate")).id()));
        }
        Properties dp = read("data/cards.properties");
        for (String id : ids(dp, "cards")) {
            String k = "card." + id + ".";
            data.cards.put(id, new Card(id, req(dp, k + "name"), dp.getProperty(k + "image", ""),
                    data.skill(req(dp, k + "skill")).id()));
        }
        return data;
    }

    public Skill skill(String id) {
        Skill s = skills.get(id);
        if (s == null) {
            throw new IllegalArgumentException("알 수 없는 스킬: " + id);
        }
        return s;
    }

    public Skill findSkill(String id) {
        return skills.get(id);
    }

    public Character character(String id) {
        return characters.get(id);
    }

    public Card card(String id) {
        return cards.get(id);
    }

    public List<Character> characters() {
        return List.copyOf(characters.values());
    }

    public List<Card> cards() {
        return List.copyOf(cards.values());
    }

    // 문제가 있으면 사용자에게 보여 줄 문장, 없으면 null.
    public String validate(Game.Loadout loadout) {
        if (loadout == null || character(loadout.characterId()) == null) {
            return "캐릭터를 선택하세요.";
        }
        List<String> ids = loadout.cardIds();
        if (ids.size() != 3) {
            return "스킬 카드 3장을 선택하세요.";
        }
        for (String id : ids) {
            if (card(id) == null) {
                return "알 수 없는 카드입니다: " + id;
            }
        }
        if (!Game.ALLOW_DUPLICATE_CARDS && new HashSet<>(ids).size() != 3) {
            return "같은 카드를 중복으로 장착할 수 없습니다.";
        }
        return null;
    }

    private static Properties read(String resource) {
        try (InputStream in = GameData.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("리소스 없음: " + resource);
            }
            Properties p = new Properties();
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                p.load(r);
            }
            return p;
        } catch (IOException e) {
            throw new IllegalStateException("게임 데이터 로드 실패: " + resource, e);
        }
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

    private static String req(Properties p, String key) {
        String v = p.getProperty(key);
        if (v == null) {
            throw new IllegalStateException("필수 항목 누락: " + key);
        }
        return v.trim();
    }

    private static double num(Properties p, String key) {
        return Double.parseDouble(req(p, key));
    }
}
