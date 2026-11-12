package pixelarena.server.engine;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import pixelarena.shared.data.CharacterDefinition;
import pixelarena.shared.data.GameData;
import pixelarena.shared.data.SkillDefinition;
import pixelarena.shared.model.AbilitySlot;
import pixelarena.shared.model.GameEventType;
import pixelarena.shared.model.GameSnapshot;
import pixelarena.shared.model.InputAction;
import pixelarena.shared.model.PlayerSnapshot;
import pixelarena.shared.model.ProjectileSnapshot;
import pixelarena.shared.model.Side;
import pixelarena.shared.rules.FacingMode;
import pixelarena.shared.rules.GameRules;

/**
 * 서버 권위 게임 규칙. 이동·공격·충돌·승패를 이 클래스 하나로 판정한다.
 *
 * <p>스레드 안전하지 않다. {@link GameSession}이 동기화해서 호출한다.
 *
 * <p>좌표계: 단일 논리 전장, y는 아래로 증가. 슬롯 0(SOUTH)은 아래, 슬롯 1(NORTH)은 위에서 시작한다.
 * 입력 방향(플레이어 화면 기준)을 월드 방향으로 바꾸는 일은 {@link #move}에서만 한다.
 */
public final class GameWorld {
    private final GameData data;
    private final FacingMode facingMode;
    private final PlayerState[] players;
    private final List<ProjectileState> projectiles = new ArrayList<>();
    private int nextProjectileId = 1;
    private boolean finished;
    private int winnerSlot = -1;

    public GameWorld(GameData data, List<PlayerLoadout> loadouts, FacingMode facingMode) {
        if (loadouts.size() != 2) {
            throw new IllegalArgumentException("1:1 대전은 플레이어 2명이 필요합니다.");
        }
        this.data = data;
        this.facingMode = facingMode;
        this.players = new PlayerState[2];
        for (PlayerLoadout loadout : loadouts) {
            players[loadout.slot()] = createPlayer(loadout);
        }
    }

    private PlayerState createPlayer(PlayerLoadout loadout) {
        CharacterDefinition character = data.findCharacter(loadout.characterId())
                .orElseThrow(() -> new IllegalArgumentException("알 수 없는 캐릭터: " + loadout.characterId()));
        SkillDefinition[] abilities = new SkillDefinition[AbilitySlot.values().length];
        abilities[AbilitySlot.BASIC.ordinal()] = data.skill(character.basicAttackId());
        abilities[AbilitySlot.ULTIMATE.ordinal()] = data.skill(character.ultimateId());
        for (int i = 0; i < GameRules.CARD_SLOTS; i++) {
            String cardId = loadout.cardIds().get(i);
            String skillId = data.findCard(cardId)
                    .orElseThrow(() -> new IllegalArgumentException("알 수 없는 카드: " + cardId))
                    .skillId();
            abilities[AbilitySlot.cardSlot(i).ordinal()] = data.skill(skillId);
        }
        Side side = Side.ofSlot(loadout.slot());
        double x = GameRules.FIELD_WIDTH / 2.0;
        double y = side == Side.SOUTH
                ? GameRules.FIELD_HEIGHT - GameRules.SPAWN_MARGIN
                : GameRules.SPAWN_MARGIN;
        return new PlayerState(loadout.slot(), character, abilities, x, y);
    }

    public void applyInput(int slot, int heldMask) {
        if (slot < 0 || slot >= players.length) {
            return;
        }
        players[slot].applyInput(heldMask);
    }

    /** 고정 시간 간격으로 한 틱 진행하고, 이번 틱에 발생한 사건을 돌려준다. */
    public List<WorldEvent> tick(double dtMs) {
        List<WorldEvent> events = new ArrayList<>();
        if (finished) {
            return events;
        }
        double dt = dtMs / 1000.0;
        for (PlayerState p : players) {
            move(p, dt);
            updateFacing(p);
            useAbilities(p, dtMs, events);
            p.pressedLatch = 0;
        }
        moveProjectiles(dt, events);
        checkFinish(events);
        return events;
    }

    private void move(PlayerState p, double dt) {
        int mask = p.heldMask;
        // 플레이어 화면 기준 방향 (위 = 상대 진영 쪽)
        double viewX = (InputAction.MOVE_RIGHT.isIn(mask) ? 1 : 0) - (InputAction.MOVE_LEFT.isIn(mask) ? 1 : 0);
        double viewY = (InputAction.MOVE_DOWN.isIn(mask) ? 1 : 0) - (InputAction.MOVE_UP.isIn(mask) ? 1 : 0);
        if (viewX == 0 && viewY == 0) {
            return;
        }
        double len = Math.hypot(viewX, viewY);
        // 화면 → 월드 변환은 여기서 단 한 번 수행한다.
        double worldX = viewX / len * p.side.viewToWorldSign();
        double worldY = viewY / len * p.side.viewToWorldSign();
        double step = p.character.moveSpeed() * dt * 5;
        double r = p.character.radius();
        p.x = clamp(p.x + worldX * step, r, GameRules.FIELD_WIDTH - r);
        p.y = clamp(p.y + worldY * step, r, GameRules.FIELD_HEIGHT - r);
        p.lastMoveX = worldX;
        p.lastMoveY = worldY;
    }

