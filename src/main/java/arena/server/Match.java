package arena.server;

import arena.common.Connection;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Battle;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

// 경기 하나: 시작 연출 동안 기다린 뒤 60Hz 로 Battle 을 돌리고 상태(사건 포함)·결과를 보냄
// - Lobby 를 모름: 두 사람의 연결·닉네임·로드아웃만 받고, 자리 번호(Game.BOTTOM·TOP)로 구분
final class Match {
    private final Connection[] conns;
    private final List<String> names;
    private final List<Net.Loadout> loadouts;
    private final Battle battle;

    Match(GameData data, Connection[] conns, List<String> names, List<Net.Loadout> loadouts) {
        this.conns = conns;
        this.names = names;
        this.loadouts = loadouts;
        battle = new Battle(data, loadouts.get(0), loadouts.get(1), System.nanoTime());
    }

    // 시작 메시지 보내고 경기 스레드 시작
    void start() {
        List<String> chars = List.of(loadouts.get(0).characterId(), loadouts.get(1).characterId());
        String arena = Game.ARENAS.get(ThreadLocalRandom.current().nextInt(Game.ARENAS.size())); // 전장은 경기마다 무작위
        for (int i = 0; i < 2; i++) conns[i].send(new Net.MatchStart(i, names, chars, arena, Game.INTRO_MS));
        Thread t = new Thread(this::run, "match-" + names.get(0) + "-" + names.get(1));
        t.setDaemon(true);
        t.start();
    }

    // 키 입력 전달
    synchronized void input(int slot, int keys) {
        battle.input(slot, keys);
    }

    // 기권·끊김: 상대 승, 까닭 = "닉네임 기권", "닉네임 연결 끊김"
    synchronized void forfeit(int slot, String why) {
        battle.forfeit(slot, names.get(slot) + " " + why);
    }

    // 승패가 정해졌나
    synchronized boolean finished() {
        return battle.finished();
    }

    // 경기 스레드: 시작 연출 동안 기다린 뒤 60Hz 로 tick, 끝나면 결과
    private void run() {
        synchronized (this) { // 시작 연출 동안 보일 첫 상태
            for (int i = 0; i < 2; i++) conns[i].send(battle.state(i));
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

    // 한 틱: Battle 진행 → 두 사람에게 각자 볼 상태 보내기, true = 끝남
    private synchronized boolean tick() {
        battle.tick(1000.0 / Game.TICK_RATE);
        for (int i = 0; i < 2; i++) conns[i].send(battle.state(i));
        return battle.finished();
    }

    // 결과 보내기
    private void end() {
        Net.Result result = new Net.Result(battle.winner(), battle.reason(), battle.hpLeft());
        for (Connection c : conns) c.send(result);
        Server.log("경기 끝 " + (battle.winner() == Battle.DRAW ? "무승부" : names.get(battle.winner()) + " 승") + " (" + battle.reason() + ") 체력 " + battle.hpLeft());
    }
}
