package pixelarena.common;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

// 공용 규칙 상수와 게임 상태 자료형
// - 좌표: 논리 전장 하나, y는 아래로 증가
// - 슬롯 0 = 아래(남), 슬롯 1 = 위(북)
public final class Game {
    private Game() {
    }

    public static final String HOST = "127.0.0.1"; // 클라이언트가 접속할 서버 주소(다른 PC 서버면 그 IP로)
    public static final int PORT = 7777;
    public static final int INTRO_MS = 7500; // 시작 연출(매칭 완료 1.5초, 컷인 2초, READY·3·2·1 각 1초) 동안 전투 멈춤
    public static final int TICK_RATE = 60;

    public static final int FIELD_WIDTH = 264;
    public static final int FIELD_HEIGHT = 552;
    public static final int SPAWN_MARGIN = 64;
    public static final boolean ALLOW_DUPLICATE_CARDS = false; // 카드 3장, 중복 금지

    // 전장 5곳(그림 assets/arenas/<id>.png, 규칙은 모두 같음)
    // - 경기마다 서버가 무작위로 고름
    public record Arena(String id, String name) {
    }

    public static final List<Arena> ARENAS = List.of(
            new Arena("temple", "보랏빛 신전"),
            new Arena("astral_sanctum", "별빛 성소"),
            new Arena("frost_citadel", "서리 성채"),
            new Arena("lava_fortress", "용암 요새"),
            new Arena("moss_ruins", "이끼 유적"));

    // 없으면 null
    public static Arena arena(String id) {
        for (Arena a : ARENAS) {
            if (a.id().equals(id)) return a;
        }
        return null;
    }

    // 몸통 판정 24×38, 위치 = 중심, 발바닥 = 아래 변
    public static final int BODY_HALF_W = 12;
    public static final int BODY_HALF_H = 19;

    // 실제 이동 = moveSpeed × 배율(px/초)
    public static final double MOVE_SPEED_SCALE = 1.5;

    // 제한 시간 3분
    public static final int MATCH_TIME_MS = 180_000;

    // 궁극기 정지 2초(경기 시간·쿨타임·기술 모두 멈춤)
    // - 정지 중 상대도 궁극기 쓰면 다시 2초
    public static final int ULT_FREEZE_MS = 2000;

    // slot 이 움직일 수 있는 y 범위(자기 진영, 가운데 선 못 넘음)
    public static double ownMinY(int slot) {
        return (slot == 0 ? FIELD_HEIGHT / 2.0 : 0) + BODY_HALF_H;
    }

    public static double ownMaxY(int slot) {
        return (slot == 0 ? FIELD_HEIGHT : FIELD_HEIGHT / 2.0) - BODY_HALF_H;
    }

    // 상대 진영 쪽 y 방향(스킬 '앞쪽')
    public static int forwardY(int slot) {
        return slot == 0 ? -1 : 1;
    }

    // 슬롯 1은 화면이 180도 돌아가 부호 반대
    public static int viewSign(int slot) {
        return slot == 0 ? 1 : -1;
    }

    // 그릴 때 시점 변환: mySlot 화면 기준 좌표(서버 좌표는 그대로)
    public static double viewX(int mySlot, double worldX) {
        return mySlot == 0 ? worldX : FIELD_WIDTH - worldX;
    }

    public static double viewY(int mySlot, double worldY) {
        return mySlot == 0 ? worldY : FIELD_HEIGHT - worldY;
    }

    // 키 입력 행동(방향은 내 화면 기준, 위 = 상대 쪽)
    // - 기본 공격은 자동이라 없음
    public enum Action {
        MOVE_UP("위"), MOVE_LEFT("왼쪽"), MOVE_DOWN("아래"), MOVE_RIGHT("오른쪽"),
        SKILL_1("스킬 1"), SKILL_2("스킬 2"), SKILL_3("스킬 3"), ULTIMATE("궁극기");

        // 카드 칸 1·2·3 키
        public static final List<Action> CARDS = List.of(SKILL_1, SKILL_2, SKILL_3);

        public final String label;

        Action(String label) {
            this.label = label;
        }

        public int bit() {
            return 1 << ordinal();
        }

        public boolean isIn(int mask) {
            return (mask & bit()) != 0;
        }

        // 로그용 "위+스킬 1", 없으면 "(없음)"
        public static String describe(int mask) {
            List<String> names = new ArrayList<>();
            for (Action a : values()) {
                if (a.isIn(mask)) names.add(a.label);
            }
            return names.isEmpty() ? "(없음)" : String.join("+", names);
        }
    }

    // 능력 칸: 기본 공격·궁극기 = 캐릭터, 스킬 1~3 = 카드
    public enum Ability {
        BASIC(null),
        SKILL_1(Action.SKILL_1),
        SKILL_2(Action.SKILL_2),
        SKILL_3(Action.SKILL_3),
        ULTIMATE(Action.ULTIMATE);

        public final Action action; // BASIC 은 자동이라 null

        Ability(Action action) {
            this.action = action;
        }
    }

    public enum EventType { ABILITY_USED, HIT, DEFEATED }

    // 캐릭터 1 + 카드 3(서버가 검증)
    public record Loadout(String characterId, List<String> cardIds) implements Serializable {
        public Loadout {
            cardIds = List.copyOf(cardIds);
        }
    }

