package arena.server.battle;

import arena.common.EffectKind;
import arena.common.Game.Action;
import arena.common.Game;
import arena.common.GameData.Skill;
import arena.common.GameData;
import arena.common.Net;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

// 전장 위 캐릭터 한 명의 공통 부분: 이동, 체력, 상태 효과, 기술 칸 5개(기본·카드 3·궁극기)
// - 캐릭터마다 다른 기본 공격·궁극기는 character/ 의 자식 클래스가 구현
public abstract class Fighter {
    public enum Status {
        ROOT, SLOW, VULNERABLE, HIDDEN, HASTE, SPEED_UP, BARRIER, EMPOWERED, CHANNELING
    }

    // 기술 칸 하나
    private static final class Slot {
        final Skill skill;
        double left; // 남은 쿨타임(ms)
        double total;

        Slot(Skill skill) {
            this.skill = skill;
        }
    }

    // 걸린 상태 하나
    private static final class Applied {
        double left; // 남은 ms
        double value; // 둔화·가속 비율, 결계 남은 양 …
        final double total; // 전체 ms(진행도 표시)

        Applied(double ms, double value) {
            this.left = ms;
            this.value = value;
            this.total = ms;
        }
    }

    public final int slot;
    public final GameData.Character info;
    private final Slot basic;
    private final List<Slot> cards = new ArrayList<>();
    private final Slot ult;
    private final Map<Status, Applied> statuses = new EnumMap<>(Status.class);
    private double x;
    private double y;
    private int hp;
    private int shield; // 페르세포네 궁극기 보호막
    private double castLeft = -1; // 기본 공격 발사까지 남은 ms, -1 = 시전 중 아님
    private int keys;
    private int tapped; // 틱 사이에 눌렀다 뗀 키

    protected Fighter(int slot, GameData data, Net.Loadout loadout) {
        this.slot = slot;
        this.info = data.character(loadout.characterId());
        basic = new Slot(data.skill(info.basic()));
        for (String id : loadout.cards()) cards.add(new Slot(data.skill(id)));
        ult = new Slot(data.skill(info.ultimate()));
        startCooldown(ult, Math.max(5000, ult.skill.get("startCooldownMs"))); // 궁극기는 빨라도 시작 5초 뒤부터
        x = Game.FIELD_W / 2.0;
        y = slot == 0 ? Game.FIELD_H - Game.SPAWN_MARGIN : Game.SPAWN_MARGIN;
        hp = info.maxHp();
    }

    // ===== 캐릭터마다 =====

    // 기본 공격(쿨타임마다 자동, castMs 가 있으면 그만큼 뒤에 불림)
    protected abstract void basicAttack(Battle b);

    protected abstract void ultimate(Battle b);

    // 받는 피해 바꾸기(나자르 실)
    protected int incoming(Fighter attacker, String skillId, int amount, Battle b) {
        return amount;
    }

    // 상태가 시간이 다 돼 끝남(류헌 숨음 끝)
    protected void statusEnded(Status s, Battle b) {
    }

    // 늘 떠 있는 이펙트(역장, 밤, 실 …)
    protected void addEffects(List<Game.EffectView> out, int viewer, Battle b) {
    }

    // ===== 상태 =====

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public int hp() {
        return hp;
    }

    public Skill basicSkill() {
        return basic.skill;
    }

    public Skill ultSkill() {
        return ult.skill;
    }

    // 손·총구 x: 내 화면 기준 오른쪽으로 dx
    public double handX(double dx) {
        return x + Game.sign(slot) * dx;
    }

    // 1 = 상대 쪽으로 가는 y 방향
    public int forward() {
        return -Game.sign(slot);
    }

    public void setShield(int amount) {
        shield = amount;
    }

    public void apply(Status s, double ms, double value) {
        Applied now = statuses.get(s);
        if (s == Status.ROOT && now != null && now.left > ms) return; // 속박은 긴 쪽
        if (s == Status.SLOW && now != null && now.left > ms) ms = now.left; // 둔화는 긴 시간 + 새 값
        statuses.put(s, new Applied(ms, value));
    }

    public void remove(Status s) {
        statuses.remove(s);
    }

    public boolean has(Status s) {
        return statuses.containsKey(s);
    }

