package pixelarena.server;

import static pixelarena.server.ServerLog.log;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import pixelarena.common.Connection;
import pixelarena.common.Game;
import pixelarena.common.GameData;

// 서버 진입점: 접속을 받아 ClientSession 에 넘김
// - ClientSession  : 접속 하나
// - PlayerRegistry : 닉네임·접속자
// - Matchmaker     : 빠른 매칭·방
// - MatchRunner    : 경기 한 판(60Hz)
// - battle/        : 전투 규칙(네트워크 모름)
public final class GameServer implements AutoCloseable {

    // 모든 주소의 Game.PORT 에서 받음(같은 PC·다른 PC 모두)
    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer(Game.PORT, Game.INTRO_MS);
        try {
            server.start();
        } catch (IOException e) {
            log("[오류] 포트 %d을 열 수 없습니다(이미 서버가 켜져 있거나 다른 프로그램이 쓰는 중): %s", Game.PORT, e.getMessage());
            System.exit(1);
            return;
        }
        log("서버 시작: 포트 %d (틱 %dHz) · 종료: Ctrl+C", server.port(), Game.TICK_RATE);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        Thread.currentThread().join();
    }

    private final int requestedPort;
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "game-tick");
        t.setDaemon(true);
        return t;
    });
    // 로비 잠금: PlayerRegistry·Matchmaker 보호(순서: 로비 → MatchRunner)
    private final Object lobbyLock = new Object();
    private final PlayerRegistry players = new PlayerRegistry();
    private final Matchmaker matchmaker;
    private final Set<Connection> connections = ConcurrentHashMap.newKeySet(); // 끌 때 닫을 연결
    private ServerSocket serverSocket;
    private volatile boolean running;

    // 시작 연출 없음(테스트)
    public GameServer(int port) {
        this(port, 0);
    }

    public GameServer(int port, int introMs) {
        this.requestedPort = port;
        this.matchmaker = new Matchmaker(GameData.load(), ticker, players, introMs);
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.bind(new InetSocketAddress(requestedPort)); // 0.0.0.0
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
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {
            // 종료 중
        }
        ticker.shutdownNow();
        connections.forEach(Connection::close);
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                Connection conn = new Connection(socket);
                connections.removeIf(Connection::isClosed); // 끊긴 연결은 정리
                connections.add(conn);
                conn.start(new ClientSession(conn, lobbyLock, players, matchmaker));
                log("[접속] %s", conn.remote());
            } catch (IOException e) {
                if (running) log("[오류] accept 실패: %s", e.getMessage());
            }
        }
    }
}
