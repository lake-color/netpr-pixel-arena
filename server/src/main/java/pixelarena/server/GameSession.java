package pixelarena.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import pixelarena.server.engine.GameWorld;
import pixelarena.server.engine.LoadoutValidator;
import pixelarena.server.engine.PlayerLoadout;
import pixelarena.server.engine.WorldEvent;
import pixelarena.shared.data.GameData;
import pixelarena.shared.model.LobbySlot;
import pixelarena.shared.protocol.Connection;
import pixelarena.shared.protocol.Message;
import pixelarena.shared.rules.GameRules;

/**
 * 1:1 게임 세션. 대기실(선택·준비) → 전투(틱 루프) → 종료 순으로 진행한다.
 *
 * <p>모든 공개 메서드는 {@code synchronized}이며, 네트워크 수신 스레드와 틱 스레드가
 * 같은 잠금으로 상태를 바꾼다. 송신은 {@link Connection#send}가 큐에 넣으므로 잠금 안에서 막히지 않는다.
 */
public final class GameSession {
    private static final Logger LOG = Logger.getLogger(GameSession.class.getName());
    private static final int SEATS = 2;

    public enum Phase { LOBBY, RUNNING, FINISHED }

    private final int id;
    private final GameData data;
    private final LoadoutValidator validator;
    private final ScheduledExecutorService scheduler;
    private final Consumer<GameSession> onEnded;

    private final Seat[] seats = new Seat[SEATS];
    private Phase phase = Phase.LOBBY;
    private GameWorld world;
    private ScheduledFuture<?> tickTask;
    private long tick;

    private static final class Seat {
        final Connection connection;
        final String name;
        String characterId = "";
        List<String> cardIds = List.of();
        boolean ready;

        Seat(Connection connection, String name) {
            this.connection = connection;
            this.name = name;
        }
    }

    GameSession(int id, GameData data, ScheduledExecutorService scheduler, Consumer<GameSession> onEnded) {
        this.id = id;
        this.data = data;
        this.validator = new LoadoutValidator(data);
        this.scheduler = scheduler;
        this.onEnded = onEnded;
    }

    public int id() {
        return id;
    }

    public synchronized Phase phase() {
        return phase;
    }

    synchronized boolean hasFreeSeat() {
        if (phase != Phase.LOBBY) {
            return false;
        }
        for (Seat s : seats) {
            if (s == null) {
                return true;
            }
        }
        return false;
    }

    /** 빈 자리에 앉히고 슬롯 번호를 돌려준다. 자리가 없으면 -1. */
    synchronized int join(Connection connection, String name) {
        if (phase != Phase.LOBBY) {
            return -1;
        }
        for (int slot = 0; slot < SEATS; slot++) {
            if (seats[slot] == null) {
                seats[slot] = new Seat(connection, name);
                connection.send(new Message.Welcome(id, slot));
                broadcastLobby();
                final int joined = slot;
                LOG.info(() -> "세션 " + id + ": " + name + " 참가 (슬롯 " + joined + ", " + connection.name() + ")");
                return slot;
            }
        }
        return -1;
    }

    synchronized void handle(int slot, Message message) {
        Seat seat = seats[slot];
        if (seat == null) {
            return;
        }
        switch (message) {
            case Message.SelectCharacter m -> {
                if (!requireLobby(seat)) {
                    return;
                }
                Optional<String> error = validator.validateCharacter(m.characterId());
                if (error.isPresent()) {
                    seat.connection.send(new Message.Error(error.get()));
                    return;
                }
                seat.characterId = m.characterId();
                seat.ready = false;
                broadcastLobby();
            }
            case Message.SelectCards m -> {
                if (!requireLobby(seat)) {
                    return;
                }
                Optional<String> error = validator.validateCards(m.cardIds());
                if (error.isPresent()) {
                    seat.connection.send(new Message.Error(error.get()));
                    return;
                }
                seat.cardIds = List.copyOf(m.cardIds());
                seat.ready = false;
                broadcastLobby();
            }
            case Message.Ready m -> {
                if (!requireLobby(seat)) {
                    return;
                }
                if (m.ready() && (seat.characterId.isEmpty() || seat.cardIds.size() != GameRules.CARD_SLOTS)) {
                    seat.connection.send(new Message.Error("캐릭터 1개와 스킬 카드 3장을 먼저 선택하세요."));
                    return;
                }
                seat.ready = m.ready();
                broadcastLobby();
                startIfAllReady();
            }
            case Message.Input m -> {
                // 세션 ID·슬롯이 연결 정보와 다르면 무시한다(다른 플레이어 입력 위조 방지).
                if (phase == Phase.RUNNING && m.sessionId() == id && m.slot() == slot) {
                    world.applyInput(slot, m.heldMask());
                }
            }
            default -> seat.connection.send(new Message.Error("지금 처리할 수 없는 메시지입니다."));
        }
    }

