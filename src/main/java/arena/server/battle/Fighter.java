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
    private static final class SkillSlot {
        final Skill skill;
        double left; // 남은 쿨타임(ms)
        double total;

        SkillSlot(Skill skill) {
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
    protected final Battle battle; // 내가 싸우는 전장 (피해·이펙트·지연 처리·상대 찾기)
    public final GameData.Character info;
    private final SkillSlot basic;
    private final List<SkillSlot> cards = new ArrayList<>();
    private final SkillSlot ult;
    private final Map<Status, Applied> statuses = new EnumMap<>(Status.class);
    private double x;
    private double y;
    private int hp;
    private int shield; // 페르세포네 궁극기 보호막
    private double castLeft = -1; // 기본 공격 발사까지 남은 ms, -1 = 시전 중 아님
    private int keys;
    private int tapped; // 틱 사이에 눌렀다 뗀 키

    // 기술 칸 만들기, 시작 자리·체력
    protected Fighter(Battle battle, int slot, GameData data, Net.Loadout loadout) {
        this.battle = battle;
        this.slot = slot;
        this.info = data.character(loadout.characterId());
        basic = new SkillSlot(data.skill(info.basic()));
        for (String id : loadout.cards()) cards.add(new SkillSlot(data.skill(id)));
        ult = new SkillSlot(data.skill(info.ultimate()));
        startCooldown(ult, Math.max(5000, ult.skill.get("startCooldownMs"))); // 궁극기는 빨라도 시작 5초 뒤부터
        x = Game.FIELD_W / 2.0;
        y = slot == Game.BOTTOM ? Game.FIELD_H - Game.SPAWN_MARGIN : Game.SPAWN_MARGIN;
        hp = info.maxHp();
    }

    // 기본 공격(쿨타임마다 자동, castMs 가 있으면 그만큼 뒤에 불림)
    protected abstract void basicAttack();

    protected abstract void ultimate();

    // 받는 피해 바꾸기(나자르 실)
    protected int incoming(Fighter attacker, String skillId, int amount) {
        return amount;
    }

    // 상태 효과 지속시간이 끝남 (류헌 은신 종료)
    protected void statusEnded(Status s) {
    }

    // 늘 떠 있는 이펙트 (페르세포네 밤, 나자르 실, 날아가는 비도)
    protected void addEffects(List<Game.EffectView> out, int viewer) {
    }

    // 매 틱, 지연 처리(타이머)가 끝난 뒤 불림 (류헌 비도 이동). 궁극기 정지 중엔 안 불림
    protected void update(double dtMs) {
    }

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

    // 상대 쪽으로 가는 y 방향 (+1 또는 -1)
    public int forward() {
        return -Game.sign(slot);
    }

    // 부채꼴 count 발 중 i 번째의 각도(라디안), 가운데 = 0, 한 발이면 0
    protected static double fanAngle(int i, int count, double spread) {
        return count == 1 ? 0 : -spread / 2 + spread * i / (count - 1);
    }

    public void setShield(int amount) {
        shield = amount;
    }

    // 상태 효과 걸기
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

    // 상태 효과 값, 안 걸렸으면 0
    public double value(Status s) {
        Applied a = statuses.get(s);
        return a == null ? 0 : a.value;
    }

    public boolean hidden() {
        return has(Status.HIDDEN);
    }

    // 상태 효과 시간 줄이기, 끝나면 statusEnded
    void tickStatuses(double dtMs) {
        for (Status s : List.copyOf(statuses.keySet())) {
            Applied a = statuses.get(s);
            a.left -= dtMs;
            if (a.left > 0) continue;
            statuses.remove(s);
            statusEnded(s);
        }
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

    // 걸린 상태 하나를 이펙트로
    private void statusEffect(List<Game.EffectView> out, Status s, EffectKind kind, int owner) {
        Applied a = statuses.get(s);
        if (a == null) return;
        float progress = (float) (1 - a.left / a.total);
        out.add(new Game.EffectView(kind, owner, (float) x, (float) y, (float) x, (float) y, 0, progress));
    }

    // 받은 키 (틱 사이에 눌렀다 뗀 키도 기억)
    void input(int newKeys) {
        tapped |= newKeys & ~keys;
        keys = newKeys;
    }

    // 이번 틱에 눌렀나
    private boolean pressed(Action a) {
        return a.in(keys | tapped);
    }

    // 이동 → 쿨타임 → 기본 공격 → 카드 → 궁극기
    void act(double dtMs) {
        move(dtMs / 1000);
        basic.left = Math.max(0, basic.left - dtMs);
        ult.left = Math.max(0, ult.left - dtMs);
        for (SkillSlot c : cards) c.left = Math.max(0, c.left - dtMs);
        tickCast(dtMs);
        tryBasic();
        for (int i = 0; i < cards.size(); i++) {
            if (pressed(Action.CARDS.get(i))) tryCard(cards.get(i));
        }
        tryUltimate();
    }

    // 궁극기(정지 중에도 Battle 이 이것만 부름) + 이번 틱 누른 키 비우기
    void tryUltimate() {
        if (pressed(Action.ULTIMATE) && hp > 0 && ult.left <= 0) {
            ultimate();
            startCooldown(ult, ult.skill.cooldownMs());
            battle.skillUsed(this, ult.skill, true);
        }
        tapped = 0;
    }

    // 속박·왕좌 중엔 못 움직임
    private boolean canMove() {
        return !has(Status.ROOT) && !has(Status.CHANNELING);
    }

    // 은신·왕좌 중엔 기본 공격 멈춤
    private boolean basicPaused() {
        return hidden() || has(Status.CHANNELING);
    }

    // 누르는 방향으로 이동 (가속·둔화 반영)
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
        double minY = slot == Game.BOTTOM ? half + Game.BODY_HALF_H : Game.BODY_HALF_H;
        double maxY = slot == Game.BOTTOM ? Game.FIELD_H - Game.BODY_HALF_H : half - Game.BODY_HALF_H;
        x = Hitbox.clamp(x + dx, Game.BODY_HALF_W, Game.FIELD_W - Game.BODY_HALF_W);
        y = Hitbox.clamp(y + dy, minY, maxY);
    }

    private void startCooldown(SkillSlot s, double ms) {
        s.left = ms;
        s.total = ms;
    }

    // 쿨타임이 차면 공격 동작 시작(사건·쿨타임은 이때), castMs 뒤 실제 공격
    private void tryBasic() {
        if (hp <= 0 || basic.left > 0 || castLeft >= 0 || basicPaused()) return;
        startCooldown(basic, basic.skill.cooldownMs() * (1 - basicCooldownCut()));
        battle.skillUsed(this, basic.skill, false);
        castLeft = basic.skill.get("castMs");
        tickCast(0);
    }

    // 노바 궁극기: 기본 공격 쿨타임 감소
    protected double basicCooldownCut() {
        return 0;
    }

    // 기본 공격 시전 시간이 다 되면 basicAttack
    private void tickCast(double dtMs) {
        if (castLeft < 0) return;
        castLeft -= dtMs;
        if (castLeft > 0) return;
        castLeft = -1;
        if (hp > 0 && !basicPaused()) basicAttack(); // 시전 중 은신·왕좌가 되면 그 공격은 안 나감
    }

    // 카드 사용 (쿨타임이 찼고 쓸 수 있으면)
    private void tryCard(SkillSlot card) {
        if (hp <= 0 || card.left > 0 || !Cards.use(this, card.skill)) return;
        startCooldown(card, card.skill.cooldownMs());
        battle.skillUsed(this, card.skill, false);
    }

    // 회복 (최대 체력까지), 이펙트에 실제로 찬 양을 보냄
    void heal(int amount) {
        int before = hp;
        hp = Math.min(info.maxHp(), hp + amount);
        battle.effect(EffectKind.HEAL, slot, x, y, hp - before, 700);
    }

    // 누르는 방향으로 순간이동 (안 누르면 뒤로), 못 움직이는 중이면 false
    boolean blink(double distance) {
        if (!canMove()) return false;
        Battle.Point dir = direction();
        if (dir == null) dir = new Battle.Point(0, -forward());
        double fromX = x;
        double fromY = y;
        push(dir.x() * distance, dir.y() * distance);
        battle.effect(EffectKind.BLINK, slot, fromX, fromY, x, y, 0, 300);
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

    // 클라이언트에 보낼 내 모습
    Game.PlayerView view() {
        List<String> ids = new ArrayList<>();
        List<Integer> left = new ArrayList<>();
        List<Integer> total = new ArrayList<>();
        List<SkillSlot> order = new ArrayList<>(cards); // HUD 순서: 카드 1~3, 궁극기, 기본 공격
        order.add(ult);
        order.add(basic);
        for (SkillSlot s : order) {
            ids.add(s.skill.id());
            left.add((int) Math.ceil(s.left));
            total.add((int) s.total);
        }
        int shown = shield + (int) value(Status.BARRIER);
        return new Game.PlayerView(slot, info.id(), (float) x, (float) y, hp, info.maxHp(), shown, ids, left, total,
                has(Status.EMPOWERED), hidden(), has(Status.CHANNELING));
    }
}