    public double value(Status s) {
        Applied a = statuses.get(s);
        return a == null ? 0 : a.value;
    }

    public boolean hidden() {
        return has(Status.HIDDEN);
    }

    // ===== 매 틱 =====

    void input(int newKeys) {
        tapped |= newKeys & ~keys;
        keys = newKeys;
    }

    private boolean pressed(Action a) {
        return a.in(keys | tapped);
    }

    // 이동 → 쿨타임 → 기본 공격 → 카드 → 궁극기
    void act(double dtMs, Battle b) {
        move(dtMs / 1000);
        basic.left = Math.max(0, basic.left - dtMs);
        ult.left = Math.max(0, ult.left - dtMs);
        for (Slot c : cards) c.left = Math.max(0, c.left - dtMs);
        tickCast(dtMs, b);
        tryBasic(b);
        for (int i = 0; i < cards.size(); i++) {
            if (pressed(Action.CARDS.get(i))) tryCard(cards.get(i), b);
        }
        tryUltimate(b);
    }

    // 궁극기(정지 중에도 Battle 이 이것만 부름) + 이번 틱 누른 키 비우기
    void tryUltimate(Battle b) {
        if (pressed(Action.ULTIMATE) && hp > 0 && ult.left <= 0) {
            ultimate(b);
            startCooldown(ult, ult.skill.cooldownMs());
            b.skillUsed(this, ult.skill, true);
        }
        tapped = 0;
    }

    void tickStatuses(double dtMs, Battle b) {
        for (Status s : List.copyOf(statuses.keySet())) {
            if (s == Status.CHANNELING) continue; // 기술이 직접 끔
            Applied a = statuses.get(s);
            a.left -= dtMs;
            if (a.left > 0) continue;
            statuses.remove(s);
            statusEnded(s, b);
        }
    }

    private boolean canMove() {
        return !has(Status.ROOT) && !has(Status.CHANNELING);
    }

    private void move(double dt) {
        Battle.Point dir = direction();
        if (dir == null || !canMove()) return;
        double boost = 1 + value(Status.HASTE) + value(Status.SPEED_UP); // 질풍 카드, 노바 궁극기
        double speed = info.moveSpeed() * Game.MOVE_SPEED_SCALE * boost * (1 - value(Status.SLOW));
        push(dir.x() * speed * dt, dir.y() * speed * dt);
    }

    // 누르는 방향(월드 기준, 길이 1), 안 누르면 null
    private Battle.Point direction() {
        int right = axis(Action.RIGHT, Action.LEFT);
        int down = axis(Action.DOWN, Action.UP);
        if (right == 0 && down == 0) return null;
        double len = Math.hypot(right, down) * Game.sign(slot);
        return new Battle.Point(right / len, down / len);
    }

    // plus 만 누르면 1, minus 만 누르면 -1, 둘 다·안 누르면 0
    private int axis(Action plus, Action minus) {
        int v = 0;
        if (plus.in(keys)) v++;
        if (minus.in(keys)) v--;
        return v;
    }

    // 자기 진영 안에서만
    void push(double dx, double dy) {
        double half = Game.FIELD_H / 2.0;
        double minY = slot == 0 ? half + Game.BODY_HALF_H : Game.BODY_HALF_H;
        double maxY = slot == 0 ? Game.FIELD_H - Game.BODY_HALF_H : half - Game.BODY_HALF_H;
        x = Hitbox.clamp(x + dx, Game.BODY_HALF_W, Game.FIELD_W - Game.BODY_HALF_W);
        y = Hitbox.clamp(y + dy, minY, maxY);
    }

    private void startCooldown(Slot s, double ms) {
        s.left = ms;
        s.total = ms;
    }

    // 쿨타임이 차면 공격 동작 시작(사건·쿨타임은 이때), castMs 뒤 실제 공격
    private void tryBasic(Battle b) {
        boolean busy = castLeft >= 0 || hidden() || has(Status.CHANNELING);
        if (hp <= 0 || basic.left > 0 || busy) return;
        startCooldown(basic, basic.skill.cooldownMs() * (1 - basicCooldownCut()));
        b.skillUsed(this, basic.skill, false);
        castLeft = basic.skill.get("castMs");
        tickCast(0, b);
    }

