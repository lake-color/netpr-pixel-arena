package pixelarena.common;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

// 서버·클라이언트 공용 규칙 상수와 게임 상태 자료형.
// 좌표계: 논리 전장 하나, y는 아래로 증가. 슬롯 0은 아래(남쪽), 슬롯 1은 위(북쪽)에서 시작한다.
public final class Game {
    private Game() {
    }

    public static final String HOST = "127.0.0.1"; // 우선 로컬에서만
    public static final int PORT = 7777;
    public static final int TICK_RATE = 60;        // 120은 테스트 후 결정

    public static final int FIELD_WIDTH = 264;     // 임시값
    public static final int FIELD_HEIGHT = 552;    // 임시값
    public static final int SPAWN_MARGIN = 64;     // 임시값
    public static final boolean ALLOW_DUPLICATE_CARDS = false; // 카드 3장, 같은 카드 중복 금지

    // 캐릭터 판정: 몸통 사각형 24×38. 캐릭터 위치 = 사각형 중심, 발바닥 = 사각형 아래 변.
    public static final int BODY_HALF_W = 12;
    public static final int BODY_HALF_H = 19;

    // 제한 시간 3분. 그때까지 안 끝나면 체력 많은 쪽 승리, 같으면 무승부.
    public static final int MATCH_TIME_MS = 180_000;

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
    public record PlayerView(int slot, String characterId, float x, float y, float facingX, float facingY,
                             int hp, int maxHp, List<String> abilityIds,
                             List<Integer> cooldownLeftMs, List<Integer> cooldownTotalMs) implements Serializable {
    }

    public record ProjectileView(int ownerSlot, String skillId, float x, float y, float vx, float vy, float radius)
            implements Serializable {
    }

    public record Snapshot(long tick, List<PlayerView> players, List<ProjectileView> projectiles)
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
