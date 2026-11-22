package pixelarena.server.battle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.EventType;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;
import pixelarena.server.battle.character.CharacterSkills;

// 서버 권위 전투 규칙(1:1 한 판). 이동·쿨타임·기술 사용·투사체·피해·승패를 판정한다.
// 캐릭터마다 다른 기본 공격·궁극기는 character/ 의 CharacterSkills 구현이 맡는다.
// 스레드 안전하지 않다. MatchSession이 동기화해서 호출한다.
public final class Battle {

    // 피격 정보(로그용).
    public record Hit(int attacker, int target, String skillId, int damage, int hpLeft) {
    }

    // 잠깐 보였다 사라지는 표시(레이저, 타격 이펙트).
    private static final class TimedEffect {
        final EffectKind kind;
        final int owner;
        final double x;
        final double y;
        final double x2;
        final double y2;
        final double size;
        final double totalMs;
        double leftMs;

        TimedEffect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size, double ms) {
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

    // 카드 스킬과 투사체 기술.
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

    private final Fighter[] fighters;
    private final Map<String, CharacterSkills> skillsById = new HashMap<>(); // 이 판에 나온 캐릭터만, 종류마다 하나
    private final List<CharacterSkills> updateOrder = new ArrayList<>();
    private final List<CharacterSkills> effectOrder = new ArrayList<>();
    private final List<Projectile> projectiles = new ArrayList<>();
    private final List<TimedEffect> timedEffects = new ArrayList<>();
    private final Random random;
    private final List<int[]> cutins = new ArrayList<>(); // {slot, ageMs}
    private double freezeMs;
    private final List<Hit> hits = new ArrayList<>();
    private List<Net.Event> events = new ArrayList<>(); // 이번 틱에 일어난 사건
    private boolean finished;
    private int winner = -1;
    private String finishReason = "";
    private double elapsedMs;

    // loadouts[slot]. 서버가 미리 검증한 값만 넘긴다.
    public Battle(GameData data, Loadout slot0, Loadout slot1) {
        this(data, slot0, slot1, new Random());
    }

    // random: 페르세포네 참격 기울기, 숨은 상대일 때 참격 위치(테스트에서 고정).
    public Battle(GameData data, Loadout slot0, Loadout slot1, Random random) {
        fighters = new Fighter[]{new Fighter(0, data, slot0), new Fighter(1, data, slot1)};
        this.random = random;
        for (Fighter f : fighters) {
            skillsById.computeIfAbsent(f.characterId(), CharacterSkills::create);
        }
        for (String id : CharacterSkills.UPDATE_ORDER) {
            if (skillsById.containsKey(id)) {
                updateOrder.add(skillsById.get(id));
            }
        }
        for (String id : CharacterSkills.EFFECT_ORDER) {
            if (skillsById.containsKey(id)) {
                effectOrder.add(skillsById.get(id));
            }
        }
        if (updateOrder.size() != skillsById.size() || effectOrder.size() != skillsById.size()) {
            throw new IllegalStateException("CharacterSkills 순서 목록에 없는 캐릭터: " + skillsById.keySet());
        }
    }

    // ===== 캐릭터 기술(character/)이 쓰는 기능 =====

    public Fighter fighter(int slot) {
        return fighters[slot];
    }

    public Fighter opponent(Fighter f) {
        return fighters[1 - f.slot];
    }

    public Random random() {
        return random;
    }

    // 잠깐 보였다 사라지는 이펙트를 남긴다.
    public void addTimedEffect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size,
                               double ms) {
        timedEffects.add(new TimedEffect(kind, owner, x, y, x2, y2, size, ms));
    }

    public void damage(int attacker, Fighter target, String skillId, int amount, double x, double y) {
        if (target.hp <= 0) {
            return;
        }
        target.hp = Math.max(0, target.hp - amount);
        hits.add(new Hit(attacker, target.slot, skillId, amount, target.hp));
        events.add(new Net.Event(EventType.HIT, target.slot, skillId, (float) x, (float) y));
    }

