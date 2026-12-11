package pixelarena.common;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

// 서버·클라이언트 공용 규칙 상수와 게임 상태 자료형.
// 좌표계: 논리 전장 하나, y는 아래로 증가. 슬롯 0은 아래(남쪽), 슬롯 1은 위(북쪽)에서 시작한다.
public final class Game {
    private Game() {
    }

    public static final String HOST = "127.0.0.1"; // 클라이언트 기본 접속 주소(타이틀 화면에서 바꾼다)
    public static final int PORT = 7777;
    public static final int INTRO_MS = 3000; // 경기 시작 연출(VS → READY → FIGHT) 동안 전투가 멈춰 있다
    public static final int TICK_RATE = 60;        // 120은 테스트 후 결정

    public static final int FIELD_WIDTH = 264;     // 임시값
    public static final int FIELD_HEIGHT = 552;    // 임시값
    public static final int SPAWN_MARGIN = 64;     // 임시값
    public static final boolean ALLOW_DUPLICATE_CARDS = false; // 카드 3장, 같은 카드 중복 금지

    // 전장 5곳. 그림 = assets/arenas/<id>.png. 방은 방장이 고르고(기본 무작위), 빠른 매칭은 서버가 무작위로 고른다.
    // 전장은 그림만 다르고 규칙(크기·벽)은 모두 같다.
    public record Arena(String id, String name) {
    }

    public static final List<Arena> ARENAS = List.of(
            new Arena("temple", "보랏빛 신전"),
            new Arena("astral_sanctum", "별빛 성소"),
            new Arena("frost_citadel", "서리 성채"),
            new Arena("lava_fortress", "용암 요새"),
            new Arena("moss_ruins", "이끼 유적"));
    public static final String RANDOM_ARENA = "random";

    // id 의 전장. 없으면 null.
    public static Arena arena(String id) {
        for (Arena a : ARENAS) {
            if (a.id().equals(id)) {
                return a;
            }
        }
        return null;
    }

    // 화면·로그에 쓰는 전장 이름. 무작위(또는 모르는 id)면 "무작위".
    public static String arenaName(String id) {
        Arena a = arena(id);
        return a == null ? "무작위" : a.name();
    }

    // 캐릭터 판정: 몸통 사각형 24×38. 캐릭터 위치 = 사각형 중심, 발바닥 = 사각형 아래 변.
    public static final int BODY_HALF_W = 12;
    public static final int BODY_HALF_H = 19;

    // 이동 속도 배율: 실제 이동 = 캐릭터 moveSpeed × 이 값 (px/초). 5배 → 3배 → 1.5배로 낮춤.
    public static final double MOVE_SPEED_SCALE = 1.5;

    // 제한 시간 3분. 그때까지 안 끝나면 체력 많은 쪽 승리, 같으면 무승부.
    public static final int MATCH_TIME_MS = 180_000;

    // 궁극기를 쓰면 2초 동안 시간이 멈추고 컷신이 뜬다(남은 경기 시간·쿨타임·기술 시간 모두 멈춤).
    // 멈춘 동안 상대도 궁극기를 쓸 수 있고, 그러면 다시 2초로 채운다.
    public static final int ULT_FREEZE_MS = 2000;

    // slot 이 움직일 수 있는 세로 범위(캐릭터 중심 y): 자기 진영(전장 절반) 안. 몸통이 가운데 선을 넘지 않는다.
    public static double ownMinY(int slot) {
        return (slot == 0 ? FIELD_HEIGHT / 2.0 : 0) + BODY_HALF_H;
    }

    public static double ownMaxY(int slot) {
        return (slot == 0 ? FIELD_HEIGHT : FIELD_HEIGHT / 2.0) - BODY_HALF_H;
    }

    // 상대 진영을 향하는 월드 y 방향. 스킬 '앞쪽'은 임시로 이 방향 고정(미결정).
    public static int forwardY(int slot) {
        return slot == 0 ? -1 : 1;
    }

    // 슬롯 1은 화면을 180도 돌려서 보므로, 화면 방향 → 월드 방향 변환 시 부호가 반대다.
    public static int viewSign(int slot) {
        return slot == 0 ? 1 : -1;
    }

