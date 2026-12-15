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
// - 메시지: Java 직렬화(ObjectStream), 받을 때는 허용한 클래스만 역직렬화
// - 수신·송신 스레드를 따로 둬서 호출자(서버 틱, Swing EDT)가 I/O로 막히지 않는다
public final class Connection {
    public interface Listener {
        void onMessage(Connection c, Msg msg); // 수신 스레드에서 호출

        void onClosed(Connection c);
    }

    // maxbytes·maxrefs는 연결 하나가 받은 누적량이라 60Hz 상태 전송에서 경기 도중 끊긴다. 쓰지 않는다.
    private static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
            "maxdepth=10;maxarray=10000;pixelarena.common.**;java.lang.*;java.util.*;!*");
    private static final Msg CLOSE = new Net.Surrender();
    // 쌓인 메시지가 이만큼 넘고 STALL 동안 하나도 못 보냈으면 받는 쪽이 멈춘 것으로 본다.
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
        // 상대가 ObjectInputStream을 만들 때 헤더를 기다리므로 먼저 보낸다.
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
            // 받는 쪽이 멈췄다(보내지 못한 채 쌓이기만 함): 메모리가 끝없이 늘지 않게 끊는다.
            // 여기서 onClosed 를 부르지 않는다(호출한 쪽이 잠금을 쥐고 있을 수 있음). 소켓을 닫으면 수신 스레드가 정리한다.
            closing.set(true);
            try {
                socket.close();
            } catch (IOException ignored) {
                // 이미 닫힘
            }
            return;
        }
        if (outbox.isEmpty()) lastWritten = System.nanoTime(); // 쉬던 연결: 멈춤 시간은 지금부터 잰다
        outbox.offer(msg);
    }

    // 이미 큐에 넣은 메시지를 모두 보낸 뒤 닫는다.
    public void close() {
        if (closing.compareAndSet(false, true)) outbox.offer(CLOSE);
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
                out.reset(); // 이전에 보낸 객체 참조를 쌓아 두지 않는다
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
