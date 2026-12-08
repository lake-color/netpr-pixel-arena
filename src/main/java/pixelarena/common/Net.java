package pixelarena.common;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import pixelarena.common.Game.EventType;
import pixelarena.common.Game.Loadout;
import pixelarena.common.Game.Snapshot;

// 클라이언트-서버 메시지와 TCP 연결.
// 메시지는 Java 직렬화(ObjectStream)로 주고받고, 받을 때는 허용한 클래스만 역직렬화한다.
public final class Net {
    private Net() {
    }

    public sealed interface Msg extends Serializable {
    }

    // ===== 클라이언트 → 서버 =====
    public record Hello(String nickname) implements Msg {
    }

    public record QueueJoin(Loadout loadout) implements Msg {
    }

    public record QueueLeave() implements Msg {
    }

    public record RoomListRequest() implements Msg {
    }

    public record RoomCreate(String name, Loadout loadout) implements Msg {
    }

    public record RoomJoin(int roomId, Loadout loadout) implements Msg {
    }

    public record RoomLeave() implements Msg {
    }

    public record RoomReady(boolean ready) implements Msg {
    }

    // 방장만: 전장 고르기. arena = Game.ARENAS 의 id 또는 Game.RANDOM_ARENA.
    public record RoomArena(String arena) implements Msg {
    }

    // 누르고 있는 Game.Action 비트 마스크. 누가 보냈는지는 서버가 연결로 판단한다.
    public record Input(int mask) implements Msg {
    }

    public record Surrender() implements Msg {
    }

    // ===== 서버 → 클라이언트 =====
    public record Welcome(String nickname) implements Msg {
    }

    public record Error(String text) implements Msg {
    }

    public record QueueState(boolean queued) implements Msg {
    }

    public record RoomInfo(int id, String name, String host, int players) implements Serializable {
    }

    public record RoomList(List<RoomInfo> rooms) implements Msg {
    }

    public record RoomMember(String nickname, String characterId, boolean ready) implements Serializable {
    }

    // id < 0 이면 방에 없음. arena = 방장이 고른 전장 id 또는 Game.RANDOM_ARENA.
    public record RoomState(int id, String name, List<RoomMember> members, String arena) implements Msg {
        public static final RoomState NONE = new RoomState(-1, "", List.of(), Game.RANDOM_ARENA);
    }

    // nicknames[slot] 순서. arena = 이 경기의 전장 id(무작위는 서버가 이미 정함).
    // characterIds[slot] = 두 사람의 캐릭터(시작 연출용). introMs = 경기가 실제로 움직이기 시작할 때까지(VS·카운트다운).
    public record MatchStart(int matchId, int slot, List<String> nicknames, String arena, List<String> characterIds,
                             int introMs) implements Msg {
    }

    public record State(Snapshot snapshot) implements Msg {
    }

    public record Event(EventType type, int slot, String abilityId, float x, float y) implements Msg {
    }

    // winnerSlot -1 = 무승부. damageDealt[slot] = 그 플레이어가 준 총 피해, hpLeft[slot] = 끝났을 때 남은 체력.
    // reason 은 두 사람에게 똑같이 가므로 '나/상대' 관점 없이 쓴다.
    public record Result(int winnerSlot, String reason, List<Integer> damageDealt, List<Integer> hpLeft)
            implements Msg {
    }

    // 소켓 하나. 수신·송신 스레드를 따로 둬서 호출자(서버 틱, Swing EDT)가 I/O로 막히지 않는다.
    public static final class Connection {
        public interface Listener {
            void onMessage(Connection c, Msg msg); // 수신 스레드에서 호출

            void onClosed(Connection c);
        }

        // maxbytes·maxrefs는 연결 하나가 받은 누적량이라 60Hz 상태 전송에서 경기 도중 끊긴다. 쓰지 않는다.
        private static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
                "maxdepth=10;maxarray=10000;pixelarena.common.**;java.lang.*;java.util.*;!*");
        private static final Msg CLOSE = new Surrender();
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
            if (closing.get()) {
                return;
            }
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
            if (outbox.isEmpty()) {
                lastWritten = System.nanoTime(); // 쉬던 연결: 멈춤 시간은 지금부터 잰다
            }
            outbox.offer(msg);
        }

        // 이미 큐에 넣은 메시지를 모두 보낸 뒤 닫는다.
        public void close() {
            if (closing.compareAndSet(false, true)) {
                outbox.offer(CLOSE);
            }
        }

        public String remote() {
            return String.valueOf(socket.getRemoteSocketAddress());
        }

        private void readLoop() {
            try (ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(socket.getInputStream()))) {
                in.setObjectInputFilter(FILTER);
                while (!closed.get()) {
                    if (in.readObject() instanceof Msg msg) {
                        listener.onMessage(this, msg);
                    }
                }
            } catch (IOException | ClassNotFoundException | RuntimeException e) {
                shutdown();
            }
        }

        private void writeLoop() {
            try {
                while (true) {
                    Msg msg = outbox.take();
                    if (msg == CLOSE) {
                        break;
                    }
                    out.writeObject(msg);
                    lastWritten = System.nanoTime();
                    out.reset(); // 이전에 보낸 객체 참조를 쌓아 두지 않는다
                    if (outbox.isEmpty()) {
                        out.flush();
                    }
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
            if (!closed.compareAndSet(false, true)) {
                return;
            }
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
}