    // 키 입력 행동. 이동 방향은 플레이어 자신의 화면 기준(위 = 상대 진영 쪽).
    // 기본 공격은 키 없이 자동 발사되므로 행동에 없다.
    public enum Action {
        MOVE_UP("위"), MOVE_LEFT("왼쪽"), MOVE_DOWN("아래"), MOVE_RIGHT("오른쪽"),
        SKILL_1("스킬 1"), SKILL_2("스킬 2"), SKILL_3("스킬 3"), ULTIMATE("궁극기");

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

        // 서버 로그용: "위+스킬 1" 형태. 아무것도 안 눌렀으면 "(없음)".
        public static String describe(int mask) {
            List<String> names = new ArrayList<>();
            for (Action a : values()) {
                if (a.isIn(mask)) {
                    names.add(a.label);
                }
            }
            return names.isEmpty() ? "(없음)" : String.join("+", names);
        }
    }

    // 플레이어 능력 칸. 기본 공격·궁극기는 캐릭터 고유, 스킬 1~3은 카드.
    public enum Ability {
        BASIC("기본 공격", null),
        SKILL_1("스킬 1", Action.SKILL_1),
        SKILL_2("스킬 2", Action.SKILL_2),
        SKILL_3("스킬 3", Action.SKILL_3),
        ULTIMATE("궁극기", Action.ULTIMATE);

        public final String label;
        public final Action action; // BASIC은 자동 발사라 null

        Ability(String label, Action action) {
            this.label = label;
            this.action = action;
        }
    }

    public enum EventType { ABILITY_USED, HIT, DEFEATED }

    // 사용자가 미리 골라 둔 캐릭터 1개 + 카드 3장. 서버가 검증한다.
    public record Loadout(String characterId, List<String> cardIds) implements Serializable {
        public Loadout {
            cardIds = List.copyOf(cardIds);
        }
    }

    // abilityIds / cooldown 목록은 Ability 순서.
    // empowered = 노바 궁극기 강화 중. hidden = 류헌 궁극기로 숨은 중(본인 화면에만 오고, 상대 화면에는 아예 안 온다).
    // shield = 남은 보호막(체력보다 먼저 깎임, 페르세포네 궁극기).
    public record PlayerView(int slot, String characterId, float x, float y, float facingX, float facingY,
                             int hp, int maxHp, int shield, List<String> abilityIds,
                             List<Integer> cooldownLeftMs, List<Integer> cooldownTotalMs,
                             boolean empowered, boolean hidden) implements Serializable {
    }

