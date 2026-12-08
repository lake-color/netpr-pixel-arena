package pixelarena.server;

import static pixelarena.server.ServerLog.log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import pixelarena.common.Game;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 경기 상대 잡기: 빠른 매칭 대기열과 방. 두 명이 모이면 MatchRunner을 시작한다.
// 스레드 안전하지 않다. 로비 잠금(GameServer.lobbyLock) 안에서만 호출한다. (잠금 순서: 로비 → MatchRunner)
final class Matchmaker {

    private static final class Room {
        final int id;
        final String name;
        ClientSession host;
        ClientSession guest;
        boolean hostReady;
        boolean guestReady;
        String arena = Game.RANDOM_ARENA; // 방장이 고른 전장

        Room(int id, String name, ClientSession host) {
            this.id = id;
            this.name = name;
            this.host = host;
        }

        boolean ready(ClientSession c) {
            return c == host ? hostReady : guestReady;
        }

        void setReady(ClientSession c, boolean ready) {
            if (c == host) {
                hostReady = ready;
            } else {
                guestReady = ready;
            }
        }
    }

    private final GameData data;
    private final ScheduledExecutorService ticker;
    private final PlayerRegistry players;
    private final List<ClientSession> queue = new ArrayList<>();
    private final Map<Integer, Room> rooms = new LinkedHashMap<>();
    private final Map<ClientSession, Room> roomOf = new HashMap<>();
    private int nextRoomId = 1;
    private int nextMatchId = 1;

    private final int introMs;

    Matchmaker(GameData data, ScheduledExecutorService ticker, PlayerRegistry players, int introMs) {
        this.introMs = introMs;
        this.data = data;
        this.ticker = ticker;
        this.players = players;
    }

    // 매칭 대기·방·경기 중이 아니면 null, 아니면 오류 문장.
    private String busy(ClientSession c) {
        if (c.match() != null) {
            return "경기 중입니다.";
        }
        if (queue.contains(c)) {
            return "빠른 매칭 대기 중입니다. 먼저 취소하세요.";
        }
        if (roomOf.containsKey(c)) {
            return "이미 방에 있습니다. 먼저 나가세요.";
        }
        return null;
    }

    private boolean checkLoadout(ClientSession c, Loadout loadout) {
        String error = data.validate(loadout);
        if (error != null) {
            c.send(new Net.Error(error));
            return false;
        }
        c.setLoadout(loadout);
        return true;
    }

    // ===== 빠른 매칭 =====

    void queueJoin(ClientSession c, Loadout loadout) {
        String busy = busy(c);
        if (busy != null) {
            c.send(new Net.Error(busy));
            return;
        }
        if (!checkLoadout(c, loadout)) {
            return;
        }
        queue.add(c);
        c.send(new Net.QueueState(true));
        log("[매칭] %s 대기 시작 (대기 %d명)", c.nickname(), queue.size());
        if (queue.size() >= 2) {
            ClientSession a = queue.remove(0);
            ClientSession b = queue.remove(0);
            startMatch(a, b, Game.RANDOM_ARENA);
        }
    }

    void queueLeave(ClientSession c) {
        if (queue.remove(c)) {
            log("[매칭] %s 대기 취소 (대기 %d명)", c.nickname(), queue.size());
        }
        c.send(new Net.QueueState(false));
    }

    // ===== 방 =====

    void roomCreate(ClientSession c, String name, Loadout loadout) {
        String busy = busy(c);
        if (busy != null) {
            c.send(new Net.Error(busy));
            return;
        }
        if (!checkLoadout(c, loadout)) {
            return;
        }
        String roomName = name == null || name.isBlank() ? c.nickname() + "의 방" : name.strip();
        if (roomName.length() > 20) {
            roomName = roomName.substring(0, 20);
        }
        Room room = new Room(nextRoomId++, roomName, c);
        rooms.put(room.id, room);
        roomOf.put(c, room);
        log("[방] %s 방 생성 #%d \"%s\"", c.nickname(), room.id, room.name);
        sendRoomState(room);
        broadcastRoomList();
    }

