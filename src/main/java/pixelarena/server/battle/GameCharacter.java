package pixelarena.server.battle;

import java.util.ArrayList;
import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.character.Nazar;
import pixelarena.server.battle.character.Nova;
import pixelarena.server.battle.character.OscarCrucia;
import pixelarena.server.battle.character.Persephone;
import pixelarena.server.battle.character.Ryuheon;

// 전장 위 캐릭터 한 명. 모든 캐릭터에 공통인 것은 여기서, 캐릭터마다 다른 것은 자식 클래스(character/)가 한다.
//   공통: 위치·체력·이동, 누르는 키, 버프/디버프, 쿨타임(기본 공격·궁극기), 카드 슬롯 3칸
//   자식: 기본 공격(basicAttack), 궁극기(ultimateAttack), 진행 중인 기술(update), 보낼 이펙트 정보(addEffects)
//
// 새 캐릭터 추가: character/ 에 extends GameCharacter 클래스를 만들고 create() 와 두 순서 목록에 ID를 넣는다.
public abstract class GameCharacter {

    // 판정 순서. 같은 틱 안의 기술 진행(update)·피해·이벤트·로그 순서가 이 순서를 따른다.
    static final List<String> UPDATE_ORDER =
            List.of("nova", "ryuheon", "persephone", "oscar_crucia", "nazar");
    // 이펙트 순서. 클라이언트가 이 순서대로 겹쳐 그린다(예: 페르세포네 밤이 류헌 피격선보다 아래).
    static final List<String> EFFECT_ORDER =
            List.of("nova", "persephone", "ryuheon", "oscar_crucia", "nazar");

    static GameCharacter create(int slot, GameData data, Loadout loadout) {
        return switch (loadout.characterId()) {
            case "nova" -> new Nova(slot, data, loadout);
            case "ryuheon" -> new Ryuheon(slot, data, loadout);
            case "persephone" -> new Persephone(slot, data, loadout);
            case "oscar_crucia" -> new OscarCrucia(slot, data, loadout);
            case "nazar" -> new Nazar(slot, data, loadout);
            default -> throw new IllegalArgumentException("구현이 없는 캐릭터: " + loadout.characterId());
        };
    }

    // 대전 시작 직후 궁극기 쿨타임의 최솟값. 캐릭터별 값(궁극기의 startCooldownMs)이 이보다 작으면 이 값을 쓴다.
    static final int MIN_ULTIMATE_START_COOLDOWN_MS = 5000;

    private static final Action[] CARD_KEYS = {Action.SKILL_1, Action.SKILL_2, Action.SKILL_3};

    private final int slot;
    private final GameData.Character character;
    private final GameData.Skill basic;
    private final GameData.Skill ultimate;
    private final GameData.Skill[] cards = new GameData.Skill[3]; // 카드 스킬 3칸(스킬 1·2·3 키)
    private final String[] cardKinds = new String[3];             // 카드 쓰는 방식(GameData.Card.kind)
    private final double[] cardCooldownMs = new double[3];
    private double basicCooldownMs;
    private double basicCastLeftMs = -1; // 기본 공격 시전 중: 발사 프레임까지 남은 시간(-1 = 시전 중 아님)
    private double ultimateCooldownMs;
    private int ultimateCooldownTotalMs; // HUD 쿨타임 표시의 전체 길이(시작 쿨타임 동안은 그 길이)
    private double x;
    private double y;
    private int hp;
    private int shield; // 체력보다 먼저 깎이는 보호막
    private int barrier; // 수호 결계 카드 보호막: shield 보다 먼저 깎이고, 시간이 다 되면 사라진다
    private double barrierLeftMs;
    private double barrierTotalMs;
    // 질풍 카드: 이동 속도 증가를 MOVE_SPEED_UP 과 따로 둔다(노바 궁극기 이속을 덮어쓰지 않고 더해진다).
    private double hasteLeftMs;
    private double hasteTotalMs;
    private double hasteBonus;
    private int heldMask;
    private int pressedLatch; // 틱 사이에 눌렀다 뗀 짧은 입력도 놓치지 않도록
    private final double[][] statuses = new double[StatusEffect.values().length][3]; // StatusEffect 순서

