package arena.server.battle.character;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Battle;
import arena.server.battle.Fighter;
import arena.server.battle.Hitbox;

// 노바(저격)
// - 기본: 상대 자리에 조준선 고정 → aimDelayMs 뒤 격발 (총구 → 조준선 레이저 + 원 범위 피해)
// - 궁극기: durationMs 동안 이동 속도·기본 공격 쿨타임·범위·피해 강화
public final class Nova extends Fighter {
    public Nova(Battle battle, int slot, GameData data, Net.Loadout loadout) {
        super(battle, slot, data, loadout);
    }

    // 상대 자리에 조준선 표시, aimDelayMs 뒤 fire 호출
    @Override
    protected void basicAttack() {
        Battle.Point aim = battle.targetPoint(this);
        double radius = basicSkill().get("radius") * (1 + ultPercent("basicRadiusPercent")); // 궁극기 중이면 범위 강화
        battle.warn(EffectKind.NOVA_AIM, slot, aim.x(), aim.y(), aim.x(), aim.y(), radius, basicSkill().get("aimDelayMs"),
                () -> fire(aim, radius));
    }

    // 기본공격 동작: 총구에서 조준선까지 레이저 + 원 범위 피해
    private void fire(Battle.Point aim, double radius) {
        if (hp() <= 0) return;
        double gunY = y() + forward() * Game.BODY_HALF_H;
        EffectKind blast = has(Status.EMPOWERED) ? EffectKind.NOVA_BLAST_EMPOWERED : EffectKind.NOVA_BLAST;
        battle.effect(EffectKind.NOVA_LASER, slot, x(), gunY, aim.x(), aim.y(), 0, 300);
        battle.effect(blast, slot, aim.x(), aim.y(), aim.x(), aim.y(), radius, 300);
        Fighter t = battle.opponent(this);

        // 적중 판정 및 처리
        int damage = (int) Math.round(basicSkill().damage() * (1 + ultPercent("basicDamagePercent")));
        if (Hitbox.circle(aim.x(), aim.y(), radius, t)) battle.damage(this, t, basicSkill().id(), damage, aim.x(), aim.y());
    }

    // 궁극기 강화 중이면 수치(%) / 100, 아니면 0
    private double ultPercent(String key) {
        return has(Status.EMPOWERED) ? ultSkill().get(key) / 100 : 0;
    }

    // 궁극기 지속시간 중 기본공격 쿨타임 감소
    @Override
    protected double basicCooldownCut() {
        return ultPercent("basicCooldownPercent");
    }

    // 궁극기 지속시간 동안 강화 버프, 이속증가
    @Override
    protected void ultimate() {
        double ms = ultSkill().get("durationMs");
        apply(Status.EMPOWERED, ms, 0);
        apply(Status.SPEED_UP, ms, ultSkill().get("moveSpeedPercent") / 100);
    }
}
