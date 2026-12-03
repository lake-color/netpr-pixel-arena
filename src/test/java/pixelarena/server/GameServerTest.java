package pixelarena.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.Loadout;
import pixelarena.common.Net;
import pixelarena.common.Net.Connection;
import pixelarena.common.Net.Msg;

// 실제 TCP 소켓으로 클라이언트 여러 개를 붙여 닉네임·매칭·방·경기 흐름을 확인한다.
class GameServerTest {
    private static final Loadout LOADOUT = new Loadout("nova", List.of("fireball", "lance", "spark"));
    private GameServer server;

    @BeforeEach
    void setUp() throws IOException {
        server = new GameServer(0); // 빈 포트
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    private final class TestClient implements Connection.Listener {
        final BlockingQueue<Msg> inbox = new LinkedBlockingQueue<>();
        final Connection conn;

        TestClient(String nickname) throws IOException {
            conn = new Connection(new Socket(Game.HOST, server.port()));
            conn.start(this);
            if (nickname != null) {
                conn.send(new Net.Hello(nickname));
            }
        }

        @Override
        public void onMessage(Connection c, Msg msg) {
            inbox.add(msg);
        }

        @Override
        public void onClosed(Connection c) {
        }

        @SuppressWarnings("unchecked")
        <T extends Msg> T await(Class<T> type, Predicate<T> condition) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (System.nanoTime() < deadline) {
                Msg m = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (type.isInstance(m) && condition.test((T) m)) {
                    return (T) m;
                }
            }
            throw new AssertionError(type.getSimpleName() + " 수신 시간 초과");
        }

        <T extends Msg> T await(Class<T> type) throws InterruptedException {
            return await(type, m -> true);
        }
    }

    private TestClient joined(String nickname) throws Exception {
        TestClient c = new TestClient(nickname);
        assertEquals(nickname, c.await(Net.Welcome.class).nickname());
        return c;
    }

    @Test
    void nicknameIsRequiredAndMustBeUnique() throws Exception {
        joined("alice");
        TestClient dup = new TestClient("alice");
        assertTrue(dup.await(Net.Error.class).text().contains("사용 중"));
        // 같은 연결에서 다른 닉네임으로 다시 시도할 수 있다
        dup.conn.send(new Net.Hello("bob"));
        assertEquals("bob", dup.await(Net.Welcome.class).nickname());

        TestClient blank = new TestClient("   ");
        assertTrue(blank.await(Net.Error.class).text().contains("닉네임"));

        TestClient noHello = new TestClient(null);
        noHello.conn.send(new Net.QueueJoin(LOADOUT));
        assertTrue(noHello.await(Net.Error.class).text().contains("닉네임"));
    }

