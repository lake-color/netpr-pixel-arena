package arena.server;

import arena.common.Connection;
import arena.common.GameData;
import arena.common.Net;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 경기 밖 전부: 닉네임, 빠른 매칭 대기열, 방
// - 모든 메서드는 synchronized(받는 스레드가 여럿)
public final class Lobby {
    private static final int MAX_NICKNAME = 12;

    // 접속한 사람 하나
    static final class Player {
        final Connection conn;
        String nickname;
        Net.Loadout loadout;
        Room room;
        Match match;

        Player(Connection conn) {
            this.conn = conn;
        }
    }

    private static final class Room {
        final int id;
        final String name;
        final List<Player> players = new ArrayList<>(); // 0 = 방장
        final List<Boolean> ready = new ArrayList<>();

        Room(int id, String name) {
            this.id = id;
            this.name = name;
        }

        Net.RoomState state() {
            List<Net.RoomPlayer> list = new ArrayList<>();
            for (int i = 0; i < players.size(); i++) {
                Player p = players.get(i);
                list.add(new Net.RoomPlayer(p.nickname, p.loadout.characterId(), ready.get(i)));
            }
            return new Net.RoomState(id, name, list);
        }
    }

    private final GameData data;
    private final List<Player> online = new ArrayList<>();
    private final List<Player> queue = new ArrayList<>();
    private final Map<Integer, Room> rooms = new LinkedHashMap<>();
    private int nextRoomId = 1;

    public Lobby(GameData data) {
        this.data = data;
    }

    public void connect(Connection conn) {
        Player p = new Player(conn);
        conn.start(msg -> receive(p, msg), () -> disconnect(p));
    }

    private synchronized void receive(Player p, Net.Msg msg) {
        if (p.nickname == null && !(msg instanceof Net.Hello)) return;
        switch (msg) {
            case Net.Hello h -> hello(p, h.nickname());
            case Net.QueueJoin q -> joinQueue(p, q.loadout());
            case Net.QueueLeave q -> leaveQueue(p);
            case Net.RoomListRequest r -> p.conn.send(roomList());
            case Net.RoomCreate c -> createRoom(p, c.name(), c.loadout());
            case Net.RoomJoin j -> joinRoom(p, j.id(), j.loadout());
            case Net.RoomReady r -> ready(p, r.ready());
            case Net.RoomLeave r -> leaveRoom(p);
            case Net.Input i -> {
                if (p.match != null) p.match.input(p, i.keys());
            }
            case Net.Surrender s -> {
                if (p.match != null) p.match.forfeit(p, "기권");
            }
            default -> {
                // 서버가 보내는 메시지는 무시
            }
        }
    }

    private void hello(Player p, String name) {
        String nick = name == null ? "" : name.strip();
        String error = nicknameError(p, nick);
        if (error != null) {
            p.conn.send(new Net.Error(error));
            return;
        }
        if (p.nickname == null) online.add(p);
        p.nickname = nick;
        p.conn.send(new Net.Welcome(nick));
        Server.log("접속 " + nick + " " + p.conn.remote());
    }

    // 닉네임: 필수, 12자까지, 접속 중 중복 불가. 문제 없으면 null
    private String nicknameError(Player p, String nick) {
        if (nick.isEmpty()) return "닉네임을 입력해 주세요.";
        if (nick.length() > MAX_NICKNAME) return "닉네임은 " + MAX_NICKNAME + "자까지 쓸 수 있습니다.";
        if (online.stream().anyMatch(o -> o != p && nick.equals(o.nickname))) return "이미 접속 중인 닉네임입니다.";
        return null;
    }

    // 놀고 있고(대기열·방·경기 아님) 설정이 맞으면 true, 아니면 오류를 보내고 false
    private boolean check(Player p, Net.Loadout l) {
        String error = data.validate(l);
        if (p.room != null || p.match != null || queue.contains(p)) error = "이미 다른 곳에 있습니다.";
        if (error != null) p.conn.send(new Net.Error(error));
        return error == null;
    }

