package arena.server;

import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Battle;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;

// 경기 하나: 시작 연출 동안 기다린 뒤 60Hz 로 Battle 을 돌리고 상태·사건·결과를 보냄
final class Match {
    private final Lobby.Player[] players;
    private final Battle battle;
    private final BiConsumer<Lobby.Player, Lobby.Player> onEnd;
    private String reason; // 끝난 까닭, null = 아직

    Match(GameData data, Lobby.Player a, Lobby.Player b, BiConsumer<Lobby.Player, Lobby.Player> onEnd) {
        players = new Lobby.Player[]{a, b};
        battle = new Battle(data, a.loadout, b.loadout, System.nanoTime());
        this.onEnd = onEnd;
        a.match = this;
        b.match = this;
    }

    // 시작 메시지 보내고 경기 스레드 시작
    void start() {
        List<String> names = List.of(players[0].nickname, players[1].nickname);
        List<String> chars = List.of(players[0].loadout.characterId(), players[1].loadout.characterId());
        String arena = Game.ARENAS.get(ThreadLocalRandom.current().nextInt(Game.ARENAS.size())); // 전장은 경기마다 무작위
        for (int i = 0; i < 2; i++) players[i].conn.send(new Net.MatchStart(i, names, chars, arena, Game.INTRO_MS));
        Thread t = new Thread(this::run, "match-" + names.get(0) + "-" + names.get(1));
        t.setDaemon(true);
        t.start();
    }

    private int slot(Lobby.Player p) {
        return players[0] == p ? 0 : 1;
    }

    // 키 입력 전달
    synchronized void input(Lobby.Player p, int keys) {
        battle.input(slot(p), keys);
    }

    // 기권·끊김: 상대 승
    synchronized void forfeit(Lobby.Player p, String why) {
        if (battle.finished()) return;
        reason = p.nickname + " " + why; // "닉네임 기권", "닉네임 연결 끊김"
        battle.forfeit(slot(p));
    }

    // 경기 스레드: 시작 연출 동안 기다린 뒤 60Hz 로 tick, 끝나면 결과
    private void run() {
        synchronized (this) { // 시작 연출 동안 보일 첫 상태
            for (int i = 0; i < 2; i++) players[i].conn.send(new Net.State(battle.snapshot(i)));
        }

        // 틱 반복 (시작 연출 동안은 기다리기만)
        long step = 1_000_000_000L / Game.TICK_RATE;
        long next = System.nanoTime() + Game.INTRO_MS * 1_000_000L;
        while (true) {
            long wait = next - System.nanoTime();
            if (wait > 0 && !finished()) { // 시작 연출 중 기권·끊김이면 바로 끝냄
                try {
                    Thread.sleep(Duration.ofNanos(Math.min(wait, 20_000_000L))); // 길어도 20ms 씩 자며 확인
                } catch (InterruptedException e) {
                    return;
                }
                continue;
            }
            next += step;
            if (tick()) break;
        }
        end();
    }

    private synchronized boolean finished() {
        return battle.finished();
    }

    // 한 틱: Battle 진행 → 사건·상태 보내기, true = 끝남
    private synchronized boolean tick() {
        battle.tick(1000.0 / Game.TICK_RATE);
        for (int i = 0; i < 2; i++) {
            for (Net.Event e : battle.takeEvents(i)) players[i].conn.send(e);
            players[i].conn.send(new Net.State(battle.snapshot(i)));
        }
        battle.clearEvents();
        if (battle.finished() && reason == null) reason = finishReason();
        return battle.finished();
    }

    // 끝난 까닭 글자
    private String finishReason() {
        List<Integer> hp = battle.hpLeft();
        if (hp.get(0) <= 0 && hp.get(1) <= 0) return "동시에 쓰러짐";
        if (hp.get(0) <= 0 || hp.get(1) <= 0) return "체력 0으로 쓰러짐";
        return "시간 종료";
    }

    // 결과 보내고 로비에 알림
    private void end() {
        int w = battle.winner();
        Net.Result result = new Net.Result(w, reason, battle.hpLeft());
        for (Lobby.Player p : players) p.conn.send(result);
        onEnd.accept(players[0], players[1]);
        Server.log("경기 끝 " + (w < 0 ? "무승부" : players[w].nickname + " 승") + " (" + reason + ") 체력 " + battle.hpLeft());
    }
}