    void roomJoin(ClientSession c, int roomId, Loadout loadout) {
        String busy = busy(c);
        if (busy != null) {
            c.send(new Net.Error(busy));
            return;
        }
        Room room = rooms.get(roomId);
        if (room == null) {
            c.send(new Net.Error("방이 없습니다."));
            c.send(roomList());
            return;
        }
        if (room.guest != null) {
            c.send(new Net.Error("방이 가득 찼습니다."));
            return;
        }
        if (!checkLoadout(c, loadout)) {
            return;
        }
        room.guest = c;
        roomOf.put(c, room);
        room.guestReady = false;
        room.hostReady = false;
        log("[방] %s 입장 #%d \"%s\"", c.nickname(), room.id, room.name);
        sendRoomState(room);
        broadcastRoomList();
    }

    void roomLeave(ClientSession c) {
        Room room = roomOf.remove(c);
        if (room == null) {
            c.send(Net.RoomState.NONE);
            return;
        }
        if (room.host == c) {
            room.host = room.guest; // 방장이 나가면 남은 사람이 방장
        }
        room.guest = null;
        room.hostReady = false;
        room.guestReady = false;
        log("[방] %s 퇴장 #%d", c.nickname(), room.id);
        if (room.host == null) {
            rooms.remove(room.id);
            log("[방] #%d 삭제", room.id);
        } else {
            sendRoomState(room);
        }
        c.send(Net.RoomState.NONE);
        broadcastRoomList();
    }

    void roomReady(ClientSession c, boolean ready) {
        Room room = roomOf.get(c);
        if (room == null) {
            c.send(new Net.Error("방에 있지 않습니다."));
            return;
        }
        room.setReady(c, ready);
        sendRoomState(room);
        if (room.guest != null && room.hostReady && room.guestReady) {
            rooms.remove(room.id);
            roomOf.remove(room.host);
            roomOf.remove(room.guest);
            broadcastRoomList();
            startMatch(room.host, room.guest, room.arena);
        }
    }

    // 방장이 전장을 고른다. 바꾸면 두 사람 모두 준비가 풀린다(바뀐 전장을 보고 다시 준비).
    void roomArena(ClientSession c, String arena) {
        Room room = roomOf.get(c);
        if (room == null || room.host != c) {
            c.send(new Net.Error("방장만 전장을 고를 수 있습니다."));
            return;
        }
        if (!Game.RANDOM_ARENA.equals(arena) && Game.arena(arena) == null) {
            c.send(new Net.Error("없는 전장입니다."));
            return;
        }
        if (!arena.equals(room.arena)) {
            room.arena = arena;
            room.hostReady = false;
            room.guestReady = false;
            log("[방] #%d 전장: %s", room.id, arenaName(arena));
        }
        sendRoomState(room);
    }

    private static String arenaName(String arena) {
        Game.Arena a = Game.arena(arena);
        return a == null ? "무작위" : a.name();
    }

    // 접속이 끊긴 사람을 대기열과 방에서 뺀다.
    void leave(ClientSession c) {
        queue.remove(c);
        if (roomOf.containsKey(c)) {
            roomLeave(c);
        }
    }

    // arena 가 무작위면 여기서 하나를 고른다.
    private void startMatch(ClientSession a, ClientSession b, String arena) {
        if (Game.arena(arena) == null) {
            arena = Game.ARENAS.get(ThreadLocalRandom.current().nextInt(Game.ARENAS.size())).id();
        }
        for (ClientSession c : List.of(a, b)) {
            queue.remove(c);
            roomOf.remove(c);
            c.send(new Net.QueueState(false));
            c.send(Net.RoomState.NONE);
        }
        MatchRunner.begin(nextMatchId++, data, ticker, a, b, arena, introMs);
    }

    // ===== 방 목록 / 방 상태 전송 =====

    private void sendRoomState(Room room) {
        List<Net.RoomMember> members = new ArrayList<>();
        for (ClientSession c : new ClientSession[]{room.host, room.guest}) {
            if (c != null) {
                members.add(new Net.RoomMember(c.nickname(), c.loadout().characterId(), room.ready(c)));
            }
        }
        Net.RoomState state = new Net.RoomState(room.id, room.name, members, room.arena);
        room.host.send(state);
        if (room.guest != null) {
            room.guest.send(state);
        }
    }

    Net.RoomList roomList() {
        List<Net.RoomInfo> list = new ArrayList<>();
        for (Room r : rooms.values()) {
            list.add(new Net.RoomInfo(r.id, r.name, r.host.nickname(), r.guest == null ? 1 : 2));
        }
        return new Net.RoomList(list);
    }

    private void broadcastRoomList() {
        Net.RoomList list = roomList();
        for (ClientSession c : players.sessions()) {
            if (c.match() == null) {
                c.send(list);
            }
        }
    }
}
