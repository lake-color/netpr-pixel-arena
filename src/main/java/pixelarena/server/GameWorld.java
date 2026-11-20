package pixelarena.server;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.EventType;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 서버 권위 게임 규칙. 이동·발사·충돌·피해·승패를 여기서만 판정한다.
// 스레드 안전하지 않다. Match가 동기화해서 호출한다.
final class GameWorld {

    // 피격 정보(로그용).
    record Hit(int attacker, int target, String skillId, int damage, int hpLeft) {
    }

    private static final class Player {
        final int slot;
        final GameData.Character character;
        final GameData.Skill[] abilities = new GameData.Skill[Ability.values().length]; // Ability 순서
        final double[] cooldownMs = new double[Ability.values().length];
        double x;
        double y;
        int hp;
        int heldMask;
        int pressedLatch; // 틱 사이에 눌렀다 뗀 짧은 입력도 놓치지 않도록
        double buffMs;    // 노바 궁극기 강화 남은 시간
        double hiddenMs;  // 류헌 궁극기 숨음 남은 시간

        Player(int slot, GameData data, Loadout loadout) {
            this.slot = slot;
            this.character = data.character(loadout.characterId());
            abilities[Ability.BASIC.ordinal()] = data.skill(character.basicAttackId());
            abilities[Ability.ULTIMATE.ordinal()] = data.skill(character.ultimateId());
            for (int i = 0; i < 3; i++) {
                abilities[Ability.SKILL_1.ordinal() + i] = data.skill(data.card(loadout.cardIds().get(i)).skillId());
            }
            x = Game.FIELD_WIDTH / 2.0;
            y = slot == 0 ? Game.FIELD_HEIGHT - Game.SPAWN_MARGIN : Game.SPAWN_MARGIN;
            hp = character.maxHp();
        }

        boolean empowered() {
            return buffMs > 0;
        }

        boolean hidden() {
            return hiddenMs > 0;
        }

        // 노바 궁극기 강화 비율(% / 100). 강화 중이 아니면 0.
        double buff(String key) {
            return empowered() ? abilities[Ability.ULTIMATE.ordinal()].param(key) / 100.0 : 0;
        }
    }

    // 노바 기본 공격: 생긴 순간 자리에 고정된 조준선.
    private static final class Aim {
        final int owner;
        final double x;
        final double y;
        final double totalMs;
        double leftMs;

        Aim(int owner, double x, double y, double delayMs) {
            this.owner = owner;
            this.x = x;
            this.y = y;
            this.totalMs = delayMs;
            this.leftMs = delayMs;
        }
    }

    // 류헌 기본 공격: 날아감 → 벽에 박힘 → 피격선 → 회수.
    private enum DaggerPhase { FLY, STUCK, LINE, RETURN }

    private static final class Dagger {
        final int owner;
        final double x;
        final double originY; // 던진 자리(회수 끝점)
        final int dir;        // 월드 y 진행 방향
        double y;             // 날아가는 위치 → 박힌 벽 위치
        double returnY;       // 돌아오는 비도의 지금 위치
        DaggerPhase phase = DaggerPhase.FLY;
        double leftMs;
        double totalMs;
        boolean flyHit;
        boolean returnHit;

        Dagger(int owner, double x, double y, int dir) {
            this.owner = owner;
            this.x = x;
            this.y = y;
            this.originY = y;
            this.dir = dir;
        }

        void enter(DaggerPhase next, double ms) {
            phase = next;
            leftMs = ms;
            totalMs = ms;
        }
    }

    // 잠깐 보였다 사라지는 표시(레이저, 타격 이펙트).
    private static final class Flash {
        final EffectKind kind;
        final int owner;
        final double x;
        final double y;
        final double x2;
        final double y2;
        final double size;
        final double totalMs;
        double leftMs;

        Flash(EffectKind kind, int owner, double x, double y, double x2, double y2, double size, double ms) {
            this.kind = kind;
            this.owner = owner;
            this.x = x;
            this.y = y;
            this.x2 = x2;
            this.y2 = y2;
            this.size = size;
            this.totalMs = ms;
            this.leftMs = ms;
        }
    }

