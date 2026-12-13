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

// 캐릭터·스킬·카드 정의(캐릭터 5종, 카드 12장)
// - 수치는 data/*.properties 에서 읽는다
public final class GameData {

    // 기본 공격·궁극기·카드 스킬 공용 정의. 투사체가 아닌 기술(노바·류헌 등)의 추가 수치는 params.
    // icon = HUD 기술 칸 그림, projectile = 날아가는 투사체 그림(assets 기준 경로. 없으면 HUD는 얼굴, 투사체는 안 그림).
    public record Skill(String id, String name, String description, String icon, String projectile,
                        double speed, int damage, int cooldownMs, double radius, double range,
                        int count, double spreadDegrees, Map<String, Double> params) {
        public double param(String key) {
            Double v = params.get(key);
            if (v == null) {
                throw new IllegalStateException("필수 항목 누락: " + id + "." + key);
            }
            return v;
        }

        // 없어도 되는 항목: 없으면 fallback.
        public double param(String key, double fallback) {
            return params.getOrDefault(key, fallback);
        }
    }

    // 이 밖의 키는 기술별 추가 수치(params). image 는 카드 그림(cards.properties).
    private static final Set<String> SKILL_KEYS = Set.of("name", "description", "icon", "projectile", "speed", "damage",
            "cooldownMs", "radius", "range", "count", "spreadDegrees", "image", "kind", "color");

    // art = 캐릭터 그림 폴더(assets 기준, 예: characters/nova). 동작·이펙트·컷신·아이콘이 그 안에 있다.
    // color·cutinColor = 0xRRGGBB (테마 색, 궁극기 컷인 띠 색). 서버는 쓰지 않는다.
    public record Character(String id, String name, String description, String art,
                            int maxHp, double moveSpeed, String basicAttackId, String ultimateId,
                            int color, int cutinColor) {
    }

    // 카드 하나 = 스킬 하나(스킬 ID = 카드 ID)
    // - kind : 쓰는 방식
    //          projectile(정면 투사체, 기본) / meteor(상대 자리에 낙하) / blink(순간이동)
    //          barrier(보호막) / heal(회복) / haste(이동 속도 증가)
    // - color: 0xRRGGBB 카드 색
    public record Card(String id, String name, String image, String skillId, String kind, int color) {
        public static final Set<String> KINDS = Set.of("projectile", "meteor", "blink", "barrier", "heal", "haste");
    }

    private final Map<String, Skill> skills = new LinkedHashMap<>();
    private final Map<String, Character> characters = new LinkedHashMap<>();
    private final Map<String, Card> cards = new LinkedHashMap<>();

    private GameData() {
    }

    public static GameData load() {
        GameData data = new GameData();
        Properties sp = read("data/character_skills.properties");
        for (String id : ids(sp, "skills")) {
            data.skills.put(id, skill(sp, "skill." + id + ".", id));
        }
        Properties cp = read("data/characters.properties");
        for (String id : ids(cp, "characters")) {
            String k = "character." + id + ".";
            data.characters.put(id, new Character(id, req(cp, k + "name"), cp.getProperty(k + "description", ""),
                    cp.getProperty(k + "art", "characters/" + id), (int) num(cp, k + "maxHp"), num(cp, k + "moveSpeed"),
                    data.skill(req(cp, k + "basicAttack")).id(),
                    data.skill(req(cp, k + "ultimate")).id(), rgb(cp, k + "color"), rgb(cp, k + "cutinColor")));
        }
        Properties dp = read("data/cards.properties");
        for (String id : ids(dp, "cards")) {
            String k = "card." + id + ".";
            if (data.skills.containsKey(id)) {
                throw new IllegalStateException("카드 ID가 캐릭터 기술 ID와 겹칩니다: " + id);
            }
            data.skills.put(id, skill(dp, k, id));
            String kind = dp.getProperty(k + "kind", "projectile").trim();
            if (!Card.KINDS.contains(kind)) {
                throw new IllegalStateException("알 수 없는 카드 종류: " + id + ".kind=" + kind);
            }
            data.cards.put(id, new Card(id, req(dp, k + "name"), dp.getProperty(k + "image", ""), id, kind,
                    rgb(dp, k + "color")));
        }
        return data;
    }

    // k = "skill.<id>." 또는 "card.<id>." 로 시작하는 키들로 기술 하나를 만든다.
    private static Skill skill(Properties p, String k, String id) {
        Map<String, Double> params = new HashMap<>();
        for (String key : p.stringPropertyNames()) {
            String rest = key.startsWith(k) ? key.substring(k.length()) : "";
            if (!rest.isEmpty() && !SKILL_KEYS.contains(rest)) {
                params.put(rest, num(p, key));
            }
        }
        return new Skill(id, req(p, k + "name"), p.getProperty(k + "description", ""),
                p.getProperty(k + "icon", ""), p.getProperty(k + "projectile", ""), opt(p, k + "speed", 0),
                (int) num(p, k + "damage"), (int) num(p, k + "cooldownMs"), opt(p, k + "radius", 0),
                opt(p, k + "range", 0), (int) opt(p, k + "count", 1), opt(p, k + "spreadDegrees", 0),
                Map.copyOf(params));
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

    // "#rrggbb" → 0xRRGGBB
    private static int rgb(Properties p, String key) {
        return Integer.parseInt(req(p, key).replace("#", ""), 16);
    }

    private static double opt(Properties p, String key, double fallback) {
        String v = p.getProperty(key);
        return v == null ? fallback : Double.parseDouble(v.trim());
    }
}
