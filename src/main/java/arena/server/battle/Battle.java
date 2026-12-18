package arena.server.battle;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData.Skill;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Fighter.Status;
import arena.server.battle.character.Nazar;
import arena.server.battle.character.Nova;
import arena.server.battle.character.Oscar;
import arena.server.battle.character.Persephone;
import arena.server.battle.character.Ryuheon;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

// 전장 하나(네트워크 모름): 캐릭터 둘, 투사체, 시간차 기술, 궁극기 정지, 승패
// 판정 흐름: 기술이 모양(Hitbox 원·사각형·선)을 정함 → 상대 몸통과 겹치면 damage()
public final class Battle {

    // 시간 지연 처리 하나: 보여 줄 이펙트 + 시간이 다 되면 할 일 (예고선·조준선·잠깐 보이는 타격 그림)
    private static final class Timer {
        final Game.EffectView look; // null = 안 보임
        final Runnable done;
        final double total;
        double left;

        Timer(Game.EffectView look, double ms, Runnable done) {
            this.look = look;
            this.total = ms;
            this.left = ms;
            this.done = done;
        }

        // 지금 진행도를 넣은 이펙트
        Game.EffectView now() {
            float t = (float) (1 - left / total);
            return new Game.EffectView(look.kind(), look.owner(), look.x(), look.y(), look.x2(), look.y2(), look.size(), t);
        }
    }

    // 궁극기 컷인 하나
    private static final class Cutin {
        final int slot;
        int ageMs; // 뜬 뒤 지난 ms

        Cutin(int slot) {
            this.slot = slot;
        }
    }

    // 전장 위 한 점(또는 방향)
    public record Point(double x, double y) {
    }

    // 한 진영의 y 범위
    public record Half(double top, double bottom) {
        public double height() {
            return bottom - top;
        }
    }

    private record Event(Net.Event msg, boolean secret) { // secret = 숨은 캐릭터의 기술(상대에겐 안 보냄)
    }

    public final Random random;
    private final Fighter[] fighters;
    private final List<Projectile> projectiles = new ArrayList<>();
    private final List<Timer> timers = new ArrayList<>();
    private final List<Cutin> cutins = new ArrayList<>();
    private final List<Event> events = new ArrayList<>();
    private double freezeLeft;
    private double elapsed;
    private int winner = -2; // -2 = 진행 중, -1 = 무승부

    public Battle(GameData data, Net.Loadout a, Net.Loadout b, long seed) {
        this.random = new Random(seed);
        fighters = new Fighter[]{create(data, 0, a), create(data, 1, b)};
    }

    // 캐릭터 id → 캐릭터 클래스
    private static Fighter create(GameData data, int slot, Net.Loadout l) {
        return switch (l.characterId()) {
            case "nova" -> new Nova(slot, data, l);
            case "ryuheon" -> new Ryuheon(slot, data, l);
            case "oscar_crucia" -> new Oscar(slot, data, l);
            case "persephone" -> new Persephone(slot, data, l);
            default -> new Nazar(slot, data, l);
        };
    }

    public Fighter opponent(Fighter f) {
        return fighters[1 - f.slot];
    }

    public void input(int slot, int keys) {
        fighters[slot].input(keys);
    }

    public boolean finished() {
        return winner != -2;
    }

    public int winner() {
        return winner;
    }

    public int timeLeftMs() {
        return (int) Math.max(0, Game.MATCH_MS - elapsed);
    }

    // 한 틱 진행 (궁극기 정지 중이면 정지 처리만)
    public void tick(double dtMs) {
        if (finished()) return;
        if (freezeLeft > 0) {
            tickFrozen(dtMs);
            return;
        }
        elapsed += dtMs;

        // 캐릭터 행동, 상태 효과 시간
        for (Fighter f : fighters) f.act(dtMs, this);
        for (Fighter f : fighters) f.tickStatuses(dtMs, this);

        // 시간이 다 된 지연 처리 실행
        for (Timer t : List.copyOf(timers)) {
            t.left -= dtMs;
            if (t.left > 0) continue;
            timers.remove(t);
            if (t.done != null) t.done.run();
        }

        // 투사체 이동·적중, 승패 판정
        projectiles.removeIf(p -> !p.tick(dtMs / 1000, this));
        checkFinish();
    }

    // 궁극기 정지: 시간·기술은 멈추고 궁극기만 쓸 수 있음
    private void tickFrozen(double dtMs) {
        freezeLeft -= dtMs;
        for (Cutin c : cutins) c.ageMs += (int) dtMs;
        for (Fighter f : fighters) f.tryUltimate(this);
        if (freezeLeft <= 0) cutins.clear();
    }

    // 승패 판정: 쓰러짐 → 시간 종료
    private void checkFinish() {
        boolean down0 = fighters[0].hp() <= 0;
        boolean down1 = fighters[1].hp() <= 0;
        if (down0 && down1) winner = -1;
        else if (down0) winner = 1;
        else if (down1) winner = 0;
        else if (elapsed >= Game.MATCH_MS) winner = moreHp();
    }

    // 시간 종료: 체력이 많은 쪽, 같으면 무승부
    private int moreHp() {
        int diff = fighters[0].hp() - fighters[1].hp();
        if (diff == 0) return -1;
        return diff > 0 ? 0 : 1;
    }

    // 기권·끊김
    public void forfeit(int loser) {
        winner = 1 - loser;
    }

