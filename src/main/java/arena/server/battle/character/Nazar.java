package arena.server.battle.character;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Battle;
import arena.server.battle.Fighter;
import arena.server.battle.Hitbox;
import java.util.List;

// 나자르(반사 탱커)
// - 기본: 상대 자리 고정 → 예고 → 상대 벽부터 그 자리까지 촉수, 맞으면 받는 피해 증가
// - 궁극기: 실로 연결, 받는 피해 줄임 (일정 수치 이하면 무시) + 줄이기 전 피해의 일부를 상대에게
public final class Nazar extends Fighter {
    private double linkLeft; // 남은 궁극기 지속시간

    public Nazar(int slot, GameData data, Net.Loadout loadout) {
        super(slot, data, loadout);
    }

    // 상대 자리에 예고 표시, delayMs 뒤 strike 호출
    @Override
    protected void basicAttack(Battle b) {
        Battle.Point p = b.targetPoint(this);
        double wall = b.enemyWall(this);
        double w = basicSkill().get("tentacleWidth");
        b.warn(EffectKind.NAZAR_TENTACLE_WARN, slot, p.x(), wall, p.x(), p.y(), w, basicSkill().get("delayMs"),
                () -> strike(p, wall, w, b));
    }

    // 기본공격 동작: 상대 벽부터 고정한 자리까지 촉수
    private void strike(Battle.Point p, double wall, double w, Battle b) {
        if (hp() <= 0) return;
        GameData.Skill s = basicSkill();
        b.effect(EffectKind.NAZAR_TENTACLE, slot, p.x(), wall, p.x(), p.y(), w, 350);
        Fighter t = b.opponent(this);

        // 적중 판정 및 처리, 상태이상 적용
        if (!Hitbox.rect(p.x() - w / 2, wall, p.x() + w / 2, p.y(), t)) return;
        b.damage(this, t, s.id(), s.damage(), t.x(), t.y());
        t.apply(Status.VULNERABLE, s.get("vulnerableMs"), s.get("vulnerablePercent") / 100);
    }

    @Override
    protected void ultimate(Battle b) {
        linkLeft = ultSkill().get("durationMs");
        b.later(linkLeft, () -> linkLeft = 0);
    }

    // 실 연결 중: 반사(다시 반사 안 됨) + 피해 줄이기
    @Override
    protected int incoming(Fighter attacker, String skillId, int amount, Battle b) {
        if (linkLeft <= 0 || attacker == this) return amount;
        GameData.Skill u = ultSkill();
        int reflect = (int) Math.round(amount * u.get("reflectPercent") / 100);
        boolean isReflection = skillId.equals(u.id()); // 이미 반사처리 된 피해인지 판정

        // 무한 반사 방지 및 피해감소 처리 (ignoreBelow 이하 데미지면 0 데미지)
        if (reflect > 0 && attacker.hp() > 0 && !isReflection) b.damage(this, attacker, u.id(), reflect, attacker.x(), attacker.y());
        int reduced = (int) Math.round(amount * (1 - u.get("reductionPercent") / 100));
        return reduced <= u.get("ignoreBelow") ? 0 : reduced;
    }

    // 실: 상대가 숨었으면 내 화면에 안 보냄
    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer, Battle b) {
        Fighter t = b.opponent(this);
        if (linkLeft <= 0 || (t.hidden() && viewer == slot)) return;
        out.add(new Game.EffectView(EffectKind.NAZAR_LINK, slot, (float) x(), (float) y(), (float) t.x(),
                (float) t.y(), 0, 0));
    }
}
