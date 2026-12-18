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
            "arena.common.**;java.lang.*;java.util.*;!*");

    private final Socket socket;
    private final LinkedBlockingQueue<Net.Msg> outbox = new LinkedBlockingQueue<>(256); // 상대가 못 받아 256개 쌓이면 끊음
    private volatile boolean closed;
    private Thread writer;

    public Connection(Socket socket) {
        this.socket = socket;
    }

    // onMessage 는 받는 스레드에서 불림, onClose 는 한 번만
    public void start(Consumer<Net.Msg> onMessage, Runnable onClose) {
        Thread reader = new Thread(() -> readLoop(onMessage, onClose), "net-read");
        writer = new Thread(this::writeLoop, "net-write");

        reader.setDaemon(true); reader.start();
        writer.setDaemon(true); writer.start();
    }

    public void send(Net.Msg msg) {
        if (!closed && !outbox.offer(msg)) close(); // outbox에 제공 및 조건검사, 문제 있을시 종료처리
    }

    // 연결 닫기 (보내는 스레드도 끝냄)
    public void close() {
        closed = true;
        writer.interrupt();
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    // 상대 주소 (서버 로그용)
    public String remote() {
        return String.valueOf(socket.getRemoteSocketAddress());
    }

    // 받기가 끝나면(끊김) 닫고 onClose
    private void readLoop(Consumer<Net.Msg> onMessage, Runnable onClose) {
        try (ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(socket.getInputStream()))) {
            in.setObjectInputFilter(FILTER); // 필터 설정
            while (!closed) {
                onMessage.accept((Net.Msg) in.readObject()); // 읽은 메시지를 넘김 (서버는 Lobby.receive, 클라이언트는 App.receive)
            }
        } catch (IOException | ClassNotFoundException | ClassCastException e) {
            // 끊김
        }
        close();
        onClose.run();
    }

    // 대기열에서 꺼내 보내기 (끊기면 닫음)
    private void writeLoop() {
        try (ObjectOutputStream out = new ObjectOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            out.flush();
            while (!closed) {
                out.writeObject(outbox.take()); // outbox 대기열에서 꺼낸 메시지 객체를 네트워크로 전송
                out.reset();
                if (outbox.isEmpty()) out.flush();
            }
        } catch (IOException | InterruptedException e) {
            close();
        }
    }
}