    // 기술 사용 사건, 궁극기면 정지 + 컷인
    public void skillUsed(Fighter f, Skill s, boolean ultimate) {
        events.add(new Event(new Net.Event(Game.EventType.SKILL_USED, f.slot, s.id(), (float) f.x(), (float) f.y()),
                f.hidden()));
        if (!ultimate) return;
        freezeLeft = Game.ULT_FREEZE_MS; // 둘 다 쓰면 다시 채움
        cutins.add(new Cutin(f.slot));
    }

    // 이펙트를 ms 동안만 보여 줌
    public void effect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size, double ms) {
        warn(kind, owner, x, y, x2, y2, size, ms, null);
    }

    // 예고 그림을 ms 동안 보여 준 뒤 then(시간은 궁극기 정지 중엔 멈춤)
    public void warn(EffectKind kind, int owner, double x, double y, double x2, double y2, double size, double ms,
                     Runnable then) {
        Game.EffectView look = kind == null ? null : new Game.EffectView(kind, owner, (float) x, (float) y,
                (float) x2, (float) y2, (float) size, 0);
        timers.add(new Timer(look, ms, then));
    }

    // ms 뒤 then (안 보이는 지연 처리)
    public void later(double ms, Runnable then) {
        warn(null, 0, 0, 0, 0, 0, 0, ms, then);
    }

    // 피해 처리 순서: 받는 피해 증가 → 나자르 실 감소 → 결계·보호막·체력 깎기 (0 이하면 맞은 표시 없음)
    public void damage(Fighter from, Fighter to, String skillId, int amount, double x, double y) {
        if (to.hp() <= 0) return;
        int dealt = (int) Math.round(amount * (1 + to.value(Status.VULNERABLE)));
        dealt = to.incoming(from, skillId, dealt, this);
        if (dealt <= 0) return;
        to.takeDamage(dealt);
        Game.EventType type = to.hp() <= 0 ? Game.EventType.DEFEATED : Game.EventType.HIT;
        events.add(new Event(new Net.Event(type, to.slot, skillId, (float) x, (float) y), false));
    }

    // 상대 위치. 숨었으면 상대 진영 안 무작위
    public Point targetPoint(Fighter shooter) {
        Fighter t = opponent(shooter);
        if (!t.hidden()) return new Point(t.x(), t.y());
        Half half = enemyHalf(shooter);
        double x = Game.BODY_HALF_W + random.nextDouble() * (Game.FIELD_W - 2 * Game.BODY_HALF_W);
        return new Point(x, half.top() + random.nextDouble() * half.height());
    }

    // 상대 진영 y 범위
    public Half enemyHalf(Fighter f) {
        double middle = Game.FIELD_H / 2.0;
        return f.slot == 0 ? new Half(0, middle) : new Half(middle, Game.FIELD_H);
    }

    // 상대 진영 쪽 벽 y
    public double enemyWall(Fighter f) {
        return f.slot == 0 ? 0 : Game.FIELD_H;
    }

    // 카드 투사체: 정면으로 count 발 부채꼴 (count 없으면 1발)
    void fireProjectiles(Fighter f, Skill s) {
        int count = Math.max(1, (int) s.get("count"));
        double spread = Math.toRadians(s.get("spreadDegrees"));
        for (int i = 0; i < count; i++) {
            double a = count == 1 ? 0 : -spread / 2 + spread * i / (count - 1);
            double dx = Math.sin(a) * Game.sign(f.slot);
            double dy = Math.cos(a) * f.forward();
            projectiles.add(new Projectile(f, s, f.x(), f.y() + dy * Game.BODY_HALF_H, dx * s.get("speed"), dy * s.get("speed")));
        }
    }

    // 이번 틱 사건(숨은 쪽 기술은 본인에게만), 보낸 뒤 비움
    public List<Net.Event> takeEvents(int viewer) {
        List<Net.Event> out = new ArrayList<>();
        for (Event e : events) {
            if (!e.secret() || e.msg().slot() == viewer) out.add(e.msg());
        }
        return out;
    }

    // 이번 틱 사건 비우기 (두 사람에게 다 보낸 뒤)
    public void clearEvents() {
        events.clear();
    }

    // viewer 화면: 숨은 상대는 빠짐
    public Game.Snapshot snapshot(int viewer) {
        List<Game.PlayerView> players = new ArrayList<>();
        List<Game.EffectView> effects = new ArrayList<>();
        for (Fighter f : fighters) {
            if (f.hidden() && f.slot != viewer) continue;
            players.add(f.view());
        }
        for (Fighter f : fighters) {
            f.addEffects(effects, viewer, this);
            f.addStatusEffects(effects, viewer);
        }
        for (Timer t : timers) {
            if (t.look != null) effects.add(t.now());
        }

        // 투사체, 컷인
        List<Game.ProjectileView> shots = new ArrayList<>();
        for (Projectile p : projectiles) shots.add(p.view());
        List<Game.CutinView> cuts = new ArrayList<>();
        for (Cutin c : cutins) cuts.add(new Game.CutinView(c.slot, fighters[c.slot].info.id(), c.ageMs));
        return new Game.Snapshot(timeLeftMs(), (int) Math.max(0, freezeLeft), players, shots, effects, cuts);
    }

    // 남은 체력 [슬롯 0, 슬롯 1]
    public List<Integer> hpLeft() {
        return List.of(fighters[0].hp(), fighters[1].hp());
    }
}