    // 캐릭터 위치에서 정면(상대 진영 방향)으로 발사. count가 2 이상이면 부채꼴.
    public void fireProjectile(Fighter p, GameData.Skill skill) {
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

    public static Game.EffectView effect(EffectKind kind, int owner, double x, double y, double x2, double y2,
                                         double size, double progress) {
        return new Game.EffectView(kind, owner, (float) x, (float) y, (float) x2, (float) y2, (float) size,
                (float) Math.max(0, Math.min(1, progress)));
    }

    // ===== 진행 =====

    public void input(int slot, int mask) {
        Fighter p = fighters[slot];
        p.pressedLatch |= mask & ~p.heldMask;
        p.heldMask = mask;
    }

    // 한 틱 진행. 이번 틱에 일어난 사건을 돌려준다.
    public List<Net.Event> tick(double dtMs) {
        events = new ArrayList<>();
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
            for (Fighter p : fighters) {
                if (Action.ULTIMATE.isIn(p.heldMask | p.pressedLatch)) {
                    tryUse(p, Ability.ULTIMATE);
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
        for (Fighter p : fighters) {
            move(p, dt);
            useAbilities(p, dtMs);
            p.pressedLatch = 0;
        }
        for (Fighter p : fighters) {
            if (p.tickStatuses(dtMs)) {
                skillsOf(p).onHiddenEnd(p, this);
            }
        }
        for (TimedEffect f : timedEffects) {
            f.leftMs -= dtMs;
        }
        timedEffects.removeIf(f -> f.leftMs <= 0);
        for (CharacterSkills s : updateOrder) {
            s.update(dt, dtMs, this);
        }
        moveProjectiles(dt);
        checkFinish();
        return events;
    }

    private CharacterSkills skillsOf(Fighter p) {
        return skillsById.get(p.characterId());
    }

    private void move(Fighter p, double dt) {
        int mask = p.heldMask;
        // 화면 기준 방향을 월드 방향으로 바꾸는 일은 여기서 한 번만 한다.
        double vx = (Action.MOVE_RIGHT.isIn(mask) ? 1 : 0) - (Action.MOVE_LEFT.isIn(mask) ? 1 : 0);
        double vy = (Action.MOVE_DOWN.isIn(mask) ? 1 : 0) - (Action.MOVE_UP.isIn(mask) ? 1 : 0);
        if ((vx == 0 && vy == 0) || p.rooted() || p.channeling()) { // 속박·행동 불가 중에는 움직이지 않는다
            return;
        }
        double len = Math.hypot(vx, vy);
        double slow = p.slowNow();
        double step = p.character.moveSpeed() * (1 + p.bonus("moveSpeedPercent")) * (1 - slow) * dt * Game.MOVE_SPEED_SCALE;
        int sign = Game.viewSign(p.slot);
        p.x = Hitbox.clamp(p.x + vx / len * sign * step, Game.BODY_HALF_W, Game.FIELD_WIDTH - Game.BODY_HALF_W);
        p.y = Hitbox.clamp(p.y + vy / len * sign * step, Game.BODY_HALF_H, Game.FIELD_HEIGHT - Game.BODY_HALF_H);
    }

    private void useAbilities(Fighter p, double dtMs) {
        for (Ability a : Ability.values()) {
            int i = a.ordinal();
            p.cooldownMs[i] = Math.max(0, p.cooldownMs[i] - dtMs);
            // 기본 공격은 쿨타임마다 자동 발사, 나머지는 키 입력 시 발사.
            boolean wants = a.action == null || a.action.isIn(p.heldMask | p.pressedLatch);
            if (wants) {
                tryUse(p, a);
            }
        }
    }

    private void tryUse(Fighter p, Ability a) {
        int i = a.ordinal();
        // 숨은 동안(류헌 궁극기)은 기본 공격이 나가지 않는다. 던지는 순간 위치가 드러나므로.
        // 행동 불가(페르세포네 궁극기 왕좌) 동안도 기본 공격이 멈춘다(임시 결정).
        if (p.hp <= 0 || p.cooldownMs[i] > 0 || (a == Ability.BASIC && (p.hidden() || p.channeling()))) {
            return;
        }
        GameData.Skill skill = p.abilities[i];
        if (!use(p, a, skill)) {
            return;
        }
        double cooldown = skill.cooldownMs();
        if (a == Ability.BASIC) {
            cooldown *= 1 - p.bonus("basicCooldownPercent");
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
    // 기본 공격·궁극기는 캐릭터 구현, 카드 스킬은 투사체.
    private boolean use(Fighter p, Ability a, GameData.Skill skill) {
        if (a == Ability.BASIC || a == Ability.ULTIMATE) {
            return skillsOf(p).use(p, a, skill, this);
        }
        fireProjectile(p, skill);
        return true;
    }

    private void moveProjectiles(double dt) {
        Iterator<Projectile> it = projectiles.iterator();
        while (it.hasNext()) {
            Projectile pr = it.next();
            pr.x += pr.vx * dt;
            pr.y += pr.vy * dt;
            pr.traveled += pr.skill.speed() * dt;
            Fighter target = fighters[1 - pr.owner];
            if (Hitbox.circle(pr.x, pr.y, pr.skill.radius(), target)) {
                damage(pr.owner, target, pr.skill.id(), pr.skill.damage(), pr.x, pr.y);
                it.remove();
            } else if (pr.traveled >= pr.skill.range() || outOfField(pr)) {
                it.remove();
            }
        }
    }

    private static boolean outOfField(Projectile pr) {
        double m = pr.skill.radius();
        return pr.x < -m || pr.y < -m || pr.x > Game.FIELD_WIDTH + m || pr.y > Game.FIELD_HEIGHT + m;
    }

    // 승리 조건: 단판. 상대 체력 0이면 승리(동시에 0이면 무승부).
    // 3분이 지나도 안 끝나면 체력 많은 쪽 승리, 같으면 무승부.
    private void checkFinish() {
        boolean down0 = fighters[0].hp <= 0;
        boolean down1 = fighters[1].hp <= 0;
        if (down0 || down1) {
            finished = true;
            for (Fighter p : fighters) {
                if (p.hp <= 0) {
                    events.add(new Net.Event(EventType.DEFEATED, p.slot, "", (float) p.x, (float) p.y));
                }
            }
            winner = down0 && down1 ? -1 : (down0 ? 1 : 0);
            finishReason = winner < 0 ? "동시에 쓰러짐" : "상대 체력 0";
        } else if (elapsedMs + 1e-6 >= Game.MATCH_TIME_MS) { // 1e-6: 틱 시간(16.67ms) 누적 오차
            finished = true;
            int hp0 = fighters[0].hp;
            int hp1 = fighters[1].hp;
            winner = hp0 == hp1 ? -1 : (hp0 > hp1 ? 0 : 1);
            finishReason = "시간 종료 (체력 " + hp0 + " : " + hp1 + ")";
        }
    }

    // ===== 결과 / 상태 =====

    public boolean finished() {
        return finished;
    }

    public String finishReason() {
        return finishReason;
    }

    public int winner() {
        return winner;
    }

    public List<Hit> lastHits() {
        return List.copyOf(hits);
    }

    // 모든 것을 담은 상태(테스트용).
    public Game.Snapshot snapshot(long tick) {
        return snapshot(tick, -1);
    }

    // viewer 슬롯에게 보낼 상태. 숨은 상대(류헌 궁극기)는 위치를 아예 넣지 않는다.
    public Game.Snapshot snapshot(long tick, int viewer) {
        List<Game.PlayerView> ps = new ArrayList<>();
        for (Fighter p : fighters) {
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
        // 클라이언트가 이 순서대로 겹쳐 그린다: 캐릭터 기술(EFFECT_ORDER) → 잠깐 보이는 이펙트.
        List<Game.EffectView> fx = new ArrayList<>();
        for (CharacterSkills s : effectOrder) {
            s.addEffects(fx, viewer, this);
        }
        for (TimedEffect f : timedEffects) {
            fx.add(effect(f.kind, f.owner, f.x, f.y, f.x2, f.y2, f.size, 1 - f.leftMs / f.totalMs));
        }
        List<Game.CutinView> cuts = new ArrayList<>();
        for (int[] c : cutins) {
            cuts.add(new Game.CutinView(c[0], fighters[c[0]].character.id(), c[1]));
        }
        int timeLeft = (int) Math.max(0, Math.ceil(Game.MATCH_TIME_MS - elapsedMs));
        return new Game.Snapshot(tick, ps, prs, fx, timeLeft, (int) Math.ceil(freezeMs), cuts);
    }
}
