package pixelarena.common;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import pixelarena.common.Net.Msg;

// TCP 연결 하나(서버·클라이언트 공용)
// - Java 직렬화, 받을 때는 허용 클래스만 역직렬화
// - 수신·송신 스레드 분리 → 호출자(서버 틱, EDT)가 I/O로 안 막힘
public final class Connection {
    public interface Listener {
        void onMessage(Connection c, Msg msg); // 수신 스레드에서 호출
        void onClosed(Connection c);
    }

    // maxbytes·maxrefs 는 누적량이라 경기 중 끊김 → 안 씀
    private static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
            "maxdepth=10;maxarray=10000;pixelarena.common.**;java.lang.*;java.util.*;!*");
    private static final Msg CLOSE = new Net.Surrender();
    // 이만큼 쌓이고 STALL 동안 못 보내면 받는 쪽이 멈춘 것
    private static final int MAX_BACKLOG = 1200;
    private static final long STALL_NANOS = 5_000_000_000L;
    private volatile long lastWritten = System.nanoTime();

    private final Socket socket;
    private final ObjectOutputStream out;
    private final BlockingQueue<Msg> outbox = new LinkedBlockingQueue<>();
    private final AtomicBoolean closing = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private Listener listener;

    public Connection(Socket socket) throws IOException {
        this.socket = socket;
        socket.setTcpNoDelay(true);
        // 상대가 헤더를 기다리므로 먼저 보냄
        out = new ObjectOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        out.flush();
    }

    public void start(Listener listener) {
        this.listener = listener;
        Thread reader = new Thread(this::readLoop, "net-read");
        Thread writer = new Thread(this::writeLoop, "net-write");
        reader.setDaemon(true);
        writer.setDaemon(true);
        reader.start();
        writer.start();
    }

    public void send(Msg msg) {
        if (closing.get()) return;
        if (outbox.size() >= MAX_BACKLOG && System.nanoTime() - lastWritten > STALL_NANOS) {
            // 받는 쪽이 멈춤 → 메모리가 계속 늘지 않게 끊음
            // onClosed 는 수신 스레드가 부름(호출자가 잠금 쥐고 있을 수 있음)
            closing.set(true);
            try {
                socket.close();
            } catch (IOException ignored) {
                // 이미 닫힘
            }
            return;
        }
        if (outbox.isEmpty()) lastWritten = System.nanoTime(); // 쉬던 연결은 지금부터 잼
        outbox.offer(msg);
    }

    // 큐에 넣은 메시지를 다 보내고 닫음
    public void close() {
        if (closing.compareAndSet(false, true)) outbox.offer(CLOSE);
    }

    public boolean isClosed() {
        return closed.get();
    }

    public String remote() {
        return String.valueOf(socket.getRemoteSocketAddress());
    }

    private void readLoop() {
        try (ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(socket.getInputStream()))) {
            in.setObjectInputFilter(FILTER);
            while (!closed.get()) {
                if (in.readObject() instanceof Msg msg) listener.onMessage(this, msg);
            }
        } catch (IOException | ClassNotFoundException | RuntimeException e) {
            shutdown();
        }
    }

    private void writeLoop() {
        try {
            while (true) {
                Msg msg = outbox.take();
                if (msg == CLOSE) break;
                out.writeObject(msg);
                lastWritten = System.nanoTime();
                out.reset(); // 보낸 객체 참조를 쌓지 않음
                if (outbox.isEmpty()) out.flush();
            }
            out.flush();
        } catch (IOException e) {
            // 연결 끊김
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        shutdown();
    }

    private void shutdown() {
        if (!closed.compareAndSet(false, true)) return;
        closing.set(true);
        outbox.offer(CLOSE);
        try {
            socket.close();
        } catch (IOException ignored) {
            // 이미 닫힘
        }
        listener.onClosed(this);
    }
}