    // 투사체가 아닌 기술의 화면 표시용 상태. 판정은 서버가 하고, 클라이언트는 그리기만 한다.
    public enum EffectKind {
        NOVA_AIM,           // 고정된 조준선 (x, y, size = 피해 반지름)
        NOVA_LASER,         // 격발 레이저 (x, y) → (x2, y2)
        NOVA_BLAST,         // 조준선 중앙 타격 (size = 반지름)
        NOVA_BLAST_EMPOWERED,
        RYUHEON_DAGGER,     // 날아가는 비도 (x, y), 진행 방향 = (x2, y2) - (x, y)
        RYUHEON_STUCK,      // 벽에 박힌 비도 (x, y), 날아가던 방향 = (x2, y2) - (x, y)
        RYUHEON_LINE,       // 붉은 피격선 (x, y) → (x2, y2), size = 폭
        RYUHEON_RETURN,     // 돌아오는 비도: 지금 위치 (x, y), 돌아가는 곳 (x2, y2)
        RYUHEON_HIT,        // 비도 적중 (x, y)
        RYUHEON_SLASH,      // 돌아온 비도의 베기 (x, y), 비도 진행 방향 = (x2, y2) - (x, y)
        RYUHEON_STRIKE,     // 궁극기 타격 (x, y, size = 반지름)
        PERSEPHONE_BEAM,       // 기본 공격 레이저 (x, y) 쏜 자리 → (x2, y2) 벽, size = 폭
        PERSEPHONE_BURST,      // 빔 적중 꽃 이펙트 (x, y) = 맞은 위치
        PERSEPHONE_ROOT,       // 속박된 상대 (x, y) = 상대 위치
        PERSEPHONE_NIGHT,      // 궁극기 밤: 상대 진영 (x, y) ~ (x2, y2) 직사각형, size = 밝아지는 정도 0~1
        PERSEPHONE_THRONE,     // 왕좌에 앉은 페르세포네 (x, y). 주인 캐릭터를 이 그림으로 바꿔 그린다
        PERSEPHONE_SLASH_WARN, // 참격 예고선 (x, y) → (x2, y2), size = 폭
        PERSEPHONE_SLASH,      // 참격 (x, y) → (x2, y2), size = 폭
        PERSEPHONE_FINAL,      // 마지막 큰 참격: 가로 띠 (x, y) → (x2, y2) 중심선, size = 높이
        OSCAR_LASER,           // 레이저 줄기 하나 (x, y) → (x2, y2), size = 폭
        OSCAR_HIT,             // 레이저 적중 (x, y) = 맞은 위치
        OSCAR_FIELD,           // 궁극기 역장: 상대 진영 (x, y) ~ (x2, y2) 직사각형
        OSCAR_FIELD_HIT,       // 역장 지속 피해 (x, y) = 맞은 위치
        NAZAR_TENTACLE_WARN,   // 촉수 예고: 상대 진영 벽 (x, y) → 고정한 위치 (x2, y2), size = 폭
        NAZAR_TENTACLE,        // 촉수 타격: 예고와 같은 모양
        NAZAR_MARK,            // 받는 피해 증가 디버프가 걸린 상대 (x, y) = 상대 위치
        NAZAR_LINK,            // 궁극기 실: 나자르 (x, y) → 상대 (x2, y2). 상대가 숨었으면 나자르 화면에는 보내지 않는다
        // ----- 카드 스킬 (그림 = assets/skills/fx/<카드>_<이름>.png) -----
        CARD_EXPLOSION,        // 파이어볼 폭발 (x, y, size = 반지름)
        CARD_METEOR_WARN,      // 메테오 낙하 예고 (x, y, size = 반지름), progress = 떨어지기까지
        CARD_METEOR,           // 메테오 착탄 (x, y, size = 반지름)
        CARD_BLINK,            // 블링크: 떠난 자리 (x, y) → 나타난 자리 (x2, y2)
        CARD_BARRIER,          // 수호 결계가 걸린 캐릭터 (x, y), progress = 지속 시간 진행도
        SLOWED,                // 이동 속도 감소가 걸린 캐릭터 (x, y) = 위치 (아이스 샤드, 페르세포네 참격, 오스카 역장)
        CARD_HEAL,             // 회복의 빛: 회복한 캐릭터 (x, y), size = 실제로 회복한 양
        CARD_HASTE             // 질풍이 걸린 캐릭터 (x, y), progress = 지속 시간 진행도
    }

    // slot 의 상대 진영(전장 절반) 위·아래 y. 슬롯 0의 상대 진영은 위쪽 절반.
    public static double enemyHalfTop(int slot) {
        return slot == 0 ? 0 : FIELD_HEIGHT / 2.0;
    }

    public static double enemyHalfBottom(int slot) {
        return enemyHalfTop(slot) + FIELD_HEIGHT / 2.0;
    }

    // 류헌 궁극기 9칸(행 × 3 + 열) 중 이펙트가 오래 남아 도는 칸. 나머지는 짧게 번쩍인다.
    public static boolean ryuheonStrikeLingers(int cell) {
        return cell == 1 || cell == 3 || cell == 8;
    }

    // 궁극기 컷신 하나. ageMs = 뜬 지 지난 시간. 목록 순서 = 쓴 순서.
    public record CutinView(int slot, String characterId, int ageMs) implements Serializable {
    }

    // progress: 0(시작) ~ 1(끝).
    public record EffectView(EffectKind kind, int ownerSlot, float x, float y, float x2, float y2, float size,
                             float progress) implements Serializable {
    }

    public record ProjectileView(int ownerSlot, String skillId, float x, float y, float vx, float vy, float radius)
            implements Serializable {
    }

    // timeLeftMs = 남은 경기 시간(멈춘 동안은 줄지 않음). freezeLeftMs > 0 이면 궁극기 정지 중.
    public record Snapshot(long tick, List<PlayerView> players, List<ProjectileView> projectiles,
                           List<EffectView> effects, int timeLeftMs, int freezeLeftMs, List<CutinView> cutins)
            implements Serializable {
        public PlayerView player(int slot) {
            for (PlayerView p : players) {
                if (p.slot() == slot) {
                    return p;
                }
            }
            return null;
        }
    }
}
