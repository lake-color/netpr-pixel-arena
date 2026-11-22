package pixelarena.server.session;

import static pixelarena.server.ServerLog.log;

import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import pixelarena.common.Game;
import pixelarena.common.GameData;
import pixelarena.common.Net;
import pixelarena.server.GameWorld;

// 진행 중인 1:1 경기 한 판. 입력을 받아 GameWorld로 판정하고, 매 틱 상태를 두 클라이언트에 보낸다.
public final class MatchSession {
    private final int id;
    private final GameData data;
    private final ScheduledExecutorService ticker;
    private final ClientSession[] players;
    private final GameWorld world;
    private final int[] lastMask = new int[2];
    private final int[] damageDealt = new int[2];
    private ScheduledFuture<?> task;
    private long tick;
    private boolean over;

    private MatchSession(int id, GameData data, ScheduledExecutorService ticker, ClientSession slot0,
                         ClientSession slot1) {
        this.id = id;
        this.data = data;
        this.ticker = ticker;
        this.players = new ClientSession[]{slot0, slot1};
        this.world = new GameWorld(data, slot0.loadout(), slot1.loadout());
    }

    // 경기를 만들고 두 사람을 슬롯 0 / 1에 앉힌 뒤 시작한다.
    public static MatchSession begin(int id, GameData data, ScheduledExecutorService ticker, ClientSession a,
                                     ClientSession b) {
        MatchSession match = new MatchSession(id, data, ticker, a, b);
        a.slot = 0;
        b.slot = 1;
        a.match = match;
        b.match = match;
        match.start();
        return match;
    }

    private synchronized void start() {
        List<String> names = List.of(players[0].nickname(), players[1].nickname());
        for (int slot = 0; slot < 2; slot++) {
            players[slot].send(new Net.MatchStart(id, slot, names));
            players[slot].send(new Net.State(world.snapshot(0, slot)));
        }
        log("[매치#%d 시작] %s vs %s", id, describe(0), describe(1));
        long period = 1_000_000_000L / Game.TICK_RATE;
        task = ticker.scheduleAtFixedRate(this::safeTick, period, period, TimeUnit.NANOSECONDS);
    }

    private String describe(int slot) {
        Game.Loadout l = players[slot].loadout();
        StringBuilder cards = new StringBuilder();
        for (String id : l.cardIds()) {
            cards.append(cards.isEmpty() ? "" : ",").append(data.card(id).name());
        }
        return players[slot].nickname() + "(" + data.character(l.characterId()).name() + " / " + cards + ")";
    }

    synchronized void input(int slot, int mask) {
        if (over) {
            return;
        }
        if (mask != lastMask[slot]) {
            lastMask[slot] = mask;
            log("[입력] 매치#%d %s: %s", id, players[slot].nickname(), Game.Action.describe(mask));
        }
        world.input(slot, mask);
    }

    synchronized void surrender(int slot) {
        finish(1 - slot, players[slot].nickname() + " 기권");
    }

    synchronized void leave(int slot) {
        finish(1 - slot, players[slot].nickname() + " 연결 끊김");
    }

    private void safeTick() {
        try {
            tick();
        } catch (RuntimeException e) {
            log("[오류] 매치#%d 틱 처리 실패: %s", id, e);
            synchronized (this) {
                finish(-1, "서버 오류로 경기가 중단되었습니다.");
            }
        }
    }

    private synchronized void tick() {
        if (over) {
            return;
        }
        tick++;
        List<Net.Event> events = world.tick(1000.0 / Game.TICK_RATE);
        for (GameWorld.Hit h : world.lastHits()) {
            damageDealt[h.attacker()] += h.damage();
            log("[피격] 매치#%d %s → %s %s %d 피해 (남은 체력 %d)", id, players[h.attacker()].nickname(),
                    players[h.target()].nickname(), data.skill(h.skillId()).name(), h.damage(), h.hpLeft());
        }
        for (int slot = 0; slot < 2; slot++) {
            // 숨은 상대(류헌 궁극기)의 위치는 상태에도, 기술 사용 이벤트에도 넣지 않는다.
            Game.Snapshot snap = world.snapshot(tick, slot);
            for (Net.Event e : events) {
                boolean hiddenUse = e.type() == Game.EventType.ABILITY_USED && e.slot() != slot
                        && snap.player(e.slot()) == null;
                if (!hiddenUse) {
                    players[slot].send(e);
                }
            }
            players[slot].send(new Net.State(snap));
        }
        if (world.finished()) {
            finish(world.winner(), world.finishReason());
        }
    }

    private void finish(int winner, String reason) {
        if (over) {
            return;
        }
        over = true;
        if (task != null) {
            task.cancel(false);
        }
        Net.Result result = new Net.Result(winner, reason, List.of(damageDealt[0], damageDealt[1]));
        for (ClientSession c : players) {
            c.send(result);
            c.match = null;
        }
        log("[매치#%d 종료] %s · %s (피해량 %s %d / %s %d)", id,
                winner < 0 ? "무승부" : players[winner].nickname() + " 승리", reason,
                players[0].nickname(), damageDealt[0], players[1].nickname(), damageDealt[1]);
    }
}
