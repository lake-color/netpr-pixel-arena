package arena.common;

import java.io.Serializable;
import java.util.List;

// 게임 규칙 상수와 화면에 보낼 상태 자료형
// - 좌표는 월드 기준(슬롯 0 = 아래), 그릴 때 viewX/viewY 로 내 쪽이 아래가 되게 뒤집음
public final class Game {
    private Game() {
    }

    public static final String HOST = "127.0.0.1";
    public static final int PORT = 7777;
    public static final int TICK_RATE = 60;
    public static final int MATCH_MS = 180_000;
    public static final int INTRO_MS = 7500; // 매칭 완료 1.5초 + 컷인 2초 + READY·3·2·1
    public static final int ULT_FREEZE_MS = 2000;
    public static final int CARD_SLOTS = 3; // 덱 카드 수(스킬 1·2·3)
    public static final int FIELD_W = 264;
    public static final int FIELD_H = 552;
    public static final int BODY_HALF_W = 12; // 판정 몸통 24×38
    public static final int BODY_HALF_H = 19;
    public static final int SPAWN_MARGIN = 64;
    public static final List<String> ARENAS = List.of("temple", "astral_sanctum", "frost_citadel", "lava_fortress", "moss_ruins");
    public static final double MOVE_SPEED_SCALE = 1.5;

    // 누르는 키(비트 하나씩)
    public enum Action {
        UP, DOWN, LEFT, RIGHT, CARD_1, CARD_2, CARD_3, ULTIMATE;

        public static final List<Action> CARDS = List.of(CARD_1, CARD_2, CARD_3);

        public int bit() {
            return 1 << ordinal();
        }

        public boolean in(int keys) {
            return (keys & bit()) != 0;
        }
    }

    public enum EventType {
        SKILL_USED, HIT, DEFEATED
    }

    // 류헌 궁극기 9칸(행×3+열) 중 오래 남는 칸(수리검)
    public static boolean ryuheonStrikeLingers(int cell) {
        return cell == 1 || cell == 3 || cell == 8;
    }

    // 화면 쪽에서 1 = 앞(상대 쪽), 슬롯 1은 월드에서 반대
    public static int sign(int slot) {
        return slot == 0 ? 1 : -1;
    }

    public static double viewX(int me, double x) {
        return me == 0 ? x : FIELD_W - x;
    }

    public static double viewY(int me, double y) {
        return me == 0 ? y : FIELD_H - y;
    }

    // ----- 매 틱 화면 상태 -----

    public record PlayerView(int slot, String characterId, float x, float y, int hp, int maxHp, int shield,
                             List<String> skills, List<Integer> cooldownLeft, List<Integer> cooldownTotal,
                             boolean empowered, boolean hidden) implements Serializable {
    }

    public record ProjectileView(int owner, String skillId, float x, float y, float vx, float vy)
            implements Serializable {
    }

    // kind 의 주인 캐릭터는 EffectKind.owner, progress = 0 → 1
    public record EffectView(EffectKind kind, int owner, float x, float y, float x2, float y2, float size,
                             float progress) implements Serializable {
    }

    public record CutinView(int slot, String characterId, int ageMs) implements Serializable {
    }

    public record Snapshot(int timeLeftMs, int freezeLeftMs, List<PlayerView> players,
                           List<ProjectileView> projectiles, List<EffectView> effects, List<CutinView> cutins)
            implements Serializable {
        public PlayerView player(int slot) {
            for (PlayerView p : players) {
                if (p.slot() == slot) return p;
            }
            return null;
        }
    }
}