    private void updateFacing(PlayerState p) {
        switch (facingMode) {
            case TOWARD_ENEMY_SIDE -> {
                p.facingX = 0;
                p.facingY = p.side.forwardY();
            }
            case LAST_MOVE_DIRECTION -> {
                p.facingX = p.lastMoveX;
                p.facingY = p.lastMoveY;
            }
        }
    }

    private void useAbilities(PlayerState p, double dtMs, List<WorldEvent> events) {
        for (AbilitySlot slot : AbilitySlot.values()) {
            int i = slot.ordinal();
            p.cooldownMs[i] = Math.max(0, p.cooldownMs[i] - dtMs);
            if (p.alive() && p.cooldownMs[i] == 0 && p.wants(slot.action())) {
                SkillDefinition skill = p.abilities[i];
                fire(p, skill);
                p.cooldownMs[i] = skill.cooldownMs();
                events.add(new WorldEvent(GameEventType.ABILITY_USED, p.slot, skill.id(), p.x, p.y));
            }
        }
    }

    /** 캐릭터 현재 위치에서 정면 방향으로 발사한다. */
    private void fire(PlayerState p, SkillDefinition skill) {
        double baseAngle = Math.atan2(p.facingY, p.facingX);
        int count = Math.max(1, skill.count());
        double spread = Math.toRadians(skill.spreadDegrees());
        for (int k = 0; k < count; k++) {
            double offset = count == 1 ? 0 : -spread / 2 + spread * k / (count - 1);
            double dirX = Math.cos(baseAngle + offset);
            double dirY = Math.sin(baseAngle + offset);
            double startX = p.x + dirX * p.character.radius();
            double startY = p.y + dirY * p.character.radius();
            projectiles.add(new ProjectileState(nextProjectileId++, p.slot, skill,
                    startX, startY, dirX * skill.speed(), dirY * skill.speed()));
        }
    }

    private void moveProjectiles(double dt, List<WorldEvent> events) {
        Iterator<ProjectileState> it = projectiles.iterator();
        while (it.hasNext()) {
            ProjectileState pr = it.next();
            pr.x += pr.vx * dt;
            pr.y += pr.vy * dt;
            pr.traveled += pr.skill.speed() * dt;

            PlayerState target = players[1 - pr.ownerSlot];
            double hitDistance = pr.skill.radius() + target.character.radius();
            if (target.alive() && distanceSq(pr.x, pr.y, target.x, target.y) <= hitDistance * hitDistance) {
                target.hp = Math.max(0, target.hp - pr.skill.damage());
                events.add(new WorldEvent(GameEventType.HIT, target.slot, pr.skill.id(), pr.x, pr.y));
                it.remove();
                continue;
            }
            if (pr.traveled >= pr.skill.range() || outOfField(pr)) {
                it.remove();
            }
        }
    }

    private void checkFinish(List<WorldEvent> events) {
        boolean southDown = !players[0].alive();
        boolean northDown = !players[1].alive();
        if (!southDown && !northDown) {
            return;
        }
        finished = true;
        for (PlayerState p : players) {
            if (!p.alive()) {
                events.add(new WorldEvent(GameEventType.DEFEATED, p.slot, "", p.x, p.y));
            }
        }
        // 승리 조건 세부 규칙은 미결정 → 임시값: 단판, 체력 0이 되면 패배, 동시에 쓰러지면 무승부.
        winnerSlot = southDown && northDown ? -1 : (southDown ? 1 : 0);
    }

    public boolean isFinished() {
        return finished;
    }

    public int winnerSlot() {
        return winnerSlot;
    }

    public GameSnapshot snapshot(int sessionId, long tick) {
        List<PlayerSnapshot> ps = new ArrayList<>(players.length);
        for (PlayerState p : players) {
            List<String> ids = new ArrayList<>();
            List<Integer> remaining = new ArrayList<>();
            List<Integer> total = new ArrayList<>();
            for (AbilitySlot slot : AbilitySlot.values()) {
                SkillDefinition skill = p.abilities[slot.ordinal()];
                ids.add(skill.id());
                remaining.add((int) Math.ceil(p.cooldownMs[slot.ordinal()]));
                total.add(skill.cooldownMs());
            }
            ps.add(new PlayerSnapshot(p.slot, p.character.id(),
                    (float) p.x, (float) p.y, (float) p.facingX, (float) p.facingY,
                    p.hp, p.character.maxHp(), ids, remaining, total));
        }
        List<ProjectileSnapshot> prs = new ArrayList<>(projectiles.size());
        for (ProjectileState pr : projectiles) {
            prs.add(new ProjectileSnapshot(pr.id, pr.ownerSlot, pr.skill.id(),
                    (float) pr.x, (float) pr.y, (float) pr.vx, (float) pr.vy, (float) pr.skill.radius()));
        }
        return new GameSnapshot(sessionId, tick, ps, prs);
    }

    private static boolean outOfField(ProjectileState pr) {
        double m = pr.skill.radius();
        return pr.x < -m || pr.y < -m || pr.x > GameRules.FIELD_WIDTH + m || pr.y > GameRules.FIELD_HEIGHT + m;
    }

    private static double distanceSq(double ax, double ay, double bx, double by) {
        double dx = ax - bx;
        double dy = ay - by;
        return dx * dx + dy * dy;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
