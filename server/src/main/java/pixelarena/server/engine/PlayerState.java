package pixelarena.server.engine;

import pixelarena.shared.data.CharacterDefinition;
import pixelarena.shared.data.SkillDefinition;
import pixelarena.shared.model.AbilitySlot;
import pixelarena.shared.model.InputAction;
import pixelarena.shared.model.Side;

/** 서버 측 플레이어 상태(월드 좌표). 엔진 스레드에서만 변경한다. */
final class PlayerState {
    final int slot;
    final Side side;
    final CharacterDefinition character;
    /** {@link AbilitySlot} 순서의 능력 정의. */
    final SkillDefinition[] abilities;
    final double[] cooldownMs = new double[AbilitySlot.values().length];

    double x;
    double y;
    double facingX;
    double facingY;
    double lastMoveX;
    double lastMoveY;
    int hp;

    /** 현재 누르고 있는 입력. */
    int heldMask;
    /** 마지막 틱 이후 새로 눌린 입력. 틱 사이의 짧은 탭을 잃지 않기 위한 래치. */
    int pressedLatch;

    PlayerState(int slot, CharacterDefinition character, SkillDefinition[] abilities, double x, double y) {
        this.slot = slot;
        this.side = Side.ofSlot(slot);
        this.character = character;
        this.abilities = abilities;
        this.x = x;
        this.y = y;
        this.facingX = 0;
        this.facingY = side.forwardY();
        this.lastMoveX = facingX;
        this.lastMoveY = facingY;
        this.hp = character.maxHp();
    }

    void applyInput(int newHeldMask) {
        pressedLatch |= newHeldMask & ~heldMask;
        heldMask = newHeldMask;
    }

    boolean wants(InputAction action) {
        return action.isIn(heldMask | pressedLatch);
    }

    boolean alive() {
        return hp > 0;
    }
}
