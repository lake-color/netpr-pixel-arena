package pixelarena.server;

import static pixelarena.server.ServerLog.log;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import pixelarena.common.Game;
import pixelarena.common.GameData;
import pixelarena.common.Net.Connection;
import pixelarena.server.net.ClientSession;

// 게임 서버 진입점. 터미널 하나에서 실행한다.
// 서버에 하나씩 있는 객체(접속자 목록·매칭·틱 스레드)를 만들어 연결하고, 접속을 받아 ClientSession에 넘긴다.
//   PlayerRegistry  닉네임·접속자      Matchmaker  빠른 매칭·방
//   net/            클라이언트와 메시지를 주고받는 쪽: 접속 하나(ClientSession), 경기 한 판 돌리기(MatchRunner)
//   battle/         전투 규칙(네트워크를 모른다)
public final class GameServer implements AutoCloseable {

    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer(Game.PORT);
        server.start();
        log("서버 시작: %s:%d (틱 %dHz) · 종료: Ctrl+C", Game.HOST, server.port(), Game.TICK_RATE);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        Thread.currentThread().join();
    }

    private final int requestedPort;
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "game-tick");
        t.setDaemon(true);
        return t;
    });
    // 로비 잠금: PlayerRegistry·Matchmaker 상태를 함께 보호한다. (잠금 순서: 로비 → MatchRunner)
    private final Object lobbyLock = new Object();
    private final PlayerRegistry players = new PlayerRegistry();
    private final Matchmaker matchmaker = new Matchmaker(GameData.load(), ticker, players);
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
                conn.start(new ClientSession(conn, lobbyLock, players, matchmaker));
                log("[접속] %s", conn.remote());
            } catch (IOException e) {
                if (running) {
                    log("[오류] accept 실패: %s", e.getMessage());
                }
            }
        }
    }
}