    // 캐릭터 한 명의 화면 정보
    // - abilityIds·cooldown: Ability 순서
    // - empowered: 노바 궁극기 강화
    // - hidden: 류헌 숨음(본인 화면에만)
    // - shield: 남은 보호막
    public record PlayerView(int slot, String characterId, float x, float y, int hp, int maxHp, int shield, List<String> abilityIds,
                             List<Integer> cooldownLeftMs, List<Integer> cooldownTotalMs,
                             boolean empowered, boolean hidden) implements Serializable {
        // 최대 체력 기준 0~1
        public double hpRatio() {
            return ratio(hp);
        }

        public double shieldRatio() {
            return ratio(shield);
        }

        private double ratio(int v) {
            return maxHp <= 0 ? 0 : Math.max(0, Math.min(1, v / (double) maxHp));
        }
    }

    // 투사체 아닌 기술의 화면 표시(판정은 서버)
    // - (true) = 바닥(캐릭터 아래)에 그림
    public enum EffectKind {
        NOVA_AIM, // 조준선, size = 피해 반지름
        NOVA_LASER, // 격발 레이저 (x,y)→(x2,y2)
        NOVA_BLAST, // 조준선 중앙 타격, size = 반지름
        NOVA_BLAST_EMPOWERED,
        RYUHEON_DAGGER, // 날아가는 비도, 방향 = (x2,y2)-(x,y)
        RYUHEON_STUCK(true), // 벽에 박힌 비도, 방향 = (x2,y2)-(x,y)
        RYUHEON_LINE(true), // 피격선 (x,y)→(x2,y2), size = 폭
        RYUHEON_RETURN, // 돌아오는 비도 (x,y) → 목적지 (x2,y2)
        RYUHEON_HIT, // 비도 적중
        RYUHEON_SLASH, // 베기, 방향 = (x2,y2)-(x,y)
        RYUHEON_STRIKE, // 궁극기 타격, size = 반지름
        PERSEPHONE_BEAM, // 빔 (x,y)→벽 (x2,y2), size = 폭
        PERSEPHONE_BURST, // 빔 적중 꽃
        PERSEPHONE_ROOT, // 속박된 상대
        PERSEPHONE_NIGHT(true), // 궁극기 밤: 직사각형 (x,y)~(x2,y2), size = 밝기 0~1
        PERSEPHONE_THRONE, // 왕좌(주인 캐릭터 대신 그림)
        PERSEPHONE_SLASH_WARN(true), // 참격 예고선, size = 폭
        PERSEPHONE_SLASH, // 참격, size = 폭
        PERSEPHONE_FINAL, // 마지막 큰 참격(가로 띠), size = 높이
        OSCAR_LASER, // 레이저 줄기, size = 폭
        OSCAR_HIT, // 레이저 적중
        OSCAR_FIELD(true), // 궁극기 역장: 직사각형 (x,y)~(x2,y2)
        OSCAR_FIELD_HIT, // 역장 지속 피해
        NAZAR_TENTACLE_WARN(true), // 촉수 예고: 벽 (x,y) → 위치 (x2,y2), size = 폭
        NAZAR_TENTACLE, // 촉수 타격(예고와 같은 모양)
        NAZAR_MARK(true), // 받는 피해 증가 디버프
        NAZAR_LINK, // 궁극기 실: 나자르 → 상대(상대가 숨으면 안 보냄)
        // ----- 카드 스킬 (그림 assets/skills/fx/) -----
        CARD_EXPLOSION, // 파이어볼 폭발, size = 반지름
        CARD_METEOR_WARN(true), // 메테오 예고, progress = 떨어지기까지
        CARD_METEOR, // 메테오 착탄, size = 반지름
        CARD_BLINK, // 블링크: 떠난 자리 → 나타난 자리
        CARD_BARRIER, // 수호 결계, progress = 지속 진행도
        SLOWED(true), // 이동 속도 감소(아이스 샤드, 참격, 역장)
        CARD_HEAL, // 회복, size = 회복량
        CARD_HASTE(true); // 질풍, progress = 지속 진행도

        public final boolean ground;

        EffectKind() {
            this(false);
        }

        EffectKind(boolean ground) {
            this.ground = ground;
        }
    }

    // slot 의 상대 진영 위·아래 y
    public static double enemyHalfTop(int slot) {
        return slot == 0 ? 0 : FIELD_HEIGHT / 2.0;
    }

    public static double enemyHalfBottom(int slot) {
        return enemyHalfTop(slot) + FIELD_HEIGHT / 2.0;
    }

    // 류헌 궁극기 9칸(행×3+열) 중 오래 남는 칸
    public static boolean ryuheonStrikeLingers(int cell) {
        return cell == 1 || cell == 3 || cell == 8;
    }

    // 궁극기 컷신, ageMs = 뜬 지 지난 시간, 순서 = 쓴 순서
    public record CutinView(int slot, String characterId, int ageMs) implements Serializable {
    }

    // progress 0 ~ 1
    public record EffectView(EffectKind kind, int ownerSlot, float x, float y, float x2, float y2, float size,
                             float progress) implements Serializable {
    }

    public record ProjectileView(int ownerSlot, String skillId, float x, float y, float vx, float vy)
            implements Serializable {
    }

    // timeLeftMs = 남은 경기 시간 / freezeLeftMs > 0 = 궁극기 정지 중
    public record Snapshot(long tick, List<PlayerView> players, List<ProjectileView> projectiles,
                           List<EffectView> effects, int timeLeftMs, int freezeLeftMs, List<CutinView> cutins)
            implements Serializable {
        public PlayerView player(int slot) {
            for (PlayerView p : players) {
                if (p.slot() == slot) return p;
            }
            return null;
        }
    }
}
