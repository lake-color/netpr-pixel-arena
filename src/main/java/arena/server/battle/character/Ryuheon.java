package arena.server.battle.character;

import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import arena.server.battle.Battle;
import arena.server.battle.Fighter;
import arena.server.battle.Hitbox;
import java.util.ArrayList;
import java.util.List;

// 류헌(비도·은신)
// - 기본: 비도 count 개 부채꼴 → 벽에 박힘 → 피격선 → 같은 속도로 돌아오며 선 위 피해
// - 궁극기: durationMs 동안 숨음(상대에게 위치 안 보냄) → 상대 진영 3×3 칸 중심 원 범위 피해
public final class Ryuheon extends Fighter {

    // 날아가는 비도 하나(맞은 적은 한 번만)
    private final class Dagger {
        final double fromX;
        final double fromY;
        final double toX; // 처음 닿는 벽
        final double toY;
        double t; // 0 → 1
        boolean hit;

        Dagger(double fromX, double fromY, double angle) {
            this.fromX = fromX;
            this.fromY = fromY;
            double dx = Math.sin(angle) * Game.sign(slot);
            double dy = Math.cos(angle) * forward();
            double reach = Math.min(wallDistance(fromX, dx, Game.FIELD_W), wallDistance(fromY, dy, Game.FIELD_H));
            toX = fromX + dx * reach;
            toY = fromY + dy * reach;
        }

        double length() {
            return Math.hypot(toX - fromX, toY - fromY);
        }

        double x() {
            return fromX + (toX - fromX) * t;
        }

        double y() {
            return fromY + (toY - fromY) * t;
        }
    }

    private final List<Dagger> flying = new ArrayList<>();

    public Ryuheon(Battle battle, int slot, GameData data, Net.Loadout loadout) {
        super(battle, slot, data, loadout);
    }

    // from 에서 dir 방향으로 벽까지 거리
    private static double wallDistance(double from, double dir, double size) {
        if (dir > 0) return (size - from) / dir;
        if (dir < 0) return -from / dir;
        return Double.MAX_VALUE;
    }

    // 비도 count 개를 부채꼴로 던지고 fly 호출 (매 틱 이동)
    @Override
    protected void basicAttack() {
        GameData.Skill s = basicSkill();
        int count = (int) s.get("count");
        double spread = Math.toRadians(s.get("spreadDegrees"));
        boolean flyLoopRunning = !flying.isEmpty();
        for (int i = 0; i < count; i++) {
            double a = count == 1 ? 0 : -spread / 2 + spread * i / (count - 1);
            flying.add(new Dagger(handX(s.get("muzzleX")), y(), a));
        }
        if (!flyLoopRunning) battle.later(0, () -> fly()); // 이미 fly 가 돌고 있으면 새 비도도 거기서 같이 움직임
    }

    // 기본공격 동작: 매 틱 비도 이동, 맞으면 피해, 벽에 닿으면 stick
    private void fly() {
        GameData.Skill s = basicSkill();
        Fighter t = battle.opponent(this);
        double step = s.get("speed") / Game.TICK_RATE;
        for (Dagger d : List.copyOf(flying)) {
            d.t = Math.min(1, d.t + step / d.length());

            // 적중 판정 및 처리 (비도마다 한 번)
            if (!d.hit && Hitbox.circle(d.x(), d.y(), s.get("radius"), t)) {
                d.hit = true;
                battle.damage(this, t, s.id(), s.damage(), d.x(), d.y());
                battle.effect(EffectKind.RYUHEON_HIT, slot, d.x(), d.y(), d.x(), d.y(), 0, 300);
            }
            if (d.t < 1) continue;
            flying.remove(d);
            stick(d);
        }
        if (!flying.isEmpty()) battle.later(1000.0 / Game.TICK_RATE, () -> fly());
    }

    // 박힘(stuckMs) → 피격선 예고(lineMs) → 돌아옴
    private void stick(Dagger d) {
        GameData.Skill s = basicSkill();
        double pointX = 2 * d.toX - d.fromX; // 날아온 방향으로 한 번 더 간 점 = 칼끝이 향하는 쪽
        double pointY = 2 * d.toY - d.fromY;
        battle.effect(EffectKind.RYUHEON_STUCK, slot, d.toX, d.toY, pointX, pointY, 0, s.get("stuckMs") + s.get("lineMs"));
        battle.later(s.get("stuckMs"), () -> battle.warn(EffectKind.RYUHEON_LINE, slot, d.toX, d.toY, d.fromX, d.fromY,
                s.get("lineWidth"), s.get("lineMs"), () -> comeBack(d)));
    }

    // 벽 → 던진 자리로 돌아오며 피격선 위 상대에게 피해
    private void comeBack(Dagger d) {
        GameData.Skill s = basicSkill();
        double backMs = d.length() / s.get("speed") * 1000;
        battle.effect(EffectKind.RYUHEON_RETURN, slot, d.toX, d.toY, d.fromX, d.fromY, s.get("lineWidth"), backMs);
        Fighter t = battle.opponent(this);

        // 적중 판정 및 처리
        if (!Hitbox.line(d.toX, d.toY, d.fromX, d.fromY, s.get("lineWidth"), t)) return;
        battle.damage(this, t, s.id(), (int) s.get("returnDamage"), t.x(), t.y());
        double dx = (d.fromX - d.toX) / d.length(); // 돌아오는 방향(길이 1)
        double dy = (d.fromY - d.toY) / d.length();
        battle.effect(EffectKind.RYUHEON_SLASH, slot, t.x(), t.y(), t.x() - dx, t.y() - dy, 0, 300);
        battle.effect(EffectKind.RYUHEON_HIT, slot, t.x(), t.y(), t.x(), t.y(), 0, 300);
    }

    // 궁극기: durationMs 동안 은신
    @Override
    protected void ultimate() {
        apply(Status.HIDDEN, ultSkill().get("durationMs"), 0);
    }

    // 은신이 끝나면 9칸 동시 타격 (최대 1회 적중)
    @Override
    protected void statusEnded(Status s) {
        if (s != Status.HIDDEN) return;
        GameData.Skill u = ultSkill();
        Battle.Half half = battle.enemyHalf(this);
        double r = u.get("radius");
        boolean hit = false;
        Fighter t = battle.opponent(this);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                double cx = Game.FIELD_W * (col + 0.5) / 3;
                double cy = half.top() + half.height() * (row + 0.5) / 3;
                int cell = row * 3 + col;
                boolean shuriken = cell == 1 || cell == 3 || cell == 8; // 수리검 칸은 오래 돎
                if (shuriken) battle.effect(EffectKind.RYUHEON_SHURIKEN, slot, cx, cy, cx, cy, r, 1500);
                else battle.effect(EffectKind.RYUHEON_STRIKE, slot, cx, cy, cx, cy, r, 450);
                hit |= Hitbox.circle(cx, cy, r, t);
            }
        }

        // 적중 판정 및 처리
        if (hit) battle.damage(this, t, u.id(), u.damage(), t.x(), t.y());
    }

    // 날아가는 비도
    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer) {
        for (Dagger d : flying) {
            out.add(new Game.EffectView(EffectKind.RYUHEON_DAGGER, slot, (float) d.x(), (float) d.y(),
                    (float) d.toX, (float) d.toY, 0, (float) d.t));
        }
    }
}
