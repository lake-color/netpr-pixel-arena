package pixelarena.server.battle.character;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.BattleTools;
import pixelarena.server.battle.GameCharacter;
import pixelarena.server.battle.Hitbox;
import pixelarena.server.battle.StatusEffect;

// 나자르.
// 기본 공격: 상대 위치를 고정(숨었으면 상대 진영 안 무작위) → delayMs 뒤 상대 진영 벽부터 그 위치까지 촉수(세로 직사각형).
//            맞으면 피해 + 받는 피해 증가(VULNERABLE, 중첩 없음, 다시 맞으면 시간만 다시 채움).
// 궁극기: durationMs 동안 상대와 실로 연결. 받는 피해를 줄이고(줄인 피해가 ignoreBelow 이하면 무시),
//         줄이기 전 피해의 reflectPercent% 를 상대에게 준다(무시돼도 똑같이).
public final class Nazar extends GameCharacter {

    private static final double TENTACLE_MS = 350; // 촉수 타격 이펙트, 임시값

    // 고정된 위치 하나. leftMs 뒤에 촉수가 때린다.
    private static final class Tentacle {
        final double x;
        final double y;
        final double totalMs;
        double leftMs;

        Tentacle(double x, double y, double delayMs) {
            this.x = x;
            this.y = y;
            this.totalMs = delayMs;
            this.leftMs = delayMs;
        }
    }

    private final List<Tentacle> tentacles = new ArrayList<>();
    private double linkLeftMs; // 궁극기 실 남은 시간

    public Nazar(int slot, GameData data, Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected boolean basicAttack(BattleTools battle) {
        GameCharacter target = battle.opponent(this);
        if (target.hp() <= 0) {
            return false;
        }
        double[] at = target.hidden() ? battle.randomEnemyPoint(this) : new double[]{target.x(), target.y()};
        tentacles.add(new Tentacle(at[0], at[1], basicSkill().param("delayMs")));
        return true;
    }

    @Override
    protected void ultimateAttack(BattleTools battle) {
        linkLeftMs = ultimateSkill().param("durationMs");
    }

    // 실: 반사(줄이기 전 피해 기준) → 줄인 피해(작으면 0).
    @Override
    protected int incomingDamage(GameCharacter attacker, int amount, BattleTools battle) {
        if (linkLeftMs <= 0) {
            return amount;
        }
        GameData.Skill ult = ultimateSkill();
        int reflect = (int) Math.round(amount * ult.param("reflectPercent") / 100);
        if (reflect > 0) {
            battle.damage(this, attacker, ult.id(), reflect, attacker.x(), attacker.y());
        }
        int reduced = (int) Math.round(amount * (1 - ult.param("reductionPercent") / 100));
        return reduced <= ult.param("ignoreBelow") ? 0 : reduced;
    }

    // 상대 진영 벽 y.
    private double enemyWall() {
        return Game.forwardY(slot()) < 0 ? 0 : Game.FIELD_HEIGHT;
    }

    @Override
    protected void update(double dt, double dtMs, BattleTools battle) {
        if (linkLeftMs > 0) {
            linkLeftMs -= dtMs;
        }
        GameData.Skill basic = basicSkill();
        double width = basic.param("tentacleWidth");
        double wall = enemyWall();
        Iterator<Tentacle> it = tentacles.iterator();
        while (it.hasNext()) {
            Tentacle tc = it.next();
            tc.leftMs -= dtMs;
            if (tc.leftMs > 0) {
                continue;
            }
            it.remove();
            if (hp() <= 0) {
                continue;
            }
            battle.addTimedEffect(EffectKind.NAZAR_TENTACLE, slot(), tc.x, wall, tc.x, tc.y, width, TENTACLE_MS);
            GameCharacter target = battle.opponent(this);
            if (Hitbox.column(tc.x, width, Math.min(wall, tc.y), Math.max(wall, tc.y), target)) {
                battle.damage(this, target, basic.id(), basic.damage(), target.x(), target.y());
                target.apply(StatusEffect.VULNERABLE, basic.param("vulnerableMs"),
                        basic.param("vulnerablePercent") / 100.0);
            }
        }
    }

    // 실(나자르 → 상대) → 촉수 예고. 숨은 상대에게 이어진 실은 상대 위치가 드러나므로 상대 본인 화면에만 보낸다.
    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer, BattleTools battle) {
        if (linkLeftMs > 0) {
            GameCharacter target = battle.opponent(this);
            boolean visible = !(viewer >= 0 && viewer != target.slot() && target.hidden());
            if (visible && target.hp() > 0) {
                out.add(BattleTools.effect(EffectKind.NAZAR_LINK, slot(), x(), y(), target.x(), target.y(), 0,
                        1 - linkLeftMs / ultimateSkill().param("durationMs")));
            }
        }
        double width = basicSkill().param("tentacleWidth");
        for (Tentacle tc : tentacles) {
            out.add(BattleTools.effect(EffectKind.NAZAR_TENTACLE_WARN, slot(), tc.x, enemyWall(), tc.x, tc.y, width,
                    1 - tc.leftMs / tc.totalMs));
        }
    }
}
