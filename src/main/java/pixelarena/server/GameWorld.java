package pixelarena.server;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.Game.Action;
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
    }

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
        elapsedMs += dtMs;
        double dt = dtMs / 1000.0;
        for (Player p : players) {
            move(p, dt);
            useAbilities(p, dtMs, events);
            p.pressedLatch = 0;
        }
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
        double step = p.character.moveSpeed() * dt * 5;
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
            if (p.hp > 0 && p.cooldownMs[i] == 0 && wants) {
                GameData.Skill skill = p.abilities[i];
                fire(p, skill);
                p.cooldownMs[i] = skill.cooldownMs();
                events.add(new Net.Event(EventType.ABILITY_USED, p.slot, skill.id(), (float) p.x, (float) p.y));
            }
        }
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
            // 투사체(원)와 몸통 사각형이 겹치면 명중: 사각형에서 원 중심까지 가장 가까운 거리 ≤ 반지름.
            double dx = pr.x - clamp(pr.x, target.x - Game.BODY_HALF_W, target.x + Game.BODY_HALF_W);
            double dy = pr.y - clamp(pr.y, target.y - Game.BODY_HALF_H, target.y + Game.BODY_HALF_H);
            double reach = pr.skill.radius();
            if (target.hp > 0 && dx * dx + dy * dy <= reach * reach) {
                target.hp = Math.max(0, target.hp - pr.skill.damage());
                hits.add(new Hit(pr.owner, target.slot, pr.skill.id(), pr.skill.damage(), target.hp));
                events.add(new Net.Event(EventType.HIT, target.slot, pr.skill.id(), (float) pr.x, (float) pr.y));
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

    Game.Snapshot snapshot(long tick) {
        List<Game.PlayerView> ps = new ArrayList<>();
        for (Player p : players) {
            List<String> ids = new ArrayList<>();
            List<Integer> left = new ArrayList<>();
            List<Integer> total = new ArrayList<>();
            for (Ability a : Ability.values()) {
                ids.add(p.abilities[a.ordinal()].id());
                left.add((int) Math.ceil(p.cooldownMs[a.ordinal()]));
                total.add(p.abilities[a.ordinal()].cooldownMs());
            }
            ps.add(new Game.PlayerView(p.slot, p.character.id(), (float) p.x, (float) p.y,
                    0, Game.forwardY(p.slot), p.hp, p.character.maxHp(), ids, left, total));
        }
        List<Game.ProjectileView> prs = new ArrayList<>();
        for (Projectile pr : projectiles) {
            prs.add(new Game.ProjectileView(pr.owner, pr.skill.id(), (float) pr.x, (float) pr.y,
                    (float) pr.vx, (float) pr.vy, (float) pr.skill.radius()));
        }
        return new Game.Snapshot(tick, ps, prs);
    }

    private static boolean outOfField(Projectile pr) {
        double m = pr.skill.radius();
        return pr.x < -m || pr.y < -m || pr.x > Game.FIELD_WIDTH + m || pr.y > Game.FIELD_HEIGHT + m;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
