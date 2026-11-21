package pixelarena.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

// 캐릭터·스킬·카드 정의. 수치는 data/*.properties 에서 읽는다(캐릭터·카드 수와 수치는 미결정 → 임시값).
public final class GameData {

    // 기본 공격·궁극기·카드 스킬 공용 정의. 투사체가 아닌 기술(노바·류헌 등)의 추가 수치는 params.
    // icon = HUD 기술 칸 그림, projectile = 날아가는 투사체 그림(assets 기준 경로, 없으면 임시 도형).
    public record Skill(String id, String name, String description, String icon, String projectile,
                        double speed, int damage, int cooldownMs, double radius, double range,
                        int count, double spreadDegrees, Map<String, Double> params) {
        public double param(String key) {
            Double v = params.get(key);
            if (v == null) {
                throw new IllegalStateException("필수 항목 누락: skill." + id + "." + key);
            }
            return v;
        }
    }

    private static final Set<String> SKILL_KEYS = Set.of("name", "description", "icon", "projectile", "speed", "damage",
            "cooldownMs", "radius", "range", "count", "spreadDegrees");

    // art = 캐릭터 그림 폴더(assets 기준, 예: characters/nova). 동작·이펙트·컷신·아이콘이 그 안에 있다.
    public record Character(String id, String name, String description, String art,
                            int maxHp, double moveSpeed, String basicAttackId, String ultimateId) {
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
            Map<String, Double> params = new HashMap<>();
            for (String key : sp.stringPropertyNames()) {
                String rest = key.startsWith(k) ? key.substring(k.length()) : "";
                if (!rest.isEmpty() && !SKILL_KEYS.contains(rest)) {
                    params.put(rest, num(sp, key));
                }
            }
            data.skills.put(id, new Skill(id, req(sp, k + "name"), sp.getProperty(k + "description", ""),
                    sp.getProperty(k + "icon", ""), sp.getProperty(k + "projectile", ""), opt(sp, k + "speed", 0), (int) num(sp, k + "damage"),
                    (int) num(sp, k + "cooldownMs"), opt(sp, k + "radius", 0), opt(sp, k + "range", 0),
                    (int) opt(sp, k + "count", 1), opt(sp, k + "spreadDegrees", 0), Map.copyOf(params)));
        }
        Properties cp = read("data/characters.properties");
        for (String id : ids(cp, "characters")) {
            String k = "character." + id + ".";
            data.characters.put(id, new Character(id, req(cp, k + "name"), cp.getProperty(k + "description", ""),
                    cp.getProperty(k + "art", "characters/" + id), (int) num(cp, k + "maxHp"), num(cp, k + "moveSpeed"),
                    data.skill(req(cp, k + "basicAttack")).id(),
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

    private static double opt(Properties p, String key, double fallback) {
        String v = p.getProperty(key);
        return v == null ? fallback : Double.parseDouble(v.trim());
    }
}