    // 노바 궁극기: 기본 공격 쿨타임 감소
    protected double basicCooldownCut() {
        return 0;
    }

    private void tickCast(double dtMs, Battle b) {
        if (castLeft < 0) return;
        castLeft -= dtMs;
        if (castLeft > 0) return;
        castLeft = -1;
        if (hp > 0) basicAttack(b);
    }

    private void tryCard(Slot card, Battle b) {
        if (hp <= 0 || card.left > 0 || !useCard(card.skill, b)) return;
        startCooldown(card, card.skill.cooldownMs());
        b.skillUsed(this, card.skill, false);
    }

    // 카드 효과, false = 못 씀(쿨타임 안 돎)
    private boolean useCard(Skill s, Battle b) {
        switch (s.kind()) {
            case PROJECTILE -> b.fireProjectiles(this, s);
            case METEOR -> b.dropMeteor(this, s);
            case BLINK -> {
                return blink(s.get("range"), b);
            }
            case BARRIER -> apply(Status.BARRIER, s.get("durationMs"), s.get("shield"));
            case HASTE -> apply(Status.HASTE, s.get("durationMs"), s.get("speedPercent") / 100);
            case HEAL -> {
                int before = hp;
                hp = Math.min(info.maxHp(), hp + (int) s.get("heal"));
                b.effect(EffectKind.HEAL, slot, x, y, x, y, hp - before, 700);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    // 누르는 방향으로 순간이동(안 누르면 뒤로)
    private boolean blink(double distance, Battle b) {
        if (!canMove()) return false;
        Battle.Point dir = direction();
        if (dir == null) dir = new Battle.Point(0, -forward());
        double fromX = x;
        double fromY = y;
        push(dir.x() * distance, dir.y() * distance);
        b.effect(EffectKind.BLINK, slot, fromX, fromY, x, y, 0, 300);
        return true;
    }

    // 결계 → 궁극기 보호막 → 체력
    void takeDamage(int amount) {
        Applied barrier = statuses.get(Status.BARRIER);
        if (barrier != null) {
            int blocked = (int) Math.min(barrier.value, amount);
            barrier.value -= blocked;
            amount -= blocked;
            if (barrier.value <= 0) remove(Status.BARRIER);
        }
        int absorbed = Math.min(shield, amount);
        shield -= absorbed;
        hp = Math.max(0, hp - (amount - absorbed));
    }

    // ===== 화면 정보 =====

    Game.PlayerView view() {
        List<String> ids = new ArrayList<>();
        List<Integer> left = new ArrayList<>();
        List<Integer> total = new ArrayList<>();
        List<Slot> order = new ArrayList<>(cards); // HUD 순서: 카드 1~3, 궁극기, 기본 공격
        order.add(ult);
        order.add(basic);
        for (Slot s : order) {
            ids.add(s.skill.id());
            left.add((int) Math.ceil(s.left));
            total.add((int) Math.max(1, s.total));
        }
        int shown = shield + (int) value(Status.BARRIER);
        return new Game.PlayerView(slot, info.id(), (float) x, (float) y, hp, info.maxHp(), shown, ids, left, total,
                has(Status.EMPOWERED), hidden());
    }

    // 내게 걸린 효과 표시(숨었으면 상대에겐 안 보냄)
    void addStatusEffects(List<Game.EffectView> out, int viewer) {
        if (hidden() && viewer != slot) return;
        statusEffect(out, Status.ROOT, EffectKind.PERSEPHONE_ROOT, 1 - slot);
        statusEffect(out, Status.VULNERABLE, EffectKind.NAZAR_MARK, 1 - slot);
        statusEffect(out, Status.SLOW, EffectKind.SLOWED, 1 - slot);
        statusEffect(out, Status.HASTE, EffectKind.HASTE, slot);
        statusEffect(out, Status.BARRIER, EffectKind.BARRIER, slot);
    }

    private void statusEffect(List<Game.EffectView> out, Status s, EffectKind kind, int owner) {
        Applied a = statuses.get(s);
        if (a == null) return;
        float progress = (float) (1 - a.left / a.total);
        out.add(new Game.EffectView(kind, owner, (float) x, (float) y, (float) x, (float) y, 0, progress));
    }
}
