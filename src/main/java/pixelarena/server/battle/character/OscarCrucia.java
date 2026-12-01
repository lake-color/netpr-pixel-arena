package pixelarena.server.battle.character;

import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.BattleTools;
import pixelarena.server.battle.GameCharacter;
import pixelarena.server.battle.Hitbox;
import pixelarena.server.battle.StatusEffect;

// 오스카 크루시아.
// 기본 공격: 공격 동작 발사 프레임(castMs 뒤)에 지팡이 줄(muzzleX)에서 정면 벽까지 곧은 레이저(즉시). 벽에 닿은 자리에서 그 벽을 벗어나는 양쪽 45도 두 줄기로 굴절해 다음 벽까지.
//            줄기마다 직사각형 판정, 맞은 줄기마다 따로 피해.
// 궁극기: durationMs 동안 상대 진영 전체에 역장(tickMs 마다 지속 피해 + 강한 둔화).
public final class OscarCrucia extends GameCharacter {

    private static final double LASER_MS = 250;      // 레이저가 남는 시간, 임시값
    private static final double HIT_MS = 300;        // 레이저 적중(공간 파열), 임시값
    private static final double FIELD_HIT_MS = 400;  // 역장 지속 피해(솟는 결정), 임시값
    private static final double FIELD_SLOW_MS = 150; // 역장 둔화는 역장 안에 있는 동안 계속 다시 건다(나가면 곧 풀림), 임시값

    private double fieldLeftMs; // 궁극기 역장 남은 시간
    private double fieldTickMs; // 다음 지속 피해까지 쌓인 시간

    public OscarCrucia(int slot, GameData data, Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected boolean basicAttack(BattleTools battle) {
        int dir = Game.forwardY(slot());
        double y0 = y() + dir * Game.BODY_HALF_H;
        double wall = dir < 0 ? 0 : Game.FIELD_HEIGHT;
        // 지팡이 줄: 내 화면 기준 오른쪽 muzzleX (슬롯 1은 화면이 돌아가 월드에서는 반대)
        double bx = Hitbox.clamp(x() + Game.viewSign(slot()) * basicSkill().param("muzzleX"), 0, Game.FIELD_WIDTH);
        beam(battle, bx, y0, bx, wall);
        // 벽에서 벽을 벗어나는 양쪽 45도로 한 줄기씩, 옆벽(또는 반대쪽 벽)까지
        for (int side = -1; side <= 1; side += 2) {
            double tx = side > 0 ? Game.FIELD_WIDTH - bx : bx;
            double t = Math.min(tx, Game.FIELD_HEIGHT);
            if (t > 0) {
                beam(battle, bx, wall, bx + side * t, wall - dir * t);
            }
        }
        return true;
    }

    @Override
    protected void ultimateAttack(BattleTools battle) {
        fieldLeftMs = ultimateSkill().param("durationMs");
        fieldTickMs = 0;
    }

    // 레이저 줄기 하나: 이펙트 + 맞으면 피해.
    private void beam(BattleTools battle, double x1, double y1, double x2, double y2) {
        GameData.Skill basic = basicSkill();
        double width = basic.param("beamWidth");
        battle.addTimedEffect(EffectKind.OSCAR_LASER, slot(), x1, y1, x2, y2, width, LASER_MS);
        GameCharacter target = battle.opponent(this);
        if (Hitbox.segment(x1, y1, x2, y2, width, target)) {
            battle.damage(this, target, basic.id(), basic.damage(), target.x(), target.y());
            battle.addTimedEffect(EffectKind.OSCAR_HIT, slot(), target.x(), target.y(), target.x(), target.y(), 0,
                    HIT_MS);
        }
    }

    // 역장: 상대가 상대 진영 안에 있으면 둔화, tickMs 마다 지속 피해.
    @Override
    protected void update(double dt, double dtMs, BattleTools battle) {
        if (fieldLeftMs <= 0) {
            return;
        }
        GameData.Skill ult = ultimateSkill();
        GameCharacter target = battle.opponent(this);
        boolean inside = Hitbox.band(Game.enemyHalfTop(slot()), Game.enemyHalfBottom(slot()), target);
        if (inside) {
            target.apply(StatusEffect.SLOW, FIELD_SLOW_MS, ult.param("slowPercent") / 100.0);
        }
        fieldTickMs += dtMs;
        while (fieldTickMs >= ult.param("tickMs")) {
            fieldTickMs -= ult.param("tickMs");
            if (inside) {
                battle.damage(this, target, ult.id(), (int) ult.param("tickDamage"), target.x(), target.y());
                battle.addTimedEffect(EffectKind.OSCAR_FIELD_HIT, slot(), target.x(), target.y(), target.x(),
                        target.y(), 0, FIELD_HIT_MS);
            }
        }
        fieldLeftMs -= dtMs;
    }

    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer, BattleTools battle) {
        if (fieldLeftMs > 0) {
            out.add(BattleTools.effect(EffectKind.OSCAR_FIELD, slot(), 0, Game.enemyHalfTop(slot()),
                    Game.FIELD_WIDTH, Game.enemyHalfBottom(slot()), 0,
                    1 - fieldLeftMs / ultimateSkill().param("durationMs")));
        }
    }
}