    private static final double LASER_MS = 300;        // 격발 뒤 레이저가 남는 시간, 임시값
    private static final double BLAST_MS = 300;        // 임시값
    private static final double HIT_MS = 300;          // 류헌 적중·베기 이펙트, 임시값
    private static final double STRIKE_MS = 450;       // 류헌 궁극기 이펙트, 임시값
    private static final double STRIKE_LONG_MS = 1500; // 그중 오래 남아 도는 칸, 임시값

    private static final class Projectile {
        final int owner;
        final GameData.Skill skill;
        double x;
        double y;
        final double vx;
        final double vy;
        double traveled;

        Projectile(int owner, GameData.Skill skill, double x, double y, double vx, double vy) {
            this.owner = owner;
            this.skill = skill;
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
        }
    }

    private final Player[] players;
    private final List<Projectile> projectiles = new ArrayList<>();
    private final List<Aim> aims = new ArrayList<>();
    private final List<Dagger> daggers = new ArrayList<>();
    private final List<Flash> flashes = new ArrayList<>();
    private final List<int[]> cutins = new ArrayList<>(); // {slot, ageMs}
    private double freezeMs;
    private final List<Hit> hits = new ArrayList<>();
    private boolean finished;
    private int winner = -1;
    private String finishReason = "";
    private double elapsedMs;

    // loadouts[slot]. 서버가 미리 검증한 값만 넘긴다.
    GameWorld(GameData data, Loadout slot0, Loadout slot1) {
        players = new Player[]{new Player(0, data, slot0), new Player(1, data, slot1)};
    }

    void input(int slot, int mask) {
        Player p = players[slot];
        p.pressedLatch |= mask & ~p.heldMask;
        p.heldMask = mask;
    }

    // 한 틱 진행. 이번 틱에 일어난 사건을 돌려준다.
    List<Net.Event> tick(double dtMs) {
        List<Net.Event> events = new ArrayList<>();
        hits.clear();
        if (finished) {
            return events;
        }
        if (freezeMs > 0) {
            // 궁극기 정지: 아무것도 움직이지 않는다. 궁극기만 쓸 수 있다(쓰면 정지 시간을 다시 채움).
            freezeMs -= dtMs;
            for (int[] c : cutins) {
                c[1] += (int) Math.round(dtMs);
            }
            for (Player p : players) {
                if (Action.ULTIMATE.isIn(p.heldMask | p.pressedLatch)) {
                    tryUse(p, Ability.ULTIMATE, events);
                }
                p.pressedLatch = 0;
            }
            if (freezeMs <= 0) {
                freezeMs = 0;
                cutins.clear();
            }
            return events;
        }
        elapsedMs += dtMs;
        double dt = dtMs / 1000.0;
        for (Player p : players) {
            move(p, dt);
            useAbilities(p, dtMs, events);
            p.pressedLatch = 0;
        }
        for (Player p : players) {
            p.buffMs = Math.max(0, p.buffMs - dtMs);
            if (p.hidden()) {
                p.hiddenMs = Math.max(0, p.hiddenMs - dtMs);
                if (!p.hidden()) {
                    strike(p, events);
                }
            }
        }
        for (Flash f : flashes) {
            f.leftMs -= dtMs;
        }
        flashes.removeIf(f -> f.leftMs <= 0);
        updateAims(dtMs, events);
        updateDaggers(dt, dtMs, events);
        moveProjectiles(dt, events);
        checkFinish(events);
        return events;
    }

    private void move(Player p, double dt) {
        int mask = p.heldMask;
        // 화면 기준 방향을 월드 방향으로 바꾸는 일은 여기서 한 번만 한다.
        double vx = (Action.MOVE_RIGHT.isIn(mask) ? 1 : 0) - (Action.MOVE_LEFT.isIn(mask) ? 1 : 0);
        double vy = (Action.MOVE_DOWN.isIn(mask) ? 1 : 0) - (Action.MOVE_UP.isIn(mask) ? 1 : 0);
        if (vx == 0 && vy == 0) {
            return;
        }
        double len = Math.hypot(vx, vy);
        double step = p.character.moveSpeed() * (1 + p.buff("moveSpeedPercent")) * dt * 5;
        int sign = Game.viewSign(p.slot);
        p.x = clamp(p.x + vx / len * sign * step, Game.BODY_HALF_W, Game.FIELD_WIDTH - Game.BODY_HALF_W);
        p.y = clamp(p.y + vy / len * sign * step, Game.BODY_HALF_H, Game.FIELD_HEIGHT - Game.BODY_HALF_H);
    }

