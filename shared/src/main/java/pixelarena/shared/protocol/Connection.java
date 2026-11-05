package pixelarena.shared.protocol;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 소켓 하나에 대한 양방향 메시지 연결.
 *
 * <p>수신 스레드와 송신 스레드를 분리해, 호출자(서버 틱 스레드나 Swing EDT)가
 * 소켓 I/O로 막히지 않게 한다. {@link #send}는 큐에 넣고 즉시 반환한다.
 */
public final class Connection implements AutoCloseable {

    public interface Listener {
        /** 수신 스레드에서 호출된다. UI 갱신은 호출자가 EDT로 넘겨야 한다. */
        void onMessage(Connection connection, Message message);

        /** 연결 종료 시 한 번 호출된다. 정상 종료면 cause가 null. */
        void onClosed(Connection connection, Exception cause);
    }

    private static final Message CLOSE_SIGNAL = new Message.Error("__close__");

    private final Socket socket;
    private final String name;
    private final BlockingQueue<Message> outbox = new LinkedBlockingQueue<>();
    private final AtomicBoolean closing = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile Listener listener;

    public Connection(Socket socket, String name) throws IOException {
        this.socket = socket;
        this.name = name;
        socket.setTcpNoDelay(true);
    }

    public String name() {
        return name;
    }

    public void start(Listener listener) {
        this.listener = listener;
        Thread reader = new Thread(this::readLoop, name + "-reader");
        Thread writer = new Thread(this::writeLoop, name + "-writer");
        reader.setDaemon(true);
        writer.setDaemon(true);
        reader.start();
        writer.start();
    }

    public void send(Message message) {
        if (!closing.get()) {
            outbox.offer(message);
        }
    }

    public boolean isClosed() {
        return closed.get();
    }

    /** 이미 큐에 들어간 메시지를 모두 보낸 뒤 연결을 닫는다. */
    @Override
    public void close() {
        if (closing.compareAndSet(false, true)) {
            outbox.offer(CLOSE_SIGNAL);
        }
    }

    private void readLoop() {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()))) {
            while (!closed.get()) {
                Message message = MessageCodec.readFrame(in);
                listener.onMessage(this, message);
            }
        } catch (IOException e) {
            shutdown(closed.get() ? null : e);
        } catch (RuntimeException e) {
            shutdown(e);
        }
    }

    private void writeLoop() {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            while (true) {
                Message message = outbox.take();
                if (message == CLOSE_SIGNAL) {
                    break;
                }
                MessageCodec.writeFrame(out, message);
            }
            shutdown(null);
        } catch (IOException e) {
            shutdown(closed.get() ? null : e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void shutdown(Exception cause) {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        closing.set(true);
        outbox.offer(CLOSE_SIGNAL);
        try {
            socket.close();
        } catch (IOException ignored) {
            // 이미 닫힌 소켓
        }
        Listener l = listener;
        if (l != null) {
            l.onClosed(this, cause);
        }
    }
}
