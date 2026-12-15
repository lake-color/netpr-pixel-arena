package pixelarena.common;

import java.io.Serializable;
import java.util.List;
import pixelarena.common.Game.EventType;
import pixelarena.common.Game.Loadout;
import pixelarena.common.Game.Snapshot;

// 클라이언트-서버 메시지
// - 모두 record, Msg 하나로 묶음(sealed)
// - 보내고 받는 방법은 Connection
public final class Net {
    private Net() {
    }

    public sealed interface Msg extends Serializable {
    }

    // ===== 클라이언트 → 서버 =====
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

    public record RoomJoin(int roomId, Loadout loadout) implements Msg {
    }

    public record RoomLeave() implements Msg {
    }

    public record RoomReady(boolean ready) implements Msg {
    }

    // 방장만: 전장 고르기. arena = Game.ARENAS 의 id 또는 Game.RANDOM_ARENA.
    public record RoomArena(String arena) implements Msg {
    }

    // 누르고 있는 Game.Action 비트 마스크. 누가 보냈는지는 서버가 연결로 판단한다.
    public record Input(int mask) implements Msg {
    }

    public record Surrender() implements Msg {
    }

    // ===== 서버 → 클라이언트 =====
    public record Welcome(String nickname) implements Msg {
    }

    public record Error(String text) implements Msg {
    }

    public record QueueState(boolean queued) implements Msg {
    }

    public record RoomInfo(int id, String name, String host, int players) implements Serializable {
    }

    public record RoomList(List<RoomInfo> rooms) implements Msg {
    }

    public record RoomMember(String nickname, String characterId, boolean ready) implements Serializable {
    }

    // id < 0 이면 방에 없음. arena = 방장이 고른 전장 id 또는 Game.RANDOM_ARENA.
    public record RoomState(int id, String name, List<RoomMember> members, String arena) implements Msg {
        public static final RoomState NONE = new RoomState(-1, "", List.of(), Game.RANDOM_ARENA);
    }

    // nicknames[slot] 순서. arena = 이 경기의 전장 id(무작위는 서버가 이미 정함).
    // characterIds[slot] = 두 사람의 캐릭터(시작 연출용). introMs = 경기가 실제로 움직이기 시작할 때까지(VS·카운트다운).
    public record MatchStart(int matchId, int slot, List<String> nicknames, String arena, List<String> characterIds,
                             int introMs) implements Msg {
    }

    public record State(Snapshot snapshot) implements Msg {
    }

    public record Event(EventType type, int slot, String abilityId, float x, float y) implements Msg {
    }

    // winnerSlot -1 = 무승부. hpLeft[slot] = 끝났을 때 남은 체력.
    // reason 은 두 사람에게 똑같이 가므로 '나/상대' 관점 없이 쓴다.
    public record Result(int winnerSlot, String reason, List<Integer> hpLeft) implements Msg {
    }
}