    @Test
    void nicknameIsFreedAfterDisconnect() throws Exception {
        TestClient a = joined("alice");
        a.conn.close();
        for (int i = 0; i < 50; i++) { // 서버가 끊김을 처리할 때까지 재시도
            TestClient again = new TestClient("alice");
            Msg m = again.await(Msg.class, x -> x instanceof Net.Welcome || x instanceof Net.Error);
            if (m instanceof Net.Welcome) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("닉네임이 풀리지 않음");
    }

    @Test
    void invalidLoadoutIsRejectedByServer() throws Exception {
        TestClient a = joined("alice");
        a.conn.send(new Net.QueueJoin(new Loadout("nova", List.of("fireball", "lance"))));
        assertTrue(a.await(Net.Error.class).text().contains("3장"));
        a.conn.send(new Net.RoomCreate("방", new Loadout("nobody", List.of("fireball", "lance", "spark"))));
        assertTrue(a.await(Net.Error.class).text().contains("캐릭터"));
    }

    @Test
    void quickMatchPairsTwoPlayersAndServerAppliesOnlyOwnInput() throws Exception {
        TestClient a = joined("alice");
        TestClient b = joined("bob");
        a.conn.send(new Net.QueueJoin(LOADOUT));
        assertTrue(a.await(Net.QueueState.class).queued());
        b.conn.send(new Net.QueueJoin(LOADOUT));
        Net.MatchStart ma = a.await(Net.MatchStart.class);
        Net.MatchStart mb = b.await(Net.MatchStart.class);
        assertEquals(ma.matchId(), mb.matchId());
        assertNotEquals(ma.slot(), mb.slot());
        assertNotNull(Game.arena(ma.arena()), "빠른 매칭은 서버가 전장을 무작위로 고른다");
        assertEquals(ma.arena(), mb.arena(), "두 사람이 같은 전장");
        assertEquals("alice", ma.nicknames().get(ma.slot()));
        assertEquals("bob", ma.nicknames().get(mb.slot()));

        float aStart = a.await(Net.State.class).snapshot().player(ma.slot()).x();
        a.conn.send(new Net.Input(Action.MOVE_RIGHT.bit()));
        Thread.sleep(200);
        a.conn.send(new Net.Input(0));
        Thread.sleep(100);
        b.inbox.clear();
        Game.Snapshot seenByB = b.await(Net.State.class).snapshot(); // 상대도 같은 서버 상태를 본다
        assertNotEquals(aStart, seenByB.player(ma.slot()).x(), "alice는 움직였다");
        assertEquals(Game.FIELD_WIDTH / 2.0, seenByB.player(mb.slot()).x(), 0.01, "bob은 그대로");
    }

    @Test
    void thirdPlayerWaitsWhileOthersPlay() throws Exception {
        TestClient a = joined("alice");
        TestClient b = joined("bob");
        TestClient c = joined("carol");
        TestClient d = joined("dave");
        a.conn.send(new Net.QueueJoin(LOADOUT));
        b.conn.send(new Net.QueueJoin(LOADOUT));
        int first = a.await(Net.MatchStart.class).matchId();
        c.conn.send(new Net.QueueJoin(LOADOUT));
        assertTrue(c.await(Net.QueueState.class).queued());
        d.conn.send(new Net.QueueJoin(LOADOUT));
        assertNotEquals(first, c.await(Net.MatchStart.class).matchId(), "두 경기가 동시에 진행된다");
        d.await(Net.MatchStart.class);
    }

    @Test
    void roomCreateJoinReadyStartsMatch() throws Exception {
        TestClient a = joined("alice");
        TestClient b = joined("bob");
        a.conn.send(new Net.RoomCreate("연습방", LOADOUT));
        Net.RoomState created = a.await(Net.RoomState.class, r -> r.id() >= 0);
        assertEquals("연습방", created.name());
        Net.RoomList list = b.await(Net.RoomList.class, l -> !l.rooms().isEmpty());
        assertEquals("alice", list.rooms().get(0).host());
        assertEquals(1, list.rooms().get(0).players());

        b.conn.send(new Net.RoomJoin(created.id(), LOADOUT));
        assertEquals(2, a.await(Net.RoomState.class, r -> r.members().size() == 2).members().size());

        TestClient c = joined("carol");
        c.conn.send(new Net.RoomJoin(created.id(), LOADOUT));
        assertTrue(c.await(Net.Error.class).text().contains("가득"));

        a.conn.send(new Net.RoomReady(true));
        b.conn.send(new Net.RoomReady(true));
        assertEquals(0, a.await(Net.MatchStart.class).slot(), "방장이 아래쪽 슬롯");
        assertEquals(1, b.await(Net.MatchStart.class).slot());
        c.conn.send(new Net.RoomListRequest());
        assertTrue(c.await(Net.RoomList.class, l -> l.rooms().isEmpty()).rooms().isEmpty(), "시작한 방은 목록에서 사라진다");
    }

    // 방장만 전장을 고르고, 바꾸면 준비가 풀리며, 고른 전장으로 경기가 시작된다.
    @Test
    void hostPicksArenaAndChangingItResetsReady() throws Exception {
        TestClient a = joined("alice");
        TestClient b = joined("bob");
        a.conn.send(new Net.RoomCreate("", LOADOUT));
        Net.RoomState created = a.await(Net.RoomState.class, r -> r.id() >= 0);
        assertEquals(Game.RANDOM_ARENA, created.arena(), "처음은 무작위");
        b.conn.send(new Net.RoomJoin(created.id(), LOADOUT));
        b.await(Net.RoomState.class, r -> r.members().size() == 2);

        b.conn.send(new Net.RoomArena("lava_fortress"));
        assertTrue(b.await(Net.Error.class).text().contains("방장"), "방장이 아니면 못 고른다");
        a.conn.send(new Net.RoomArena("no_such_arena"));
        assertTrue(a.await(Net.Error.class).text().contains("없는"));

        b.conn.send(new Net.RoomReady(true));
        b.await(Net.RoomState.class, r -> r.members().get(1).ready());
        a.conn.send(new Net.RoomArena("frost_citadel"));
        Net.RoomState changed = b.await(Net.RoomState.class, r -> r.arena().equals("frost_citadel"));
        assertFalse(changed.members().get(1).ready(), "전장을 바꾸면 준비가 풀린다");

        a.conn.send(new Net.RoomReady(true));
        b.conn.send(new Net.RoomReady(true));
        assertEquals("frost_citadel", a.await(Net.MatchStart.class).arena());
        assertEquals("frost_citadel", b.await(Net.MatchStart.class).arena());
    }

    @Test
    void hostLeavingPromotesGuest() throws Exception {
        TestClient a = joined("alice");
        TestClient b = joined("bob");
        a.conn.send(new Net.RoomCreate("", LOADOUT));
        int id = a.await(Net.RoomState.class, r -> r.id() >= 0).id();
        b.conn.send(new Net.RoomJoin(id, LOADOUT));
        b.await(Net.RoomState.class, r -> r.members().size() == 2);
        a.conn.send(new Net.RoomLeave());
        Net.RoomState left = b.await(Net.RoomState.class, r -> r.members().size() == 1);
        assertEquals("bob", left.members().get(0).nickname());
        b.conn.send(new Net.RoomLeave());
        assertTrue(a.await(Net.RoomList.class, l -> l.rooms().isEmpty()).rooms().isEmpty());
    }

    @Test
    void disconnectDuringMatchGivesWinToRemainingPlayer() throws Exception {
        TestClient a = joined("alice");
        TestClient b = joined("bob");
        a.conn.send(new Net.QueueJoin(LOADOUT));
        b.conn.send(new Net.QueueJoin(LOADOUT));
        int slot = a.await(Net.MatchStart.class).slot();
        b.await(Net.MatchStart.class);
        b.conn.close();
        Net.Result result = a.await(Net.Result.class);
        assertEquals(slot, result.winnerSlot());
        assertTrue(result.reason().contains("끊김"));
        // 끝난 뒤에는 다시 매칭할 수 있다
        a.conn.send(new Net.QueueJoin(LOADOUT));
        assertTrue(a.await(Net.QueueState.class, q -> q.queued()).queued());
    }

    @Test
    void surrenderGivesWinToOpponentAndBothSeeSameResult() throws Exception {
        TestClient a = joined("alice");
        TestClient b = joined("bob");
        a.conn.send(new Net.QueueJoin(LOADOUT));
        b.conn.send(new Net.QueueJoin(LOADOUT));
        a.await(Net.MatchStart.class);
        int bSlot = b.await(Net.MatchStart.class).slot();
        a.conn.send(new Net.Surrender());
        Net.Result ra = a.await(Net.Result.class);
        Net.Result rb = b.await(Net.Result.class);
        assertEquals(ra, rb);
        assertEquals(bSlot, ra.winnerSlot());
    }

    @Test
    void fightToTheEndProducesResultWithDamage() throws Exception {
        TestClient a = joined("alice");
        TestClient b = joined("bob");
        a.conn.send(new Net.QueueJoin(LOADOUT));
        b.conn.send(new Net.QueueJoin(LOADOUT));
        int slot = a.await(Net.MatchStart.class).slot();
        int all = Action.SKILL_1.bit() | Action.SKILL_2.bit() | Action.SKILL_3.bit() | Action.ULTIMATE.bit();
        a.conn.send(new Net.Input(all));
        Net.Result r = a.await(Net.Result.class);
        assertEquals(slot, r.winnerSlot());
        assertTrue(r.damageDealt().get(slot) >= 100);
        assertEquals(0, r.hpLeft().get(1 - slot), "진 쪽 남은 체력 0");
        assertTrue(r.hpLeft().get(slot) > 0, "이긴 쪽은 체력이 남아 있다");
    }

    // 회귀: 수신 필터의 누적 한도(maxbytes 1MB) 때문에 60Hz 상태를 약 20초(1,200개) 받으면 연결이 끊겼다.
    @Test
    void connectionSurvivesLongStateStream() throws Exception {
        int count = 6000; // 60Hz로 100초 분량, 누적 약 5MB
        try (ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName(Game.HOST))) {
            Socket socket = new Socket(Game.HOST, ss.getLocalPort());
            Connection sender = new Connection(ss.accept());
            CountDownLatch received = new CountDownLatch(count);
            AtomicBoolean closed = new AtomicBoolean();
            Connection receiver = new Connection(socket);
            receiver.start(new Connection.Listener() {
                @Override
                public void onMessage(Connection c, Msg msg) {
                    received.countDown();
                }

                @Override
                public void onClosed(Connection c) {
                    closed.set(true);
                }
            });
            sender.start(new Connection.Listener() {
                @Override
                public void onMessage(Connection c, Msg msg) {
                }

                @Override
                public void onClosed(Connection c) {
                }
            });
            Game.PlayerView p = new Game.PlayerView(0, "nova", 1, 2, 0, 1, 100, 100, 0,
                    List.of("basic", "fireball", "lance", "spark"), List.of(0, 0, 0, 0), List.of(1, 1, 1, 1), false, false);
            Game.ProjectileView pr = new Game.ProjectileView(0, "fireball", 1, 2, 3, 4, 5);
            for (int i = 0; i < count; i++) {
                sender.send(new Net.State(new Game.Snapshot(i, List.of(p, p), List.of(pr, pr, pr), List.of(), 1000, 0,
                        List.of())));
            }
            assertTrue(received.await(30, TimeUnit.SECONDS), "남은 메시지 " + received.getCount() + "개");
            assertFalse(closed.get(), "수신 중 연결이 끊김");
            sender.close();
            receiver.close();
        }
    }
}