    // ----- 빠른 매칭: 먼저 온 둘을 묶음 -----

    private void joinQueue(Player p, Net.Loadout l) {
        if (!check(p, l)) return;
        p.loadout = l;
        queue.add(p);
        p.conn.send(new Net.Queued(true));
        Server.log("매칭 대기 " + p.nickname);
        if (queue.size() >= 2) start(queue.remove(0), queue.remove(0));
    }

    private void leaveQueue(Player p) {
        if (queue.remove(p)) p.conn.send(new Net.Queued(false));
    }

    // ----- 방: 정원 2, 둘 다 준비하면 시작, 방장이 나가면 남은 사람이 방장 -----

    private Net.RoomList roomList() {
        List<Net.RoomSummary> list = new ArrayList<>();
        for (Room r : rooms.values()) list.add(new Net.RoomSummary(r.id, r.name, r.players.get(0).nickname, r.players.size()));
        return new Net.RoomList(list);
    }

    private void createRoom(Player p, String name, Net.Loadout l) {
        if (!check(p, l)) return;
        String title = name == null || name.isBlank() ? p.nickname + "의 방" : name.strip();
        Room r = new Room(nextRoomId++, title);
        rooms.put(r.id, r);
        enter(p, r, l);
        broadcastRoomList();
        Server.log("방 생성 #" + r.id + " " + title + " (" + p.nickname + ")");
    }

    private void joinRoom(Player p, int id, Net.Loadout l) {
        Room r = rooms.get(id);
        if (r == null || r.players.size() >= 2) {
            p.conn.send(new Net.Error("들어갈 수 없는 방입니다."));
            return;
        }
        if (!check(p, l)) return;
        enter(p, r, l);
        broadcastRoomList();
    }

    private void enter(Player p, Room r, Net.Loadout l) {
        p.loadout = l;
        p.room = r;
        r.players.add(p);
        r.ready.add(false);
        broadcast(r);
    }

    private void ready(Player p, boolean on) {
        Room r = p.room;
        if (r == null) return;
        r.ready.set(r.players.indexOf(p), on);
        broadcast(r);
        if (r.players.size() < 2 || r.ready.contains(false)) return;
        rooms.remove(r.id);
        for (Player q : r.players) {
            q.room = null;
            q.conn.send(new Net.Room(null));
        }
        start(r.players.get(0), r.players.get(1));
        broadcastRoomList();
    }

    private void leaveRoom(Player p) {
        Room r = p.room;
        if (r == null) return;
        int i = r.players.indexOf(p);
        r.players.remove(i);
        r.ready.remove(i);
        p.room = null;
        p.conn.send(new Net.Room(null));
        if (r.players.isEmpty()) rooms.remove(r.id);
        else broadcast(r);
        broadcastRoomList();
    }

    // 방이 생기거나 사람 수가 바뀌면 경기 밖 모두에게 목록 다시
    private void broadcastRoomList() {
        Net.RoomList list = roomList();
        for (Player o : online) {
            if (o.match == null) o.conn.send(list);
        }
    }

    private void broadcast(Room r) {
        for (Player q : r.players) q.conn.send(new Net.Room(r.state()));
    }

    // ----- 경기 -----

    private void start(Player a, Player b) {
        queue.remove(a);
        queue.remove(b);
        new Match(data, a, b, this::finished).start();
        Server.log("경기 시작 " + a.nickname + " vs " + b.nickname);
    }

    private synchronized void finished(Player a, Player b) {
        a.match = null;
        b.match = null;
    }

    private synchronized void disconnect(Player p) {
        leaveQueue(p);
        leaveRoom(p);
        if (p.match != null) p.match.forfeit(p, "연결 끊김");
        online.remove(p);
        if (p.nickname != null) Server.log("종료 " + p.nickname);
    }
}
