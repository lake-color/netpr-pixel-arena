package pixelarena.server;

import java.io.Console;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import pixelarena.common.Game;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;
import pixelarena.common.Net.Connection;
import pixelarena.common.Net.Msg;

// 게임 서버. 터미널 하나에서 실행한다.
// 접속·닉네임·빠른 매칭·방을 관리하고, 경기가 잡히면 Match를 만들어 60Hz로 돌린다.
// 로비 상태는 이 객체의 잠금으로 보호한다. (잠금 순서: 서버 → Match)
public final class GameServer implements AutoCloseable {

    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer(Game.PORT);
        server.start();
        log("서버 시작: %s:%d (틱 %dHz) · 종료: Ctrl+C", Game.HOST, server.port(), Game.TICK_RATE);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        Thread.currentThread().join();
    }

    // ===== 로그: 시각과 함께 터미널 인코딩에 맞춰 출력 =====

    private static final PrintStream OUT = new PrintStream(
            new FileOutputStream(FileDescriptor.out), true, terminalCharset());
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private static Charset terminalCharset() {
        Console console = System.console();
        if (console != null) {
            return console.charset();
        }
        String enc = System.getProperty("stdout.encoding");
        return enc != null ? Charset.forName(enc) : Charset.defaultCharset();
    }

    static void log(String format, Object... args) {
        String line = "[" + LocalTime.now().format(TIME) + "] " + String.format(format, args);
        synchronized (OUT) {
            OUT.println(line);
        }
    }

    // ===== 접속한 클라이언트 / 방 =====

    final class Client implements Connection.Listener {
        final Connection conn;
        String nickname;          // Hello 전에는 null
        boolean queued;
        Room room;
        Loadout loadout;
        boolean ready;
        volatile Match match;     // 경기 중이면 not null. Match가 끝날 때 직접 비운다.
        volatile int slot;

        Client(Connection conn) {
            this.conn = conn;
        }

        String name() {
            return nickname != null ? nickname : conn.remote();
        }

        @Override
        public void onMessage(Connection c, Msg msg) {
            handle(this, msg);
        }

        @Override
        public void onClosed(Connection c) {
            disconnected(this);
        }
    }

    private static final class Room {
        final int id;
        final String name;
        Client host;
        Client guest;

        Room(int id, String name, Client host) {
            this.id = id;
            this.name = name;
            this.host = host;
        }
    }

    private final int requestedPort;
    private final GameData data = GameData.load();
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "game-tick");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, Client> clients = new LinkedHashMap<>(); // 닉네임 → 클라이언트
    private final List<Client> queue = new ArrayList<>();
    private final Map<Integer, Room> rooms = new LinkedHashMap<>();
    private int nextRoomId = 1;
    private int nextMatchId = 1;
    private ServerSocket serverSocket;
    private volatile boolean running;

    public GameServer(int port) {
        this.requestedPort = port;
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.bind(new InetSocketAddress(Game.HOST, requestedPort));
        running = true;
        Thread acceptor = new Thread(this::acceptLoop, "accept");
        acceptor.setDaemon(true);
        acceptor.start();
    }

    public int port() {
        return serverSocket.getLocalPort();
    }

    @Override
    public void close() {
        running = false;
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
            // 종료 중
        }
        ticker.shutdownNow();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                Connection conn = new Connection(socket);
                conn.start(new Client(conn));
                log("[접속] %s", conn.remote());
            } catch (IOException e) {
                if (running) {
                    log("[오류] accept 실패: %s", e.getMessage());
                }
            }
        }
    }

    // ===== 메시지 처리 =====

    private void handle(Client c, Msg msg) {
        // 경기 중 메시지는 로비 잠금 없이 해당 경기로 바로 보낸다.
        if (msg instanceof Net.Input in) {
            Match m = c.match;
            if (m != null) {
                m.input(c.slot, in.mask());
            }
            return;
        }
        if (msg instanceof Net.Surrender) {
            Match m = c.match;
            if (m != null) {
                m.surrender(c.slot);
            }
            return;
        }
        synchronized (this) {
            if (msg instanceof Net.Hello hello) {
                hello(c, hello.nickname());
                return;
            }
            if (c.nickname == null) {
                c.conn.send(new Net.Error("먼저 닉네임을 설정하세요."));
                return;
            }
            switch (msg) {
                case Net.QueueJoin m -> queueJoin(c, m.loadout());
                case Net.QueueLeave m -> {
                    if (queue.remove(c)) {
                        c.queued = false;
                        log("[매칭] %s 대기 취소 (대기 %d명)", c.nickname, queue.size());
                    }
                    c.conn.send(new Net.QueueState(false));
                }
                case Net.RoomListRequest m -> c.conn.send(roomList());
                case Net.RoomCreate m -> roomCreate(c, m.name(), m.loadout());
                case Net.RoomJoin m -> roomJoin(c, m.roomId(), m.loadout());
                case Net.RoomLeave m -> roomLeave(c);
                case Net.RoomReady m -> roomReady(c, m.ready());
                default -> c.conn.send(new Net.Error("처리할 수 없는 요청입니다."));
            }
        }
    }

    private void hello(Client c, String raw) {
        String nick = raw == null ? "" : raw.strip();
        String error = null;
        if (c.nickname != null) {
            error = "이미 닉네임을 설정했습니다.";
        } else if (nick.isEmpty() || nick.length() > 12) {
            error = "닉네임은 1~12자로 입력하세요.";
        } else if (nick.chars().anyMatch(Character::isISOControl)) {
            error = "닉네임에 사용할 수 없는 문자가 있습니다.";
        } else if (clients.containsKey(nick)) {
            error = "이미 사용 중인 닉네임입니다.";
        }
        if (error != null) {
            log("[닉네임 거부] %s: \"%s\" (%s)", c.conn.remote(), nick, error);
            c.conn.send(new Net.Error(error));
            return;
        }
        c.nickname = nick;
        clients.put(nick, c);
        log("[입장] %s (%s) · 접속 %d명", nick, c.conn.remote(), clients.size());
        c.conn.send(new Net.Welcome(nick));
        c.conn.send(roomList());
    }

    // 매칭 대기·방·경기 중이 아니면 null, 아니면 오류 문장.
    private String busy(Client c) {
        if (c.match != null) {
            return "경기 중입니다.";
        }
        if (c.queued) {
            return "빠른 매칭 대기 중입니다. 먼저 취소하세요.";
        }
        if (c.room != null) {
            return "이미 방에 있습니다. 먼저 나가세요.";
        }
        return null;
    }

    private boolean checkLoadout(Client c, Loadout loadout) {
        String error = data.validate(loadout);
        if (error != null) {
            c.conn.send(new Net.Error(error));
            return false;
        }
        c.loadout = loadout;
        return true;
    }

    private void queueJoin(Client c, Loadout loadout) {
        String busy = busy(c);
        if (busy != null) {
            c.conn.send(new Net.Error(busy));
            return;
        }
        if (!checkLoadout(c, loadout)) {
            return;
        }
        c.queued = true;
        queue.add(c);
        c.conn.send(new Net.QueueState(true));
        log("[매칭] %s 대기 시작 (대기 %d명)", c.nickname, queue.size());
        if (queue.size() >= 2) {
            Client a = queue.remove(0);
            Client b = queue.remove(0);
            startMatch(a, b);
        }
    }

    private void roomCreate(Client c, String name, Loadout loadout) {
        String busy = busy(c);
        if (busy != null) {
            c.conn.send(new Net.Error(busy));
            return;
        }
        if (!checkLoadout(c, loadout)) {
            return;
        }
        String roomName = name == null || name.isBlank() ? c.nickname + "의 방" : name.strip();
        if (roomName.length() > 20) {
            roomName = roomName.substring(0, 20);
        }
        Room room = new Room(nextRoomId++, roomName, c);
        rooms.put(room.id, room);
        c.room = room;
        c.ready = false;
        log("[방] %s 방 생성 #%d \"%s\"", c.nickname, room.id, room.name);
        sendRoomState(room);
        broadcastRoomList();
    }

    private void roomJoin(Client c, int roomId, Loadout loadout) {
        String busy = busy(c);
        if (busy != null) {
            c.conn.send(new Net.Error(busy));
            return;
        }
        Room room = rooms.get(roomId);
        if (room == null) {
            c.conn.send(new Net.Error("방이 없습니다."));
            c.conn.send(roomList());
            return;
        }
        if (room.guest != null) {
            c.conn.send(new Net.Error("방이 가득 찼습니다."));
            return;
        }
        if (!checkLoadout(c, loadout)) {
            return;
        }
        room.guest = c;
        c.room = room;
        c.ready = false;
        room.host.ready = false;
        log("[방] %s 입장 #%d \"%s\"", c.nickname, room.id, room.name);
        sendRoomState(room);
        broadcastRoomList();
    }

    private void roomLeave(Client c) {
        Room room = c.room;
        if (room == null) {
            c.conn.send(new Net.RoomState(-1, "", List.of()));
            return;
        }
        c.room = null;
        c.ready = false;
        if (room.host == c) {
            room.host = room.guest; // 방장이 나가면 남은 사람이 방장
        }
        room.guest = null;
        log("[방] %s 퇴장 #%d", c.nickname, room.id);
        if (room.host == null) {
            rooms.remove(room.id);
            log("[방] #%d 삭제", room.id);
        } else {
            room.host.ready = false;
            sendRoomState(room);
        }
        c.conn.send(new Net.RoomState(-1, "", List.of()));
        broadcastRoomList();
    }

    private void roomReady(Client c, boolean ready) {
        Room room = c.room;
        if (room == null) {
            c.conn.send(new Net.Error("방에 있지 않습니다."));
            return;
        }
        c.ready = ready;
        sendRoomState(room);
        if (room.guest != null && room.host.ready && room.guest.ready) {
            rooms.remove(room.id);
            room.host.room = null;
            room.guest.room = null;
            broadcastRoomList();
            startMatch(room.host, room.guest);
        }
    }

    private void startMatch(Client a, Client b) {
        for (Client c : List.of(a, b)) {
            c.queued = false;
            c.ready = false;
            c.room = null;
            c.conn.send(new Net.QueueState(false));
            c.conn.send(new Net.RoomState(-1, "", List.of()));
        }
        Match match = new Match(nextMatchId++, data, ticker, a, b);
        a.slot = 0;
        b.slot = 1;
        a.match = match;
        b.match = match;
        match.start();
    }

    private void disconnected(Client c) {
        synchronized (this) {
            if (c.nickname != null) {
                clients.remove(c.nickname);
            }
            if (queue.remove(c)) {
                c.queued = false;
            }
            if (c.room != null) {
                roomLeave(c);
            }
            log("[퇴장] %s · 접속 %d명", c.name(), clients.size());
        }
        Match m = c.match;
        if (m != null) {
            m.leave(c.slot);
        }
    }

    private void sendRoomState(Room room) {
        List<Net.RoomMember> members = new ArrayList<>();
        for (Client c : new Client[]{room.host, room.guest}) {
            if (c != null) {
                members.add(new Net.RoomMember(c.nickname, c.loadout.characterId(), c.ready));
            }
        }
        Net.RoomState state = new Net.RoomState(room.id, room.name, members);
        room.host.conn.send(state);
        if (room.guest != null) {
            room.guest.conn.send(state);
        }
    }

    private Net.RoomList roomList() {
        List<Net.RoomInfo> list = new ArrayList<>();
        for (Room r : rooms.values()) {
            list.add(new Net.RoomInfo(r.id, r.name, r.host.nickname, r.guest == null ? 1 : 2));
        }
        return new Net.RoomList(list);
    }

    private void broadcastRoomList() {
        Net.RoomList list = roomList();
        for (Client c : clients.values()) {
            if (c.match == null) {
                c.conn.send(list);
            }
        }
    }
}
