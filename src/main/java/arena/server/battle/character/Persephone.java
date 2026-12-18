package arena.server.battle.character;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Battle;
import arena.server.battle.Fighter;
import arena.server.battle.Hitbox;
import java.util.List;

// 페르세포네(속박)
// - 기본: 손끝에서 정면 벽까지 레이저, 맞으면 속박
// - 궁극기: 보호막 + 왕좌(이동·기본 공격 멈춤) + 상대 진영에 밤 → 대각선 참격 slashCount 번 → 마지막 큰 참격
public final class Persephone extends Fighter {
    public Persephone(Battle battle, int slot, GameData data, Net.Loadout loadout) {
        super(battle, slot, data, loadout);
    }

    // 손끝에서 정면 벽까지 beam 호출 (예고 없이 바로)
    @Override
    protected void basicAttack() {
        double bx = handX(basicSkill().get("beamOffsetX"));
        beam(bx, battle.enemyWall(this));
    }

    // 기본공격 동작: 레이저 한 줄, 맞으면 속박
    private void beam(double bx, double wall) {
        GameData.Skill s = basicSkill();
        double half = s.get("beamWidth") / 2;
        battle.effect(EffectKind.PERSEPHONE_BEAM, slot, bx, y(), bx, wall, s.get("beamWidth"), 250);
        Fighter t = battle.opponent(this);

        // 적중 판정 및 처리, 상태이상 적용
        if (!Hitbox.rect(bx - half, y(), bx + half, wall, t)) return;
        battle.damage(this, t, s.id(), s.damage(), t.x(), t.y());
        t.apply(Status.ROOT, s.get("rootMs"), 0);
        battle.effect(EffectKind.PERSEPHONE_BURST, slot, t.x(), t.y(), t.x(), t.y(), 0, 400);
    }

    // 궁극기: 왕좌·보호막 + 참격 예약 (대각선 slashCount 번 → 마지막 큰 참격)
    @Override
    protected void ultimate() {
        GameData.Skill u = ultSkill();
        apply(Status.CHANNELING, Double.POSITIVE_INFINITY, 0); // 끝은 finalSlash 에서 직접 끔
        setShield((int) u.get("shield"));
        double first = u.get("firstSlashDelayMs");
        int count = (int) u.get("slashCount");
        for (int i = 0; i < count; i++) battle.later(first + i * u.get("slashIntervalMs"), () -> slash());
        double finalAt = first + (count - 1) * u.get("slashIntervalMs") + u.get("slashWarnMs") + u.get("finalDelayMs");
        battle.later(finalAt, () -> finalSlash());
    }

    // 그 순간 상대 자리를 지나는 대각선(좌우 벽을 잇고 상대 진영 안), 예고 뒤 벤다
    private void slash() {
        GameData.Skill u = ultSkill();
        Battle.Point p = battle.targetPoint(this);
        Battle.Half half = battle.enemyHalf(this);
        double room = Math.min(p.y() - half.top(), half.bottom() - p.y()); // 위아래로 기울 수 있는 만큼
        double tilt = (battle.random.nextDouble() * 2 - 1) * Math.min(room, Game.FIELD_W / 2.0);
        double y1 = p.y() - tilt * p.x() / (Game.FIELD_W / 2.0);
        double y2 = p.y() + tilt * (Game.FIELD_W - p.x()) / (Game.FIELD_W / 2.0);
        double w = u.get("slashWidth");
        battle.warn(EffectKind.PERSEPHONE_SLASH_WARN, slot, 0, y1, Game.FIELD_W, y2, w, u.get("slashWarnMs"), () -> cut(y1, y2, w));
    }

    // 예고가 끝난 대각선 참격: 피해 + 둔화
    private void cut(double y1, double y2, double w) {
        GameData.Skill u = ultSkill();
        battle.effect(EffectKind.PERSEPHONE_SLASH, slot, 0, y1, Game.FIELD_W, y2, w, 350);
        Fighter t = battle.opponent(this);

        // 적중 판정 및 처리, 상태이상 적용
        if (!Hitbox.line(0, y1, Game.FIELD_W, y2, w, t)) return;
        battle.damage(this, t, u.id(), (int) u.get("slashDamage"), t.x(), t.y());
        t.apply(Status.SLOW, u.get("slowMs"), u.get("slowPercent") / 100);
    }

    // 상대 진영 가운데 높이 60% 띠를 한 번에 벰 (둔화 없음), 그 뒤 궁극기 종료
    private void finalSlash() {
        GameData.Skill u = ultSkill();
        Battle.Half half = battle.enemyHalf(this);
        double mid = (half.top() + half.bottom()) / 2;
        double h = half.height() * u.get("finalHeightPercent") / 100;
        double top = mid - h / 2;
        double bottom = mid + h / 2;
        battle.warn(EffectKind.PERSEPHONE_FINAL_WARN, slot, 0, top, Game.FIELD_W, bottom, h, u.get("finalWarnMs"), () -> {
            battle.effect(EffectKind.PERSEPHONE_FINAL, slot, 0, top, Game.FIELD_W, bottom, h, 600);
            Fighter t = battle.opponent(this);

            // 적중 판정 및 처리
            if (Hitbox.rect(0, top, Game.FIELD_W, bottom, t)) battle.damage(this, t, u.id(), u.damage(), t.x(), t.y());

            // 궁극기 종료 처리
            remove(Status.CHANNELING);
            setShield(0);
        });
    }

    // 궁극기 중 밤·왕좌 이펙트
    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer) {
        if (!has(Status.CHANNELING)) return;
        Battle.Half half = battle.enemyHalf(this);
        out.add(new Game.EffectView(EffectKind.PERSEPHONE_NIGHT, slot, 0, (float) half.top(), Game.FIELD_W,
                (float) half.bottom(), 0, 0));
        out.add(new Game.EffectView(EffectKind.PERSEPHONE_THRONE, slot, (float) x(), (float) y(), 0, 0, 0, 0));
    }
}
