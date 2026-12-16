package arena.common;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;

// TCP 연결 하나: 받는 스레드 + 보내는 스레드 (보낼 것은 outbox 대기열에 넣기만)
// - 받을 때는 필터를 사용해 이 게임 패키지와 기본 자료형만 허용
public final class Connection {
    private static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
            "arena.common.**;java.lang.*;java.util.*;java.lang.Enum;!*");

    private final Socket socket;
    private final LinkedBlockingQueue<Net.Msg> outbox = new LinkedBlockingQueue<>(256); // 상대가 못 받아 256개 쌓이면 끊음
    private volatile boolean closed;

    public Connection(Socket socket) {
        this.socket = socket;
    }

    // onMessage 는 받는 스레드에서 불림, onClose 는 한 번만
    public void start(Consumer<Net.Msg> onMessage, Runnable onClose) {
        Thread reader = new Thread(() -> readLoop(onMessage), "net-read");
        Thread writer = new Thread(this::writeLoop, "net-write");

        reader.setDaemon(true); reader.start();
        writer.setDaemon(true); writer.start();

        // 종료처리 (Reader 스레드가 종료될 때까지 대기)
        new Thread(() -> {
            try {
                reader.join();
            } catch (InterruptedException ignored) {
                // 끝
            }
            close();
            onClose.run();
        }, "net-close").start();
    }

    public void send(Net.Msg msg) {
        if (!closed && !outbox.offer(msg)) close(); // outbox에 제공 및 조건검사, 문제 있을시 종료처리
    }

    public void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // 이미 닫힘
        }
    }

    public String remote() {
        return String.valueOf(socket.getRemoteSocketAddress());
    }

    private void readLoop(Consumer<Net.Msg> onMessage) {
        try (ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(socket.getInputStream()))) {
            in.setObjectInputFilter(FILTER); // 필터 설정
            while (!closed) {
                onMessage.accept((Net.Msg) in.readObject()); // 읽은 메시지를 넘김 (서버는 Lobby.receive, 클라이언트는 App.receive)
            }
        } catch (IOException | ClassNotFoundException | ClassCastException e) {
            // 끊김
        }
    }

    private void writeLoop() {
        try (ObjectOutputStream out = new ObjectOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            out.flush();
            while (!closed) {
                out.writeObject(outbox.take()); // outbox 대기열에서 꺼낸 메세지 객체를 네트워크로 전송
                out.reset();
                if (outbox.isEmpty()) out.flush();
            }
        } catch (IOException | InterruptedException e) {
            close();
        }
    }
}
