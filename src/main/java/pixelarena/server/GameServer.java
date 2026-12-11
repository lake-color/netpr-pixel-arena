package pixelarena.server;

import static pixelarena.server.ServerLog.log;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import pixelarena.common.Game;
import pixelarena.common.GameData;
import pixelarena.common.Net.Connection;

// 게임 서버 진입점. 접속을 받아 ClientSession 에 넘긴다.
//   ClientSession  접속 하나        PlayerRegistry  닉네임·접속자 목록
//   Matchmaker     빠른 매칭·방     MatchRunner     경기 한 판을 60Hz로 돌림
//   battle/        전투 규칙(네트워크를 모른다)
public final class GameServer implements AutoCloseable {

    // 실행 인자: [포트] [--local]. 기본은 모든 네트워크(같은 공유기·LAN의 다른 PC도 접속), --local 이면 이 PC만.
    public static void main(String[] args) throws Exception {
        int port = Game.PORT;
        String bind = ANY;
        for (String a : args) {
            if (a.equals("--local")) {
                bind = Game.HOST;
            } else {
                try {
                    port = Integer.parseInt(a);
                } catch (NumberFormatException e) {
                    log("[오류] 알 수 없는 인자: %s (사용법: 포트 [--local])", a);
                    return;
                }
            }
        }
        GameServer server = new GameServer(bind, port, Game.INTRO_MS);
        try {
            server.start();
        } catch (IOException e) {
            log("[오류] 포트 %d 를 열 수 없습니다(이미 서버가 켜져 있거나 다른 프로그램이 쓰는 중): %s", port, e.getMessage());
            System.exit(1);
            return;
        }
        log("서버 시작: 포트 %d (틱 %dHz) · 종료: Ctrl+C", server.port(), Game.TICK_RATE);
        if (bind.equals(ANY)) {
            for (String ip : lanAddresses()) {
                log("  다른 PC에서 접속할 주소: %s%s", ip, server.port() == Game.PORT ? "" : ":" + server.port());
            }
        }
        log("  이 PC에서 접속할 주소: %s", Game.HOST);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        Thread.currentThread().join();
    }

    private static final String ANY = "0.0.0.0";
    private final String bindHost;
    private final int requestedPort;
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "game-tick");
        t.setDaemon(true);
        return t;
    });
    // 로비 잠금: PlayerRegistry·Matchmaker 상태를 함께 보호한다. (잠금 순서: 로비 → MatchRunner)
    private final Object lobbyLock = new Object();
    private final PlayerRegistry players = new PlayerRegistry();
    private final Matchmaker matchmaker;
    private ServerSocket serverSocket;
    private volatile boolean running;

    // 이 PC에서만 접속, 시작 연출 없음(테스트용).
    public GameServer(int port) {
        this(Game.HOST, port, 0);
    }

    public GameServer(String bindHost, int port, int introMs) {
        this.bindHost = bindHost;
        this.requestedPort = port;
        this.matchmaker = new Matchmaker(GameData.load(), ticker, players, introMs);
    }

    // 켜져 있는 네트워크의 IPv4 주소(루프백 제외). 서버를 켠 사람이 친구에게 알려 줄 주소.
    static List<String> lanAddresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) {
                    continue;
                }
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress()) {
                        out.add(a.getHostAddress());
                    }
                }
            }
        } catch (IOException ignored) {
            // 주소를 못 읽으면 안내만 생략
        }
        return out;
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.bind(new InetSocketAddress(bindHost, requestedPort));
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