    synchronized void leave(int slot) {
        Seat seat = seats[slot];
        if (seat == null) {
            return;
        }
        seats[slot] = null;
        LOG.info(() -> "세션 " + id + ": 슬롯 " + slot + " 연결 종료");
        switch (phase) {
            case LOBBY -> {
                for (Seat s : seats) {
                    if (s != null) {
                        s.ready = false;
                    }
                }
                broadcastLobby();
                if (isEmpty()) {
                    end();
                }
            }
            case RUNNING -> {
                // 네트워크 끊김 처리 미결정 → 임시값: 남은 플레이어 승리로 즉시 종료.
                finish(1 - slot, "상대 플레이어의 연결이 끊겼습니다.");
            }
            case FINISHED -> {
                if (isEmpty()) {
                    end();
                }
            }
        }
    }

    private boolean requireLobby(Seat seat) {
        if (phase != Phase.LOBBY) {
            seat.connection.send(new Message.Error("이미 게임이 시작되었습니다."));
            return false;
        }
        return true;
    }

    private void startIfAllReady() {
        for (Seat s : seats) {
            if (s == null || !s.ready) {
                return;
            }
        }
        List<PlayerLoadout> loadouts = new ArrayList<>();
        for (int slot = 0; slot < SEATS; slot++) {
            loadouts.add(new PlayerLoadout(slot, seats[slot].characterId, seats[slot].cardIds));
        }
        world = new GameWorld(data, loadouts, GameRules.FACING_MODE);
        phase = Phase.RUNNING;
        tick = 0;
        broadcast(new Message.GameStart(id));
        broadcast(new Message.GameState(world.snapshot(id, tick)));
        long periodNanos = 1_000_000_000L / GameRules.TICK_RATE;
        tickTask = scheduler.scheduleAtFixedRate(this::tickSafely, periodNanos, periodNanos, TimeUnit.NANOSECONDS);
        LOG.info(() -> "세션 " + id + ": 전투 시작");
    }

    private void tickSafely() {
        try {
            tick();
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "세션 " + id + " 틱 처리 오류", e);
            synchronized (this) {
                finish(-1, "서버 오류로 경기가 중단되었습니다.");
            }
        }
    }

    private synchronized void tick() {
        if (phase != Phase.RUNNING) {
            return;
        }
        tick++;
        List<WorldEvent> events = world.tick(GameRules.tickMillis());
        for (WorldEvent e : events) {
            broadcast(new Message.GameEvent(id, e.type(), e.slot(), e.abilityId(), (float) e.x(), (float) e.y()));
        }
        if (tick % GameRules.SNAPSHOT_EVERY_N_TICKS == 0 || world.isFinished()) {
            broadcast(new Message.GameState(world.snapshot(id, tick)));
        }
        if (world.isFinished()) {
            finish(world.winnerSlot(), world.winnerSlot() < 0 ? "무승부" : "상대 체력 0");
        }
    }

    private void finish(int winnerSlot, String reason) {
        if (phase == Phase.FINISHED) {
            return;
        }
        phase = Phase.FINISHED;
        if (tickTask != null) {
            tickTask.cancel(false);
        }
        broadcast(new Message.GameResult(id, winnerSlot, reason));
        LOG.info(() -> "세션 " + id + ": 종료 (승자 슬롯 " + winnerSlot + ", " + reason + ")");
        if (isEmpty()) {
            end();
        }
    }

    private void end() {
        if (tickTask != null) {
            tickTask.cancel(false);
        }
        phase = Phase.FINISHED;
        onEnded.accept(this);
    }

    private boolean isEmpty() {
        for (Seat s : seats) {
            if (s != null) {
                return false;
            }
        }
        return true;
    }

    private void broadcastLobby() {
        List<LobbySlot> slots = new ArrayList<>();
        for (int slot = 0; slot < SEATS; slot++) {
            Seat s = seats[slot];
            slots.add(s == null
                    ? new LobbySlot(slot, false, "", "", List.of(), false)
                    : new LobbySlot(slot, true, s.name, s.characterId, s.cardIds, s.ready));
        }
        broadcast(new Message.LobbyState(id, slots));
    }

    private void broadcast(Message message) {
        for (Seat s : seats) {
            if (s != null) {
                s.connection.send(message);
            }
        }
    }
}
