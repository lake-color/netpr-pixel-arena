package pixelarena.client.net;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import pixelarena.client.input.InputProfile;
import pixelarena.shared.model.GameSnapshot;
import pixelarena.shared.protocol.Connection;
import pixelarena.shared.protocol.Message;

/**
 * 플레이어 한 명(P1 또는 P2)분의 내장 서버 연결.
 *
 * <p>같은 프로세스 안에 좌석 2개를 두고, 각각 루프백 TCP 소켓으로 내장 서버에 접속한다.
 * 수신 스레드는 최신 상태를 volatile 필드에 저장하고, 렌더링은 EDT에서 그 값을 읽는다.
 * GAME_STATE 이외의 메시지는 {@link Listener}로 EDT에서 전달한다.
 */
public final class ClientSeat {

    /** EDT에서 호출된다. */
    public interface Listener {
        void onSeatMessage(ClientSeat seat, Message message);

        void onSeatClosed(ClientSeat seat, Exception cause);
    }

    /** 입력이 바뀌지 않아도 이 간격마다 다시 보낸다(유실 대비). 임시값. */
    private static final long INPUT_RESEND_NANOS = 100_000_000L;
    private static final int CONNECT_TIMEOUT_MS = 5000;

    private final InputProfile profile;
    private final String label;
    private Connection connection;

    private volatile int sessionId = -1;
    private volatile int slot = -1;
    private volatile GameSnapshot snapshot;
    private volatile Message.LobbyState lobby;
    private volatile Message.GameResult result;
    private final ConcurrentLinkedQueue<Message.GameEvent> events = new ConcurrentLinkedQueue<>();
    private final CountDownLatch welcomed = new CountDownLatch(1);

    private int seq;
    private int lastSentMask = -1;
    private long lastSentAt;

    public ClientSeat(InputProfile profile, String label) {
        this.profile = profile;
        this.label = label;
    }

    /** 루프백의 내장 서버에 접속한다. 블로킹 호출이므로 EDT가 아닌 스레드에서 호출한다. */
    public void connect(int port, Listener listener) throws IOException {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_TIMEOUT_MS);
        connection = new Connection(socket, label);
        connection.start(new Connection.Listener() {
            @Override
            public void onMessage(Connection c, Message message) {
                if (record(message)) {
                    SwingUtilities.invokeLater(() -> listener.onSeatMessage(ClientSeat.this, message));
                }
            }

            @Override
            public void onClosed(Connection c, Exception cause) {
                SwingUtilities.invokeLater(() -> listener.onSeatClosed(ClientSeat.this, cause));
            }
        });
        connection.send(new Message.Join());
    }

    /** 서버가 슬롯을 배정(WELCOME)할 때까지 기다린다. 블로킹 호출. */
    public void awaitWelcome() throws IOException {
        try {
            if (!welcomed.await(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw new IOException(label + ": 내장 서버 응답 시간 초과");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(label + ": 접속 대기 중 중단됨", e);
        }
    }

    /** 수신 스레드에서 상태를 기록한다. UI에 알릴 필요가 있으면 true. */
    private boolean record(Message message) {
        switch (message) {
            case Message.Welcome m -> {
                sessionId = m.sessionId();
                slot = m.slot();
                welcomed.countDown();
            }
            case Message.LobbyState m -> lobby = m;
            case Message.GameState m -> {
                snapshot = m.snapshot();
                return false;
            }
            case Message.GameEvent m -> {
                events.add(m);
                return false;
            }
            case Message.GameResult m -> result = m;
            default -> {
                // GameStart, Error 등은 그대로 전달
            }
        }
        return true;
    }

    public void send(Message message) {
        if (connection != null) {
            connection.send(message);
        }
    }

    /** EDT의 입력 타이머에서 호출된다. */
    public void sendInput(int mask) {
        if (connection == null || slot < 0 || result != null) {
            return;
        }
        long now = System.nanoTime();
        if (mask == lastSentMask && now - lastSentAt < INPUT_RESEND_NANOS) {
            return;
        }
        lastSentMask = mask;
        lastSentAt = now;
        connection.send(new Message.Input(sessionId, slot, ++seq, mask));
    }

    public List<Message.GameEvent> drainEvents() {
        List<Message.GameEvent> list = new ArrayList<>();
        Message.GameEvent e;
        while ((e = events.poll()) != null) {
            list.add(e);
        }
        return list;
    }

    public void close() {
        if (connection != null) {
            connection.close();
        }
    }

    public InputProfile profile() {
        return profile;
    }

    public String label() {
        return label;
    }

    public int slot() {
        return slot;
    }

    public int sessionId() {
        return sessionId;
    }

    public GameSnapshot snapshot() {
        return snapshot;
    }

    public Message.LobbyState lobby() {
        return lobby;
    }

    public Message.GameResult result() {
        return result;
    }
}