    private void useAbilities(Player p, double dtMs, List<Net.Event> events) {
        for (Ability a : Ability.values()) {
            int i = a.ordinal();
            p.cooldownMs[i] = Math.max(0, p.cooldownMs[i] - dtMs);
            // 기본 공격은 쿨타임마다 자동 발사, 나머지는 키 입력 시 발사.
            boolean wants = a.action == null || a.action.isIn(p.heldMask | p.pressedLatch);
            if (wants) {
                tryUse(p, a, events);
            }
        }
    }

    private void tryUse(Player p, Ability a, List<Net.Event> events) {
        int i = a.ordinal();
        // 숨은 동안(류헌 궁극기)은 기본 공격이 나가지 않는다. 던지는 순간 위치가 드러나므로.
        if (p.hp <= 0 || p.cooldownMs[i] > 0 || (a == Ability.BASIC && p.hidden())) {
            return;
        }
        GameData.Skill skill = p.abilities[i];
        if (!use(p, skill)) {
            return;
        }
        double cooldown = skill.cooldownMs();
        if (a == Ability.BASIC) {
            cooldown *= 1 - p.buff("basicCooldownPercent");
        }
        p.cooldownMs[i] = cooldown;
        events.add(new Net.Event(EventType.ABILITY_USED, p.slot, skill.id(), (float) p.x, (float) p.y));
        if (a == Ability.ULTIMATE) {
            cutins.removeIf(c -> c[0] == p.slot);
            cutins.add(new int[]{p.slot, 0});
            freezeMs = Game.ULT_FREEZE_MS;
        }
    }

    // 기술 사용. false면 이번에는 쓰지 않는다(쿨타임도 돌지 않고 다음 틱에 다시 시도).
    private boolean use(Player p, GameData.Skill skill) {
        Player target = players[1 - p.slot];
        switch (skill.id()) {
            case "nova_basic" -> {
                // 상대 위치를 받지 못하면(숨음) 조준선을 만들 수 없다.
                if (target.hidden() || target.hp <= 0) {
                    return false;
                }
                aims.add(new Aim(p.slot, target.x, target.y, skill.param("aimDelayMs")));
            }
            case "nova_ult" -> p.buffMs = skill.param("durationMs");
            case "ryuheon_basic" -> {
                int dir = Game.forwardY(p.slot);
                daggers.add(new Dagger(p.slot, p.x, p.y + dir * Game.BODY_HALF_H, dir));
            }
            case "ryuheon_ult" -> p.hiddenMs = skill.param("durationMs");
            default -> fire(p, skill);
        }
        return true;
    }

    private void updateAims(double dtMs, List<Net.Event> events) {
        Iterator<Aim> it = aims.iterator();
        while (it.hasNext()) {
            Aim aim = it.next();
            aim.leftMs -= dtMs;
            if (aim.leftMs > 0) {
                continue;
            }
            it.remove();
            Player nova = players[aim.owner];
            GameData.Skill basic = nova.abilities[Ability.BASIC.ordinal()];
            double radius = basic.radius() * (1 + nova.buff("basicRadiusPercent"));
            int damage = (int) Math.round(basic.damage() * (1 + nova.buff("basicDamagePercent")));
            double gunY = nova.y + Game.forwardY(nova.slot) * Game.BODY_HALF_H;
            flashes.add(new Flash(EffectKind.NOVA_LASER, nova.slot, nova.x, gunY, aim.x, aim.y, 0, LASER_MS));
            flashes.add(new Flash(nova.empowered() ? EffectKind.NOVA_BLAST_EMPOWERED : EffectKind.NOVA_BLAST,
                    nova.slot, aim.x, aim.y, aim.x, aim.y, radius, BLAST_MS));
            Player target = players[1 - nova.slot];
            if (circleHits(aim.x, aim.y, radius, target)) {
                damage(nova.slot, target, basic.id(), damage, aim.x, aim.y, events);
            }
        }
    }

