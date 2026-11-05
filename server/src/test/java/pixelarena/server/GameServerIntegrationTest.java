package pixelarena.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pixelarena.shared.data.GameData;
import pixelarena.shared.model.InputAction;
import pixelarena.shared.protocol.Connection;
import pixelarena.shared.protocol.Message;

/** 실제 TCP로 두 클라이언트를 붙여 대기실 → 전투 → 종료 흐름을 확인한다. */
class GameServerIntegrationTest {
    private GameServer server;

    @BeforeEach
    void setUp() throws IOException {
        server = GameServer.embedded(GameData.loadDefault());
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    /** 테스트용 클라이언트: 받은 메시지를 큐에 쌓는다. */
    private final class TestClient implements Connection.Listener {
        final BlockingQueue<Message> inbox = new LinkedBlockingQueue<>();
        final Connection connection;

        TestClient(String name) throws IOException {
            connection = new Connection(new Socket(server.address(), server.port()), name);
            connection.start(this);
            connection.send(new Message.Join(name));
        }

        @Override
        public void onMessage(Connection c, Message m) {
            inbox.add(m);
        }

        @Override
        public void onClosed(Connection c, Exception cause) {
        }

        @SuppressWarnings("unchecked")
        <T extends Message> T await(Class<T> type, Predicate<T> condition, int seconds)
                throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (System.nanoTime() < deadline) {
                Message m = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (type.isInstance(m) && condition.test((T) m)) {
                    return (T) m;
                }
            }
            throw new AssertionError(type.getSimpleName() + " 수신 시간 초과");
        }

        <T extends Message> T await(Class<T> type) throws InterruptedException {
            return await(type, m -> true, 5);
        }
    }

    @Test
    void twoClientsShareOneSessionAndSeeSameResult() throws Exception {
        TestClient a = new TestClient("A");
        TestClient b = new TestClient("B");
        Message.Welcome wa = a.await(Message.Welcome.class);
        Message.Welcome wb = b.await(Message.Welcome.class);
        assertEquals(wa.sessionId(), wb.sessionId(), "같은 세션");
        assertNotEquals(wa.slot(), wb.slot(), "다른 슬롯");

        for (TestClient c : List.of(a, b)) {
            c.connection.send(new Message.SelectCharacter("striker"));
            c.connection.send(new Message.SelectCards(List.of("lance", "fireball", "spark")));
            c.connection.send(new Message.Ready(true));
        }
        assertNotNull(a.await(Message.GameStart.class));
        assertNotNull(b.await(Message.GameStart.class));
        Message.GameState sa = a.await(Message.GameState.class);
        assertEquals(2, sa.snapshot().players().size());

        // A가 B 쪽으로 다가가며 계속 사격 → 같은 결과를 양쪽이 관측
        int fireAll = InputAction.SKILL_1.bit() | InputAction.SKILL_2.bit() | InputAction.SKILL_3.bit()
                | InputAction.ULTIMATE.bit() | InputAction.BASIC_ATTACK.bit();
        a.connection.send(new Message.Input(wa.sessionId(), wa.slot(), 1, fireAll | InputAction.MOVE_UP.bit()));
        Thread.sleep(2000);
        a.connection.send(new Message.Input(wa.sessionId(), wa.slot(), 2, fireAll));
        Message.GameResult ra = a.await(Message.GameResult.class, m -> true, 20);
        Message.GameResult rb = b.await(Message.GameResult.class, m -> true, 5);
        assertEquals(ra, rb);
        assertEquals(wa.slot(), ra.winnerSlot());
    }

    @Test
    void forgedInputForOtherSlotIsIgnored() throws Exception {
        TestClient a = new TestClient("A");
        TestClient b = new TestClient("B");
        Message.Welcome wa = a.await(Message.Welcome.class);
        Message.Welcome wb = b.await(Message.Welcome.class);
        for (TestClient c : List.of(a, b)) {
            c.connection.send(new Message.SelectCharacter("guardian"));
            c.connection.send(new Message.SelectCards(List.of("lance", "fireball", "spark")));
            c.connection.send(new Message.Ready(true));
        }
        a.await(Message.GameStart.class);
        float before = a.await(Message.GameState.class).snapshot().player(wb.slot()).orElseThrow().y();
        // A가 B의 슬롯을 사칭해 이동 입력을 보냄
        a.connection.send(new Message.Input(wa.sessionId(), wb.slot(), 1, InputAction.MOVE_UP.bit()));
        Thread.sleep(300);
        a.inbox.clear();
        float after = a.await(Message.GameState.class).snapshot().player(wb.slot()).orElseThrow().y();
        assertEquals(before, after, 0.001);
    }

    @Test
    void readyWithoutSelectionIsRejected() throws Exception {
        TestClient a = new TestClient("A");
        a.await(Message.Welcome.class);
        a.connection.send(new Message.Ready(true));
        Message.Error error = a.await(Message.Error.class);
        assertTrue(error.text().contains("선택"));
    }

    @Test
    void disconnectDuringGameGivesWinToRemainingPlayer() throws Exception {
        TestClient a = new TestClient("A");
        TestClient b = new TestClient("B");
        Message.Welcome wa = a.await(Message.Welcome.class);
        b.await(Message.Welcome.class);
        for (TestClient c : List.of(a, b)) {
            c.connection.send(new Message.SelectCharacter("striker"));
            c.connection.send(new Message.SelectCards(List.of("lance", "fireball", "spark")));
            c.connection.send(new Message.Ready(true));
        }
        a.await(Message.GameStart.class);
        b.connection.close();
        Message.GameResult result = a.await(Message.GameResult.class);
        assertInstanceOf(Message.GameResult.class, result);
        assertEquals(wa.slot(), result.winnerSlot());
    }
}
