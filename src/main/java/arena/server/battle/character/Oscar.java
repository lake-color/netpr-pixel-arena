package arena.server.battle.character;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Battle;
import arena.server.battle.Fighter;
import arena.server.battle.Hitbox;

// 오스카 크루시아(굴절 레이저·역장)
// - 기본: 지팡이에서 정면 벽까지 레이저 → 벽에서 양쪽 45도로 굴절해 다음 벽까지(줄기마다 따로 피해)
// - 궁극기: durationMs 동안 상대 진영 전체에 역장, tickMs 마다 작은 피해 + 둔화
public final class Oscar extends Fighter {
    public Oscar(Battle battle, int slot, GameData data, Net.Loadout loadout) {
        super(battle, slot, data, loadout);
    }

    // 정면 벽까지 한 줄 + 벽에서 양쪽 45도로 꺾인 두 줄, 줄마다 beam 호출
    @Override
    protected void basicAttack() {
        double sx = handX(basicSkill().get("muzzleX"));
        double wall = battle.enemyWall(this);
        beam(sx, y(), sx, wall);
        for (int side = -1; side <= 1; side += 2) { // 왼쪽, 오른쪽
            double toSideWall = side > 0 ? Game.FIELD_W - sx : sx;
            double len = Math.min(toSideWall, Game.FIELD_H); // 45도라 x·y 로 같은 만큼 감: 옆 벽이나 반대쪽 벽까지
            beam(sx, wall, sx + side * len, wall - forward() * len);
        }
    }

    // 기본공격 동작: 레이저 한 줄
    private void beam(double x1, double y1, double x2, double y2) {
        GameData.Skill s = basicSkill();
        double w = s.get("beamWidth");
        battle.effect(EffectKind.OSCAR_LASER, slot, x1, y1, x2, y2, w, 250);
        Fighter t = battle.opponent(this);

        // 적중 판정 및 처리
        if (!Hitbox.line(x1, y1, x2, y2, w, t)) return;
        battle.damage(this, t, s.id(), s.damage(), t.x(), t.y());
        battle.effect(EffectKind.OSCAR_HIT, slot, t.x(), t.y(), t.x(), t.y(), 0, 300);
    }

    // 궁극기: 상대 진영에 역장, tickMs 마다 pulse
    @Override
    protected void ultimate() {
        GameData.Skill u = ultSkill();
        Battle.Half half = battle.enemyHalf(this);
        battle.effect(EffectKind.OSCAR_FIELD, slot, 0, half.top(), Game.FIELD_W, half.bottom(), 0, u.get("durationMs")); // 진행도 0 → 1
        int ticks = (int) (u.get("durationMs") / u.get("tickMs"));
        for (int i = 1; i <= ticks; i++) battle.later(i * u.get("tickMs"), () -> pulse());
    }

    // 역장 지속 중 1틱 분량 처리
    private void pulse() {
        GameData.Skill u = ultSkill();
        Fighter t = battle.opponent(this);

        // 적중 처리, 상태이상 적용
        if (t.hp() <= 0) return; // 상대가 쓰러졌으면 건너뜀
        battle.damage(this, t, u.id(), (int) u.get("tickDamage"), t.x(), t.y());
        t.apply(Status.SLOW, u.get("tickMs") + 50, u.get("slowPercent") / 100);
        if (!t.hidden()) battle.effect(EffectKind.OSCAR_FIELD_HIT, slot, t.x(), t.y(), t.x(), t.y(), 0, 400);
    }
}