    private void updateDaggers(double dt, double dtMs, List<Net.Event> events) {
        Iterator<Dagger> it = daggers.iterator();
        while (it.hasNext()) {
            Dagger d = it.next();
            GameData.Skill skill = players[d.owner].abilities[Ability.BASIC.ordinal()];
            Player target = players[1 - d.owner];
            if (d.phase == DaggerPhase.FLY) {
                d.y += d.dir * skill.speed() * dt;
                double wall = d.dir < 0 ? 0 : Game.FIELD_HEIGHT;
                if ((wall - d.y) * d.dir <= 0) {
                    d.y = wall;
                    d.enter(DaggerPhase.STUCK, skill.param("stuckMs"));
                } else if (!d.flyHit && circleHits(d.x, d.y, skill.radius(), target)) {
                    d.flyHit = true; // 맞혀도 벽까지 계속 날아간다
                    damage(d.owner, target, skill.id(), skill.damage(), d.x, d.y, events);
                    flashes.add(new Flash(EffectKind.RYUHEON_HIT, d.owner, d.x, d.y, d.x, d.y, 0, HIT_MS));
                }
                continue;
            }
            if (d.phase == DaggerPhase.RETURN) {
                // 피격선을 따라 날아갈 때와 같은 속도로 돌아온다. 지나간 구간(폭 lineWidth 직사각형)에 상대가 있으면 피해.
                double before = d.returnY;
                d.returnY -= d.dir * skill.speed() * dt;
                boolean arrived = (d.originY - d.returnY) * -d.dir <= 0;
                if (arrived) {
                    d.returnY = d.originY;
                }
                double top = Math.min(before, d.returnY);
                double bottom = Math.max(before, d.returnY);
                if (!d.returnHit && target.hp > 0
                        && Math.abs(target.x - d.x) <= skill.param("lineWidth") / 2 + Game.BODY_HALF_W
                        && target.y + Game.BODY_HALF_H >= top && target.y - Game.BODY_HALF_H <= bottom) {
                    d.returnHit = true;
                    damage(d.owner, target, skill.id(), (int) skill.param("returnDamage"), target.x, target.y,
                            events);
                    flashes.add(new Flash(EffectKind.RYUHEON_SLASH, d.owner, target.x, target.y, d.x,
                            target.y - d.dir, 0, HIT_MS));
                    flashes.add(new Flash(EffectKind.RYUHEON_HIT, d.owner, target.x, target.y, target.x, target.y, 0,
                            HIT_MS));
                }
                if (arrived) {
                    it.remove();
                }
                continue;
            }
            d.leftMs -= dtMs;
            if (d.leftMs > 0) {
                continue;
            }
            switch (d.phase) {
                case STUCK -> d.enter(DaggerPhase.LINE, skill.param("lineMs"));
                default -> { // LINE 끝 → 회수 시작
                    d.returnY = d.y;
                    d.enter(DaggerPhase.RETURN, 0);
                }
            }
        }
    }

