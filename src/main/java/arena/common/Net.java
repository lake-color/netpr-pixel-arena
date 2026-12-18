package arena.common;

import java.io.Serializable;
import java.util.List;

// 주고받는 메시지 전부(record 하나 = 메시지 하나)
public final class Net {
    private Net() {
    }

    public sealed interface Msg extends Serializable {
    }

    // 고른 캐릭터와 카드 3장
    public record Loadout(String characterId, List<String> cards) implements Serializable {
    }

    public record RoomSummary(int id, String name, String host, int players) implements Serializable {
    }

    public record RoomPlayer(String nickname, String characterId, boolean ready) implements Serializable {
    }

    public record RoomState(int id, String name, List<RoomPlayer> players) implements Serializable {
    }

    public record Hello(String nickname) implements Msg {
    }

    public record QueueJoin(Loadout loadout) implements Msg {
    }

    public record QueueLeave() implements Msg {
    }

    public record RoomListRequest() implements Msg {
    }

    public record RoomCreate(String name, Loadout loadout) implements Msg {
    }

    public record RoomJoin(int id, Loadout loadout) implements Msg {
    }

    public record RoomReady(boolean ready) implements Msg {
    }

    public record RoomLeave() implements Msg {
    }

    public record Input(int keys) implements Msg {
    }

    public record Surrender() implements Msg {
    }

    public record Welcome(String nickname) implements Msg {
    }

    public record Error(String text) implements Msg {
    }

    public record Queued(boolean waiting) implements Msg {
    }

    public record RoomList(List<RoomSummary> rooms) implements Msg {
    }

    // room = null 이면 방에서 나옴
    public record Room(RoomState room) implements Msg {
    }

    public record MatchStart(int slot, List<String> nicknames, List<String> characterIds, String arena, int introMs)
            implements Msg {
    }

    public record State(Game.Snapshot snapshot) implements Msg {
    }

    public record Event(Game.EventType type, int slot, String skillId, float x, float y) implements Msg {
    }

    // winner = -1 이면 무승부
    public record Result(int winner, String reason, List<Integer> hpLeft) implements Msg {
        // slot 쪽에서 본 결과: "win", "lose", "draw" (결과 그림·색 이름에 씀)
        public String outcome(int slot) {
            if (winner < 0) return "draw";
            return winner == slot ? "win" : "lose";
        }
    }
}
