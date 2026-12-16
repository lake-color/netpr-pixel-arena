package arena.server.battle.character;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Battle;
import arena.server.battle.Fighter;
import arena.server.battle.Hitbox;

// 노바(저격)
// - 기본: 상대 자리에 조준선 고정 → aimDelayMs 뒤 격발(총구 → 조준선 레이저 + 원 범위 피해)
// - 궁극기: durationMs 동안 이동 속도·기본 공격 쿨타임·범위·피해 강화
public final class Nova extends Fighter {
    public Nova(int slot, GameData data, Net.Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected void basicAttack(Battle b) {
        Battle.Point aim = b.targetPoint(this);
        double radius = basicSkill().get("radius") * (1 + ultPercent("basicRadiusPercent"));
        b.warn(EffectKind.NOVA_AIM, slot, aim.x(), aim.y(), aim.x(), aim.y(), radius, basicSkill().get("aimDelayMs"),
                () -> fire(aim, radius, b));
    }

    private void fire(Battle.Point aim, double radius, Battle b) {
        if (hp() <= 0) return;
        double gunY = y() + forward() * Game.BODY_HALF_H;
        EffectKind blast = has(Status.EMPOWERED) ? EffectKind.NOVA_BLAST_EMPOWERED : EffectKind.NOVA_BLAST;
        b.effect(EffectKind.NOVA_LASER, slot, x(), gunY, aim.x(), aim.y(), 0, 300);
        b.effect(blast, slot, aim.x(), aim.y(), aim.x(), aim.y(), radius, 300);
        Fighter t = b.opponent(this);
        int damage = (int) Math.round(basicSkill().damage() * (1 + ultPercent("basicDamagePercent")));
        if (Hitbox.circle(aim.x(), aim.y(), radius, t)) b.damage(this, t, basicSkill().id(), damage, aim.x(), aim.y());
    }

    // 강화 중이면 궁극기 수치(%) / 100, 아니면 0
    private double ultPercent(String key) {
        return has(Status.EMPOWERED) ? ultSkill().get(key) / 100 : 0;
    }

    @Override
    protected double basicCooldownCut() {
        return ultPercent("basicCooldownPercent");
    }

    @Override
    protected void ultimate(Battle b) {
        double ms = ultSkill().get("durationMs");
        apply(Status.EMPOWERED, ms, 0);
        apply(Status.SPEED_UP, ms, ultSkill().get("moveSpeedPercent") / 100);
    }
}