    // 류헌 궁극기: 숨음이 끝나는 순간 상대 쪽 전장을 3×3으로 나눈 각 칸 중심에 원형 피해. 여러 곳에 걸쳐도 한 번만 맞는다.
    private void strike(Player p, List<Net.Event> events) {
        GameData.Skill ult = p.abilities[Ability.ULTIMATE.ordinal()];
        Player target = players[1 - p.slot];
        double cellW = Game.FIELD_WIDTH / 3.0;
        double cellH = Game.FIELD_HEIGHT / 2.0 / 3.0;
        double top = p.slot == 0 ? 0 : Game.FIELD_HEIGHT / 2.0; // 슬롯 0의 상대 진영은 위쪽 절반
        boolean hit = false;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                double cx = cellW * (col + 0.5);
                double cy = top + cellH * (row + 0.5);
                double ms = Game.ryuheonStrikeLingers(row * 3 + col) ? STRIKE_LONG_MS : STRIKE_MS;
                flashes.add(new Flash(EffectKind.RYUHEON_STRIKE, p.slot, cx, cy, cx, cy, ult.radius(), ms));
                if (!hit && circleHits(cx, cy, ult.radius(), target)) {
                    hit = true;
                    damage(p.slot, target, ult.id(), ult.damage(), cx, cy, events);
                }
            }
        }
    }

    private void damage(int attacker, Player target, String skillId, int amount, double x, double y,
                        List<Net.Event> events) {
        if (target.hp <= 0) {
            return;
        }
        target.hp = Math.max(0, target.hp - amount);
        hits.add(new Hit(attacker, target.slot, skillId, amount, target.hp));
        events.add(new Net.Event(EventType.HIT, target.slot, skillId, (float) x, (float) y));
    }

    // 원과 몸통 사각형이 겹치는가: 사각형에서 원 중심까지 가장 가까운 거리 ≤ 반지름.
    private static boolean circleHits(double x, double y, double radius, Player target) {
        if (target.hp <= 0) {
            return false;
        }
        double dx = x - clamp(x, target.x - Game.BODY_HALF_W, target.x + Game.BODY_HALF_W);
        double dy = y - clamp(y, target.y - Game.BODY_HALF_H, target.y + Game.BODY_HALF_H);
        return dx * dx + dy * dy <= radius * radius;
    }

    // 캐릭터 위치에서 정면(상대 진영 방향)으로 발사. count가 2 이상이면 부채꼴.
    private void fire(Player p, GameData.Skill skill) {
        double base = Math.atan2(Game.forwardY(p.slot), 0);
        int count = Math.max(1, skill.count());
        double spread = Math.toRadians(skill.spreadDegrees());
        for (int k = 0; k < count; k++) {
            double angle = base + (count == 1 ? 0 : -spread / 2 + spread * k / (count - 1));
            double dx = Math.cos(angle);
            double dy = Math.sin(angle);
            double r = Game.BODY_HALF_H; // 몸통 앞쪽 끝에서 나간다
            projectiles.add(new Projectile(p.slot, skill, p.x + dx * r, p.y + dy * r,
                    dx * skill.speed(), dy * skill.speed()));
        }
    }

    private void moveProjectiles(double dt, List<Net.Event> events) {
        Iterator<Projectile> it = projectiles.iterator();
        while (it.hasNext()) {
            Projectile pr = it.next();
            pr.x += pr.vx * dt;
            pr.y += pr.vy * dt;
            pr.traveled += pr.skill.speed() * dt;
            Player target = players[1 - pr.owner];
            if (circleHits(pr.x, pr.y, pr.skill.radius(), target)) {
                damage(pr.owner, target, pr.skill.id(), pr.skill.damage(), pr.x, pr.y, events);
                it.remove();
            } else if (pr.traveled >= pr.skill.range() || outOfField(pr)) {
                it.remove();
            }
        }
    }

    // 승리 조건: 단판. 상대 체력 0이면 승리(동시에 0이면 무승부).
    // 3분이 지나도 안 끝나면 체력 많은 쪽 승리, 같으면 무승부.
    private void checkFinish(List<Net.Event> events) {
        boolean down0 = players[0].hp <= 0;
        boolean down1 = players[1].hp <= 0;
        if (down0 || down1) {
            finished = true;
            for (Player p : players) {
                if (p.hp <= 0) {
                    events.add(new Net.Event(EventType.DEFEATED, p.slot, "", (float) p.x, (float) p.y));
                }
            }
            winner = down0 && down1 ? -1 : (down0 ? 1 : 0);
            finishReason = winner < 0 ? "동시에 쓰러짐" : "상대 체력 0";
        } else if (elapsedMs + 1e-6 >= Game.MATCH_TIME_MS) { // 1e-6: 틱 시간(16.67ms) 누적 오차
            finished = true;
            int hp0 = players[0].hp;
            int hp1 = players[1].hp;
            winner = hp0 == hp1 ? -1 : (hp0 > hp1 ? 0 : 1);
            finishReason = "시간 종료 (체력 " + hp0 + " : " + hp1 + ")";
        }
    }

    boolean finished() {
        return finished;
    }

    String finishReason() {
        return finishReason;
    }

    int winner() {
        return winner;
    }

    List<Hit> lastHits() {
        return List.copyOf(hits);
    }

    // 모든 것을 담은 상태(테스트용).
    Game.Snapshot snapshot(long tick) {
        return snapshot(tick, -1);
    }

    // viewer 슬롯에게 보낼 상태. 숨은 상대(류헌 궁극기)는 위치를 아예 넣지 않는다.
    Game.Snapshot snapshot(long tick, int viewer) {
        List<Game.PlayerView> ps = new ArrayList<>();
        for (Player p : players) {
            if (viewer >= 0 && p.slot != viewer && p.hidden()) {
                continue;
            }
            List<String> ids = new ArrayList<>();
            List<Integer> left = new ArrayList<>();
            List<Integer> total = new ArrayList<>();
            for (Ability a : Ability.values()) {
                ids.add(p.abilities[a.ordinal()].id());
                left.add((int) Math.ceil(p.cooldownMs[a.ordinal()]));
                total.add(p.abilities[a.ordinal()].cooldownMs());
            }
            ps.add(new Game.PlayerView(p.slot, p.character.id(), (float) p.x, (float) p.y,
                    0, Game.forwardY(p.slot), p.hp, p.character.maxHp(), ids, left, total,
                    p.empowered(), p.hidden()));
        }
        List<Game.ProjectileView> prs = new ArrayList<>();
        for (Projectile pr : projectiles) {
            prs.add(new Game.ProjectileView(pr.owner, pr.skill.id(), (float) pr.x, (float) pr.y,
                    (float) pr.vx, (float) pr.vy, (float) pr.skill.radius()));
        }
        List<Game.EffectView> fx = new ArrayList<>();
        for (Aim a : aims) {
            Player nova = players[a.owner];
            double radius = nova.abilities[Ability.BASIC.ordinal()].radius() * (1 + nova.buff("basicRadiusPercent"));
            fx.add(effect(EffectKind.NOVA_AIM, a.owner, a.x, a.y, a.x, a.y, radius, 1 - a.leftMs / a.totalMs));
        }
        for (Dagger d : daggers) {
            double progress = d.totalMs > 0 ? 1 - d.leftMs / d.totalMs : 0;
            double width = players[d.owner].abilities[Ability.BASIC.ordinal()].param("lineWidth");
            switch (d.phase) {
                case FLY -> fx.add(effect(EffectKind.RYUHEON_DAGGER, d.owner, d.x, d.y, d.x, d.y + d.dir, 0, 0));
                case STUCK -> fx.add(effect(EffectKind.RYUHEON_STUCK, d.owner, d.x, d.y, d.x, d.y + d.dir, 0,
                        progress));
                case LINE -> {
                    fx.add(effect(EffectKind.RYUHEON_LINE, d.owner, d.x, d.y, d.x, d.originY, width, progress));
                    fx.add(effect(EffectKind.RYUHEON_STUCK, d.owner, d.x, d.y, d.x, d.y + d.dir, 0, progress));
                }
                case RETURN -> {
                    // 남은 피격선(지금 위치 ~ 던진 자리)과 돌아오는 비도
                    fx.add(effect(EffectKind.RYUHEON_LINE, d.owner, d.x, d.returnY, d.x, d.originY, width, 1));
                    fx.add(effect(EffectKind.RYUHEON_RETURN, d.owner, d.x, d.returnY, d.x, d.originY, width, 0));
                }
            }
        }
        for (Flash f : flashes) {
            fx.add(effect(f.kind, f.owner, f.x, f.y, f.x2, f.y2, f.size, 1 - f.leftMs / f.totalMs));
        }
        List<Game.CutinView> cuts = new ArrayList<>();
        for (int[] c : cutins) {
            cuts.add(new Game.CutinView(c[0], players[c[0]].character.id(), c[1]));
        }
        int timeLeft = (int) Math.max(0, Math.ceil(Game.MATCH_TIME_MS - elapsedMs));
        return new Game.Snapshot(tick, ps, prs, fx, timeLeft, (int) Math.ceil(freezeMs), cuts);
    }

    private static Game.EffectView effect(EffectKind kind, int owner, double x, double y, double x2, double y2,
                                          double size, double progress) {
        return new Game.EffectView(kind, owner, (float) x, (float) y, (float) x2, (float) y2, (float) size,
                (float) Math.max(0, Math.min(1, progress)));
    }

    private static boolean outOfField(Projectile pr) {
        double m = pr.skill.radius();
        return pr.x < -m || pr.y < -m || pr.x > Game.FIELD_WIDTH + m || pr.y > Game.FIELD_HEIGHT + m;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
