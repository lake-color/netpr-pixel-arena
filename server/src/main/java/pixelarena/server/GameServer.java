package pixelarena.server;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import pixelarena.shared.data.GameData;
import pixelarena.shared.protocol.Connection;
import pixelarena.shared.protocol.Message;

/**
 * 로컬 대전용 내장 TCP 서버.
 *
 * <p>프로그램 안에서 자동으로 띄우며, 루프백(127.0.0.1)의 임의 포트에만 바인딩하므로
 * 다른 PC에서는 접속할 수 없다. 세션은 하나뿐이고 P1·P2 두 연결만 받는다.
 * 이동·공격·충돌·승패 판정은 모두 이 서버의 {@link GameSession}이 한다.
 */
public final class GameServer implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(GameServer.class.getName());
    private static final int SESSION_ID = 1;

    private final ScheduledExecutorService scheduler;
    private final GameSession session;
    private final AtomicInteger nextConnectionId = new AtomicInteger(1);
    private ServerSocket serverSocket;
    private volatile boolean running;

    public GameServer(GameData data) {
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "game-tick");
            t.setDaemon(true);
            return t;
        });
        this.session = new GameSession(SESSION_ID, data, scheduler);
    }

    public synchronized void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
        running = true;
        Thread acceptor = new Thread(this::acceptLoop, "server-accept");
        acceptor.setDaemon(true);
        acceptor.start();
        LOG.info(() -> "내장 서버 시작: " + serverSocket.getLocalSocketAddress());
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
                if (!socket.getInetAddress().isLoopbackAddress()) {
                    socket.close(); // 루프백 바인딩이라 오지 않지만 방어적으로 차단
                    continue;
                }
                Connection connection = new Connection(socket, "conn-" + nextConnectionId.getAndIncrement());
                connection.start(new ClientHandler());
            } catch (SocketException e) {
                if (running) {
                    LOG.log(Level.WARNING, "accept 실패", e);
                }
            } catch (IOException e) {
                LOG.log(Level.WARNING, "accept 실패", e);
            }
        }
    }

    /** 연결 하나의 상태(몇 번 슬롯인지). 수신 스레드에서만 접근한다. */
    private final class ClientHandler implements Connection.Listener {
        private int slot = -1;

        @Override
        public void onMessage(Connection connection, Message message) {
            if (message instanceof Message.Join) {
                if (slot >= 0) {
                    connection.send(new Message.Error("이미 참가했습니다."));
                    return;
                }
                slot = session.join(connection);
                if (slot < 0) {
                    connection.send(new Message.Error("자리가 없습니다. 로컬 대전은 2명까지입니다."));
                    connection.close();
                }
                return;
            }
            if (slot < 0) {
                connection.send(new Message.Error("먼저 JOIN 해야 합니다."));
                return;
            }
            session.handle(slot, message);
        }

        @Override
        public void onClosed(Connection connection, Exception cause) {
            if (slot >= 0) {
                session.leave(slot);
            }
        }
    }
}