    protected GameCharacter(int slot, GameData data, Loadout loadout) {
        this.slot = slot;
        this.character = data.character(loadout.characterId());
        this.basic = data.skill(character.basicAttackId());
        this.ultimate = data.skill(character.ultimateId());
        for (int i = 0; i < 3; i++) {
            GameData.Card card = data.card(loadout.cardIds().get(i));
            cards[i] = data.skill(card.skillId());
            cardKinds[i] = card.kind();
        }
        x = Game.FIELD_WIDTH / 2.0;
        y = slot == 0 ? Game.FIELD_HEIGHT - Game.SPAWN_MARGIN : Game.SPAWN_MARGIN;
        hp = character.maxHp();
        ultimateCooldownTotalMs = (int) Math.max(MIN_ULTIMATE_START_COOLDOWN_MS,
                ultimate.params().getOrDefault("startCooldownMs", 0.0));
        ultimateCooldownMs = ultimateCooldownTotalMs;
    }

    // ===== 캐릭터마다 다른 것 (자식이 구현) =====

    // 기본 공격. 쿨타임마다 자동으로 불린다. false면 이번에는 쓰지 않는다(쿨타임도 돌지 않고 다음 틱에 다시 시도).
    protected abstract boolean basicAttack(Battle battle);

    // 궁극기. 쓰면 Battle이 컷신과 2초 정지를 건다.
    protected abstract void ultimateAttack(Battle battle);

    // 매 틱, 진행 중인 기술(조준선·비도·참격 등)을 이어 간다.
    protected void update(double dt, double dtMs, Battle battle) {
    }

    // 상대에게서 받는 피해(받는 피해 증가까지 적용한 값)를 바꾼다. 0 이하면 피해 없음. (예: 나자르 실)
    // 여기서 battle.damage 로 준 피해(반사)는 받는 쪽의 incomingDamage 를 다시 부르지 않는다.
    protected int incomingDamage(GameCharacter attacker, int amount, Battle battle) {
        return amount;
    }

    // 버프/디버프가 시간이 다 되어 끝난 틱에 한 번. (예: 류헌 숨음 끝 → 일격)
    protected void onStatusEnded(StatusEffect effect, Battle battle) {
    }

    // viewer 슬롯에게 보낼 이펙트 정보를 그릴 순서대로 넣는다. viewer < 0 이면 전부(테스트용).
    protected void addEffects(List<Game.EffectView> out, int viewer, Battle battle) {
    }

    // ===== 읽기 =====

    public int slot() {
        return slot;
    }

