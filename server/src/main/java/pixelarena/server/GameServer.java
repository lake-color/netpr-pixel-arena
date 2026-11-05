package pixelarena.server;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import pixelarena.shared.data.GameData;
import pixelarena.shared.protocol.Connection;
import pixelarena.shared.protocol.Message;

/**
 * TCP 게임 서버. 멀티 모드 전용 서버와 로컬 모드 내장 서버가 같은 클래스를 쓴다.
 *
 * <p>JOIN 순서대로 빈 자리가 있는 세션에 배정한다(먼저 온 두 명이 한 세션).
 */
public final class GameServer implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(GameServer.class.getName());

    private final GameData data;
    private final InetSocketAddress bindAddress;
    private final ScheduledExecutorService scheduler;
    private final List<GameSession> sessions = new CopyOnWriteArrayList<>();
    private final AtomicInteger nextSessionId = new AtomicInteger(1);
    private final AtomicInteger nextConnectionId = new AtomicInteger(1);
    private ServerSocket serverSocket;
    private volatile boolean running;

    public GameServer(GameData data, InetAddress bindAddress, int port) {
        this.data = data;
        this.bindAddress = new InetSocketAddress(bindAddress, port);
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "game-tick");
            t.setDaemon(true);
            return t;
        });
    }

    /** 로컬 모드용: 루프백에 임의 포트로 바인딩한 내장 서버. */
    public static GameServer embedded(GameData data) {
        return new GameServer(data, InetAddress.getLoopbackAddress(), 0);
    }

    public synchronized void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(bindAddress);
        running = true;
        Thread acceptor = new Thread(this::acceptLoop, "server-accept");
        acceptor.setDaemon(true);
        acceptor.start();
        LOG.info(() -> "서버 시작: " + serverSocket.getLocalSocketAddress());
    }

    public int port() {
        return serverSocket.getLocalPort();
    }

    public InetAddress address() {
        return serverSocket.getInetAddress();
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
        scheduler.shutdownNow();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                Connection connection = new Connection(socket, "conn-" + nextConnectionId.getAndIncrement());
                connection.start(new ClientHandler());
                LOG.info(() -> "접속: " + socket.getRemoteSocketAddress() + " → " + connection.name());
            } catch (SocketException e) {
                if (running) {
                    LOG.log(Level.WARNING, "accept 실패", e);
                }
            } catch (IOException e) {
                LOG.log(Level.WARNING, "accept 실패", e);
            }
        }
    }

    private synchronized GameSession assignSession() {
        for (GameSession s : sessions) {
            if (s.hasFreeSeat()) {
                return s;
            }
        }
        GameSession session = new GameSession(nextSessionId.getAndIncrement(), data, scheduler, this::removeSession);
        sessions.add(session);
        return session;
    }

    /**
     * 세션 잠금을 쥔 채 호출되므로 서버 잠금을 잡지 않는다(잠금 순서 역전 방지).
     * sessions는 CopyOnWriteArrayList라 동기화 없이 제거해도 안전하다.
     */
    private void removeSession(GameSession session) {
        sessions.remove(session);
    }

    /** 연결 하나의 상태(어느 세션의 몇 번 슬롯인지). 수신 스레드에서만 접근한다. */
    private final class ClientHandler implements Connection.Listener {
        private GameSession session;
        private int slot = -1;

        @Override
        public void onMessage(Connection connection, Message message) {
            if (message instanceof Message.Join join) {
                if (session != null) {
                    connection.send(new Message.Error("이미 세션에 참가했습니다."));
                    return;
                }
                while (slot < 0) {
                    GameSession candidate = assignSession();
                    slot = candidate.join(connection, join.playerName());
                    if (slot >= 0) {
                        session = candidate;
                    }
                }
                return;
            }
            if (session == null) {
                connection.send(new Message.Error("먼저 JOIN 해야 합니다."));
                return;
            }
            session.handle(slot, message);
        }

        @Override
        public void onClosed(Connection connection, Exception cause) {
            if (session != null) {
                session.leave(slot);
            }
        }
    }
}
