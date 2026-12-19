package arena.server;

import arena.common.Connection;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 경기 밖 전부: 닉네임, 빠른 매칭 대기열, 방
// - 밖에서 부르는 receive·disconnect 는 synchronized(받는 스레드가 여럿)
public final class Lobby {
    private static final int MAX_NICKNAME = 12;
    private static final int MAX_ROOM_NAME = 12;

    // 접속한 사람 하나
    static final class Player {
        final Connection conn;
        String nickname;
        Net.Loadout loadout;
        Room room;
        Match match; // 마지막 경기 (끝난 뒤에도 남아 있음, 경기 중인지는 inMatch)
        int slot; // 그 경기에서의 자리

        Player(Connection conn) {
            this.conn = conn;
        }
    }

    private static final class Room {
        final int id;
        final String name;
        final List<Player> players = new ArrayList<>(); // 0 = 방장
        final Set<Player> ready = new HashSet<>(); // 준비한 사람

        Room(int id, String name) {
            this.id = id;
            this.name = name;
        }

        // 방 상태 메시지 (사람·캐릭터·준비)
        Net.RoomState state() {
            List<Net.RoomPlayer> list = new ArrayList<>();
            for (Player p : players) list.add(new Net.RoomPlayer(p.nickname, p.loadout.characterId(), ready.contains(p)));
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

    // 새 접속: 받은 메시지는 receive, 끊기면 disconnect
    public void connect(Connection conn) {
        Player p = new Player(conn);
        conn.start(msg -> receive(p, msg), () -> disconnect(p));
    }

    // 받은 메시지 처리 (닉네임 정하기 전에는 Hello 만)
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
                if (inMatch(p)) p.match.input(p.slot, i.keys());
            }
            case Net.Surrender s -> {
                if (inMatch(p)) p.match.forfeit(p.slot, "기권");
            }
            default -> {
                // 서버가 보내는 메시지는 무시
            }
        }
    }

    // 닉네임 정하기: 필수, 12자까지, 접속 중 중복 불가. 문제 있으면 오류
    private void hello(Player p, String name) {
        String nick = name == null ? "" : name.strip();
        String error = null;
        if (nick.isEmpty()) error = "닉네임을 입력해 주세요.";
        else if (nick.codePointCount(0, nick.length()) > MAX_NICKNAME) error = "닉네임은 " + MAX_NICKNAME + "자까지 쓸 수 있습니다.";
        else if (online.stream().anyMatch(o -> o != p && nick.equals(o.nickname))) error = "이미 접속 중인 닉네임입니다.";
        if (error != null) {
            p.conn.send(new Net.Error(error));
            return;
        }
        if (p.nickname == null) online.add(p);
        p.nickname = nick;
        p.conn.send(new Net.Welcome(nick));
        Server.log("접속 " + nick + " " + p.conn.remote());
    }

    // 놀고 있고(대기열·방·경기 아님) 설정이 맞으면 true, 아니면 오류를 보내고 false
    private boolean check(Player p, Net.Loadout l) {
        String error = data.validate(l);
        if (p.room != null || inMatch(p) || queue.contains(p)) error = "이미 다른 곳에 있습니다.";
        if (error != null) p.conn.send(new Net.Error(error));
        return error == null;
    }

    // 빠른 매칭 대기열에 넣고 두 명이면 경기 시작
    private void joinQueue(Player p, Net.Loadout l) {
        if (!check(p, l)) return;
        p.loadout = l;
        queue.add(p);
        p.conn.send(new Net.Queued(true));
        Server.log("매칭 대기 " + p.nickname);
        if (queue.size() >= 2) start(queue.remove(0), queue.remove(0));
    }

    // 대기열에서 빼기
    private void leaveQueue(Player p) {
        if (queue.remove(p)) p.conn.send(new Net.Queued(false));
    }

    // 방 목록 메시지
    private Net.RoomList roomList() {
        List<Net.RoomSummary> list = new ArrayList<>();
        for (Room r : rooms.values()) list.add(new Net.RoomSummary(r.id, r.name, r.players.get(0).nickname, r.players.size()));
        return new Net.RoomList(list);
    }

    // 방 만들고 들어감
    private void createRoom(Player p, String name, Net.Loadout l) {
        if (!check(p, l)) return;
        String title = name == null || name.isBlank() ? p.nickname + "의 방" : name.strip();
        if (title.codePointCount(0, title.length()) > MAX_ROOM_NAME) title = title.substring(0, title.offsetByCodePoints(0, MAX_ROOM_NAME)); // 12자 넘으면 자름(이모지는 안 쪼갬)
        Room r = new Room(nextRoomId++, title);
        rooms.put(r.id, r);
        enter(p, r, l);
        broadcastRoomList();
        Server.log("방 생성 #" + r.id + " " + title + " (" + p.nickname + ")");
    }

    // 방 들어가기 (빈자리 있을 때)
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

    // 방에 넣고 방 사람들에게 알림
    private void enter(Player p, Room r, Net.Loadout l) {
        p.loadout = l;
        p.room = r;
        r.players.add(p);
        broadcast(r);
    }

    // 준비 켜기·끄기, 둘 다 준비하면 경기 시작
    private void ready(Player p, boolean on) {
        Room r = p.room;
        if (r == null) return;
        if (on) r.ready.add(p);
        else r.ready.remove(p);
        broadcast(r);
        if (r.ready.size() < 2) return;

        // 둘 다 준비: 방 닫고 경기 시작 (방이 끝난 것은 클라이언트가 MatchStart 로 앎)
        rooms.remove(r.id);
        for (Player q : r.players) q.room = null;
        start(r.players.get(0), r.players.get(1));
        broadcastRoomList();
    }

    // 방 나가기, 비면 방 없앰
    private void leaveRoom(Player p) {
        Room r = p.room;
        if (r == null) return;
        r.players.remove(p);
        r.ready.remove(p);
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
            if (!inMatch(o)) o.conn.send(list);
        }
    }

    // 방 사람들에게 방 상태
    private void broadcast(Room r) {
        for (Player q : r.players) q.conn.send(new Net.Room(r.state()));
    }

    // 경기 시작: a 는 아래, b 는 위 자리
    private void start(Player a, Player b) {
        Match m = new Match(data, new Connection[]{a.conn, b.conn}, List.of(a.nickname, b.nickname), List.of(a.loadout, b.loadout));
        a.match = m;
        a.slot = Game.BOTTOM;
        b.match = m;
        b.slot = Game.TOP;
        m.start();
        Server.log("경기 시작 " + a.nickname + " vs " + b.nickname);
    }

    // 경기 중인가 (승패가 정해지면 끝난 것)
    private boolean inMatch(Player p) {
        return p.match != null && !p.match.finished();
    }

    // 끊김: 대기열·방에서 빼고, 경기 중이면 기권 처리
    private synchronized void disconnect(Player p) {
        leaveQueue(p);
        leaveRoom(p);
        if (inMatch(p)) p.match.forfeit(p.slot, "연결 끊김");
        online.remove(p);
        if (p.nickname != null) Server.log("종료 " + p.nickname);
    }
}