    public String characterId() {
        return character.id();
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

    // 남은 보호막 전부(궁극기 보호막 + 수호 결계).
    public int shield() {
        return shield + barrier;
    }

    // 보호막을 이 값으로 정한다(0 = 없앰).
    protected void setShield(int amount) {
        shield = Math.max(0, amount);
    }

    public GameData.Skill basicSkill() {
        return basic;
    }

    public GameData.Skill ultimateSkill() {
        return ultimate;
    }

    // ===== 버프/디버프 =====

    public void apply(StatusEffect effect, double ms, double value) {
        effect.stack(statuses[effect.ordinal()], ms, value);
    }

    // 시간 없이 켜는 효과(CHANNELING 등) 켜기 / 끄기.
    public void apply(StatusEffect effect) {
        statuses[effect.ordinal()][StatusEffect.LEFT] = 1;
    }

    public void remove(StatusEffect effect) {
        statuses[effect.ordinal()][StatusEffect.LEFT] = 0;
    }

    public boolean has(StatusEffect effect) {
        return statuses[effect.ordinal()][StatusEffect.LEFT] > 0;
    }

    // 걸려 있으면 값, 아니면 0.
    public double value(StatusEffect effect) {
        return has(effect) ? statuses[effect.ordinal()][StatusEffect.VALUE] : 0;
    }

    // 남은 비율 진행도(0 = 막 걸림, 1 = 끝남).
    public double progress(StatusEffect effect) {
        double[] s = statuses[effect.ordinal()];
        return 1 - s[StatusEffect.LEFT] / s[StatusEffect.TOTAL];
    }

    public boolean hidden() {
        return has(StatusEffect.HIDDEN);
    }

    // 궁극기 강화 오라를 띄울 상태인가(화면 표시용, PlayerView.empowered). 수치 버프와는 따로 EMPOWERED로 정한다.
    public boolean empowered() {
        return has(StatusEffect.EMPOWERED);
    }

    // ===== 매 틱 (Battle이 부른다) =====

    void input(int mask) {
        pressedLatch |= mask & ~heldMask;
        heldMask = mask;
    }

    // 이동 → 기본 공격(자동) → 카드 1~3(키) → 궁극기(키). 각 칸은 쿨타임을 줄인 뒤 바로 쓸지 본다.
    void act(double dt, double dtMs, Battle battle) {
        move(dt);
        basicCooldownMs = Math.max(0, basicCooldownMs - dtMs);
        if (basicCastLeftMs >= 0) {
            basicCastLeftMs -= dtMs;
            if (basicCastLeftMs <= 0) { // 공격 동작의 발사 프레임: 이때 실제로 나간다
                basicCastLeftMs = -1;
                if (hp > 0) {
                    basicAttack(battle);
                }
            }
        }
        tryBasic(battle);
        for (int i = 0; i < 3; i++) {
            cardCooldownMs[i] = Math.max(0, cardCooldownMs[i] - dtMs);
            if (pressed(CARD_KEYS[i])) {
                tryCard(i, battle);
            }
        }
        ultimateCooldownMs = Math.max(0, ultimateCooldownMs - dtMs);
        if (pressed(Action.ULTIMATE)) {
            tryUltimate(battle);
        }
        pressedLatch = 0;
    }

    // 궁극기 정지 중: 아무것도 움직이지 않고 궁극기만 쓸 수 있다.
    void actFrozen(Battle battle) {
        if (pressed(Action.ULTIMATE)) {
            tryUltimate(battle);
        }
        pressedLatch = 0;
    }

    // 버프/디버프 시간 줄이기. 시간이 다 된 효과는 onStatusEnded. 수호 결계 시간도 여기서 줄인다.
    void tickStatuses(double dtMs, Battle battle) {
        hasteLeftMs = Math.max(0, hasteLeftMs - dtMs);
        if (hasteLeftMs <= 0) {
            hasteBonus = 0;
        }
        if (barrierLeftMs > 0) {
            barrierLeftMs -= dtMs;
            if (barrierLeftMs <= 0 || barrier <= 0) {
                barrierLeftMs = 0;
                barrier = 0;
            }
        }
        boolean[] ended = new boolean[statuses.length];
        for (StatusEffect e : StatusEffect.values()) {
            double[] s = statuses[e.ordinal()];
            if (e.timed() && s[StatusEffect.LEFT] > 0) {
                s[StatusEffect.LEFT] = Math.max(0, s[StatusEffect.LEFT] - dtMs);
                ended[e.ordinal()] = s[StatusEffect.LEFT] <= 0;
            }
        }
        for (StatusEffect e : StatusEffect.values()) {
            if (ended[e.ordinal()]) {
                onStatusEnded(e, battle);
            }
        }
    }

    // 수호 결계 → 보호막 순서로 먼저 막고, 남은 만큼 체력이 깎인다.
    void takeDamage(int amount) {
        int byBarrier = Math.min(barrier, amount);
        barrier -= byBarrier;
        amount -= byBarrier;
        int absorbed = Math.min(shield, amount);
        shield -= absorbed;
        hp = Math.max(0, hp - (amount - absorbed));
    }

    // 밀려난다(스파크 카드). 자기 진영 밖으로는 나가지 않는다. 숨은 중에도 밀린다.
    void push(double dx, double dy) {
        x = Hitbox.clamp(x + dx, Game.BODY_HALF_W, Game.FIELD_WIDTH - Game.BODY_HALF_W);
        y = Hitbox.clamp(y + dy, Game.ownMinY(slot), Game.ownMaxY(slot));
    }

    private boolean pressed(Action action) {
        return action.isIn(heldMask | pressedLatch);
    }

    // 누르는 방향(내 화면 기준)으로 이동. 화면 기준 방향을 월드 방향으로 바꾸는 일은 heldDirection 에서 한 번만 한다.
    // 가운데 선을 넘지 못한다(자기 진영 안에서만).
    private void move(double dt) {
        double[] d = heldDirection();
        if (d == null || has(StatusEffect.ROOT) || has(StatusEffect.CHANNELING)) {
            return;
        }
        double step = character.moveSpeed() * (1 + value(StatusEffect.MOVE_SPEED_UP) + hasteBonus)
                * (1 - value(StatusEffect.SLOW)) * dt * Game.MOVE_SPEED_SCALE;
        push(d[0] * step, d[1] * step); // 자기 진영 안
    }

    // 누르고 있는 이동 방향(월드 기준 단위 벡터). 안 누르면 null.
    private double[] heldDirection() {
        int mask = heldMask;
        double vx = (Action.MOVE_RIGHT.isIn(mask) ? 1 : 0) - (Action.MOVE_LEFT.isIn(mask) ? 1 : 0);
        double vy = (Action.MOVE_DOWN.isIn(mask) ? 1 : 0) - (Action.MOVE_UP.isIn(mask) ? 1 : 0);
        if (vx == 0 && vy == 0) {
            return null;
        }
        double len = Math.hypot(vx, vy);
        int sign = Game.viewSign(slot);
        return new double[]{vx / len * sign, vy / len * sign};
    }

    // 숨은 동안은 기본 공격이 나가지 않는다(던지는 순간 위치가 드러나므로). 행동 불가 중에도 멈춘다(임시 결정).
    // castMs(기술 데이터)가 있으면 공격 동작을 시작하고(쿨타임·ABILITY_USED는 지금) castMs 뒤 발사 프레임에 basicAttack.
    // castMs = 캐릭터 시트 공격 동작에서 발사 프레임 앞까지의 프레임 시간 합.
    private void tryBasic(Battle battle) {
        if (hp <= 0 || basicCooldownMs > 0 || basicCastLeftMs >= 0 || hidden() || has(StatusEffect.CHANNELING)) {
            return;
        }
        double castMs = basic.params().getOrDefault("castMs", 0.0);
        if (castMs > 0) {
            basicCastLeftMs = castMs;
        } else if (!basicAttack(battle)) {
            return;
        }
        basicCooldownMs = basic.cooldownMs() * (1 - value(StatusEffect.BASIC_COOLDOWN_DOWN));
        battle.abilityUsed(this, basic, false);
    }

    // 카드 쓰기. 쓰는 방식은 카드 종류(cards.properties 의 kind)마다 다르다.
    private void tryCard(int i, Battle battle) {
        if (hp <= 0 || cardCooldownMs[i] > 0) {
            return;
        }
        GameData.Skill s = cards[i];
        switch (cardKinds[i]) {
            case "meteor" -> battle.dropMeteor(this, s);
            case "blink" -> {
                if (!blink(s.range(), battle)) {
                    return; // 속박·왕좌 중에는 못 쓴다(쿨타임도 돌지 않음)
                }
            }
            case "barrier" -> {
                barrier = (int) s.param("shield"); // 다시 쓰면 새로 채운다(겹치지 않음)
                barrierLeftMs = s.param("durationMs");
                barrierTotalMs = barrierLeftMs;
            }
            case "heal" -> {
                int before = hp;
                hp = Math.min(character.maxHp(), hp + (int) s.param("heal"));
                battle.addTimedEffect(Game.EffectKind.CARD_HEAL, slot, x, y, x, y, hp - before, 700);
            }
            case "haste" -> {
                hasteBonus = s.param("speedPercent") / 100.0;
                hasteLeftMs = s.param("durationMs");
                hasteTotalMs = hasteLeftMs;
            }
            default -> battle.fireProjectile(this, s); // 정면으로 투사체
        }
        cardCooldownMs[i] = s.cooldownMs();
        battle.abilityUsed(this, s, false);
    }

    // 블링크: 누르는 방향으로 distance 만큼 순간이동. 안 누르면 뒤로(내 진영 쪽). 자기 진영 밖으로는 못 간다.
    private boolean blink(double distance, Battle battle) {
        if (has(StatusEffect.ROOT) || has(StatusEffect.CHANNELING)) {
            return false;
        }
        double[] d = heldDirection();
        if (d == null) {
            d = new double[]{0, -Game.forwardY(slot)};
        }
        double fromX = x;
        double fromY = y;
        push(d[0] * distance, d[1] * distance);
        battle.addTimedEffect(Game.EffectKind.CARD_BLINK, slot, fromX, fromY, x, y, 0, 300);
        return true;
    }

    // 테스트용: 위치를 바로 옮긴다.
    void teleportForTest(double x, double y) {
        this.x = x;
        this.y = y;
    }

    // 시작 쿨타임 없이 바로 궁극기를 쓸 수 있게 한다(테스트에서 궁극기 동작만 볼 때).
    void skipUltimateStartCooldown() {
        ultimateCooldownMs = 0;
    }

    private void tryUltimate(Battle battle) {
        if (hp <= 0 || ultimateCooldownMs > 0) {
            return;
        }
        ultimateAttack(battle);
        ultimateCooldownMs = ultimate.cooldownMs();
        ultimateCooldownTotalMs = ultimate.cooldownMs();
        battle.abilityUsed(this, ultimate, true);
    }

    // ===== 화면 정보 =====

    // 이 캐릭터에게 걸린 상태의 표시: 속박(ROOT), 받는 피해 증가(VULNERABLE), 둔화(SLOW), 수호 결계.
    // 효과 종류 이름(PERSEPHONE_ROOT)은 클라이언트 그림 이름이라 그대로 둔다. owner = 건 쪽(1:1이므로 상대).
    // 숨은 캐릭터는 상대 화면에 위치가 새지 않도록 넣지 않는다.
    void addStatusEffects(List<Game.EffectView> out, int viewer) {
        boolean visible = !(viewer >= 0 && slot != viewer && hidden());
        if (has(StatusEffect.ROOT) && visible) {
            out.add(Battle.effect(Game.EffectKind.PERSEPHONE_ROOT, 1 - slot, x, y, x, y, 0,
                    progress(StatusEffect.ROOT)));
        }
        if (has(StatusEffect.VULNERABLE) && visible) {
            out.add(Battle.effect(Game.EffectKind.NAZAR_MARK, 1 - slot, x, y, x, y, 0,
                    progress(StatusEffect.VULNERABLE)));
        }
        if (has(StatusEffect.SLOW) && visible) {
            out.add(Battle.effect(Game.EffectKind.SLOWED, 1 - slot, x, y, x, y, 0, progress(StatusEffect.SLOW)));
        }
        if (hasteLeftMs > 0 && visible) { // 질풍(카드)만. 노바 궁극기 이속은 오라로 보인다
            out.add(Battle.effect(Game.EffectKind.CARD_HASTE, slot, x, y, x, y, 0, 1 - hasteLeftMs / hasteTotalMs));
        }
        if (barrier > 0 && visible) { // 수호 결계는 자기 버프라 owner = 자기
            out.add(Battle.effect(Game.EffectKind.CARD_BARRIER, slot, x, y, x, y, 0,
                    1 - barrierLeftMs / barrierTotalMs));
        }
    }

    // 기술 칸 순서는 Game.Ability: 기본 공격, 스킬 1~3, 궁극기.
    Game.PlayerView view() {
        List<String> ids = new ArrayList<>();
        List<Integer> left = new ArrayList<>();
        List<Integer> total = new ArrayList<>();
        ids.add(basic.id());
        left.add((int) Math.ceil(basicCooldownMs));
        total.add(basic.cooldownMs());
        for (int i = 0; i < 3; i++) {
            ids.add(cards[i].id());
            left.add((int) Math.ceil(cardCooldownMs[i]));
            total.add(cards[i].cooldownMs());
        }
        ids.add(ultimate.id());
        left.add((int) Math.ceil(ultimateCooldownMs));
        total.add(ultimateCooldownTotalMs);
        return new Game.PlayerView(slot, character.id(), (float) x, (float) y, 0, Game.forwardY(slot), hp,
                character.maxHp(), shield, ids, left, total, empowered(), hidden());
    }
}
