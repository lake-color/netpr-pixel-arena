package pixelarena.server.battle;

import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;

// 전장 위의 캐릭터 하나: 위치, 체력, 쿨타임, 입력, 그리고 기술이 거는 공통 상태(강화·숨음·속박·둔화·행동 불가).
// 이동·쿨타임·입력은 Battle만 바꾸고, 캐릭터 기술(character/)은 public 메서드로 상태만 건다.
public final class Fighter {
    final int slot;
    final GameData.Character character;
    final GameData.Skill[] abilities = new GameData.Skill[Ability.values().length]; // Ability 순서
    final double[] cooldownMs = new double[Ability.values().length];
    double x;
    double y;
    int hp;
    int heldMask;
    int pressedLatch; // 틱 사이에 눌렀다 뗀 짧은 입력도 놓치지 않도록

    private double empoweredMs; // 궁극기 강화(노바) 남은 시간
    private double hiddenMs;    // 숨음(류헌 궁극기) 남은 시간
    private double rootMs;      // 속박(이동 불가, 페르세포네 꽃 폭발) 남은 시간
    private double rootTotalMs;
    private double slowMs;      // 둔화(페르세포네 궁극기 참격) 남은 시간
    private double slowRatio;   // 둔화 비율(0~1)
    private boolean channeling; // 이동·기본 공격 멈춤(페르세포네 궁극기 중 왕좌)

    Fighter(int slot, GameData data, Loadout loadout) {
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

    public GameData.Skill skill(Ability ability) {
        return abilities[ability.ordinal()];
    }

    public boolean empowered() {
        return empoweredMs > 0;
    }

    public boolean hidden() {
        return hiddenMs > 0;
    }

    public boolean channeling() {
        return channeling;
    }

    public double rootMs() {
        return rootMs;
    }

    public double rootTotalMs() {
        return rootTotalMs;
    }

    // 궁극기 강화 비율(% / 100). 값은 궁극기 params 의 key. 강화 중이 아니면 0.
    public double bonus(String key) {
        return empowered() ? skill(Ability.ULTIMATE).param(key) / 100.0 : 0;
    }

    // ===== 상태 걸기 =====

    public void empower(double ms) {
        empoweredMs = ms;
    }

    public void hide(double ms) {
        hiddenMs = ms;
    }

    // 더 길거나 같은 속박만 덮어쓴다.
    public void root(double ms) {
        if (ms >= rootMs) {
            rootMs = ms;
            rootTotalMs = ms;
        }
    }

    public void slow(double ms, double ratio) {
        slowMs = Math.max(slowMs, ms);
        slowRatio = ratio;
    }

    public void setChanneling(boolean channeling) {
        this.channeling = channeling;
    }

    // ===== Battle 전용 =====

    boolean rooted() {
        return rootMs > 0;
    }

    double slowNow() {
        return slowMs > 0 ? slowRatio : 0;
    }

    // 상태 시간 줄이기. 이번 틱에 숨음이 끝났으면 true.
    boolean tickStatuses(double dtMs) {
        empoweredMs = Math.max(0, empoweredMs - dtMs);
        rootMs = Math.max(0, rootMs - dtMs);
        slowMs = Math.max(0, slowMs - dtMs);
        if (hidden()) {
            hiddenMs = Math.max(0, hiddenMs - dtMs);
            return !hidden();
        }
        return false;
    }
}
