package pixelarena.server.battle.character;

import java.util.ArrayList;
import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.Battle;
import pixelarena.server.battle.GameCharacter;
import pixelarena.server.battle.Hitbox;
import pixelarena.server.battle.StatusEffect;

// 류헌
// - 기본 공격: 비도 count 개를 부채꼴(spreadDegrees)로 던짐
//   → 벽에 박힘 → 피격선 → 회수(돌아오며 한 번 더 피해)
// - 궁극기: durationMs 동안 숨음(HIDDEN) → 끝나는 순간 상대 진영 3×3 칸에 원형 피해
public final class Ryuheon extends GameCharacter {

    private static final double HIT_MS = 300; // 적중·베기
    private static final double STRIKE_MS = 450; // 궁극기
    private static final double STRIKE_LONG_MS = 1500; // 그중 오래 남는 칸

    private enum Phase { FLY, STUCK, LINE, RETURN }

    // 비도 하나: (ox, oy)에서 (ux, uy) 방향, wallDist 거리 벽에 박힘
    // - 위치 = 던진 자리 + 방향 × dist
    private static final class Dagger {
        final double ox;
        final double oy;
        final double ux;
        final double uy;
        final double wallDist;
        double dist;
        Phase phase = Phase.FLY;
        double leftMs;
        double totalMs;
        boolean flyHit;
        boolean returnHit;

        Dagger(double ox, double oy, double ux, double uy) {
            this.ox = ox;
            this.oy = oy;
            this.ux = ux;
            this.uy = uy;
            this.wallDist = Math.min(toWall(ox, ux, Game.FIELD_WIDTH), toWall(oy, uy, Game.FIELD_HEIGHT));
        }

        // 축별 벽까지 거리(안 움직이는 축은 무한)
        private static double toWall(double p, double u, double size) {
            if (Math.abs(u) < 1e-9) return Double.MAX_VALUE;
            return (u > 0 ? size - p : -p) / u;
        }

        double x() {
            return ox + ux * dist;
        }

        double y() {
            return oy + uy * dist;
        }

        void enter(Phase next, double ms) {
            phase = next;
            leftMs = ms;
            totalMs = ms;
        }
    }

    private final List<Dagger> daggers = new ArrayList<>();

    public Ryuheon(int slot, GameData data, Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected boolean basicAttack(Battle battle) {
        GameData.Skill skill = basicSkill();
        int dir = Game.forwardY(slot());
        double hx = Hitbox.clamp(handX(skill.param("muzzleX")), 0, Game.FIELD_WIDTH); // 던지는 손
        double hy = y() + dir * Game.BODY_HALF_H;
        for (int k = 0; k < Math.max(1, skill.count()); k++) {
            double a = Battle.fanAngle(skill, k); // 정면 기준 각도
            daggers.add(new Dagger(hx, hy, Math.sin(a), dir * Math.cos(a)));
        }
        return true;
    }

    @Override
    protected void ultimateAttack(Battle battle) {
        apply(StatusEffect.HIDDEN, ultimateSkill().param("durationMs"), 0);
    }

    @Override
    protected void update(double dt, double dtMs, Battle battle) {
        daggers.removeIf(d -> step(d, dt, dtMs, battle));
    }

    // 한 틱 진행: 날아감 → 박힘 → 피격선 → 회수, 회수 끝나면 true
    private boolean step(Dagger d, double dt, double dtMs, Battle battle) {
        GameData.Skill skill = basicSkill();
        GameCharacter target = battle.opponent(this);
        switch (d.phase) {
            case FLY -> {
                d.dist += skill.speed() * dt;
                if (d.dist >= d.wallDist) {
                    d.dist = d.wallDist;
                    d.enter(Phase.STUCK, skill.param("stuckMs"));
                } else if (!d.flyHit && Hitbox.circle(d.x(), d.y(), skill.radius(), target)) {
                    d.flyHit = true; // 맞혀도 벽까지 계속
                    battle.damage(this, target, skill.id(), skill.damage(), d.x(), d.y());
                    battle.addTimedEffect(EffectKind.RYUHEON_HIT, slot(), d.x(), d.y(), d.x(), d.y(), 0, HIT_MS);
                }
            }
            case STUCK, LINE -> {
                d.leftMs -= dtMs;
                if (d.leftMs <= 0) {
                    if (d.phase == Phase.STUCK) {
                        d.enter(Phase.LINE, skill.param("lineMs"));
                    } else {
                        d.enter(Phase.RETURN, 0); // 회수 시작
                    }
                }
            }
            case RETURN -> {
                // 같은 속도로 돌아옴, 지나간 띠(폭 lineWidth)에 상대 있으면 피해
                double bx = d.x();
                double by = d.y();
                d.dist = Math.max(0, d.dist - skill.speed() * dt);
                if (!d.returnHit && Hitbox.segment(bx, by, d.x(), d.y(), skill.param("lineWidth"), target)) {
                    d.returnHit = true;
                    battle.damage(this, target, skill.id(), (int) skill.param("returnDamage"), target.x(),
                            target.y());
                    battle.addTimedEffect(EffectKind.RYUHEON_SLASH, slot(), target.x(), target.y(),
                            target.x() - d.ux, target.y() - d.uy, 0, HIT_MS);
                    battle.addTimedEffect(EffectKind.RYUHEON_HIT, slot(), target.x(), target.y(), target.x(),
                            target.y(), 0, HIT_MS);
                }
                return d.dist <= 0;
            }
        }
        return false;
    }

    // 숨음 끝: 상대 진영 3×3 칸 중심에 원형 피해(여러 칸 걸쳐도 한 번)
    @Override
    protected void onStatusEnded(StatusEffect effect, Battle battle) {
        if (effect != StatusEffect.HIDDEN) return;
        GameData.Skill ult = ultimateSkill();
        GameCharacter target = battle.opponent(this);
        double cellW = Game.FIELD_WIDTH / 3.0;
        double cellH = Game.FIELD_HEIGHT / 2.0 / 3.0;
        double top = Game.enemyHalfTop(slot());
        boolean hit = false;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                double cx = cellW * (col + 0.5);
                double cy = top + cellH * (row + 0.5);
                double ms = Game.ryuheonStrikeLingers(row * 3 + col) ? STRIKE_LONG_MS : STRIKE_MS;
                battle.addTimedEffect(EffectKind.RYUHEON_STRIKE, slot(), cx, cy, cx, cy, ult.radius(), ms);
                if (!hit && Hitbox.circle(cx, cy, ult.radius(), target)) {
                    hit = true;
                    battle.damage(this, target, ult.id(), ult.damage(), cx, cy);
                }
            }
        }
    }

    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer, Battle battle) {
        double width = basicSkill().param("lineWidth");
        for (Dagger d : daggers) {
            double progress = d.totalMs > 0 ? 1 - d.leftMs / d.totalMs : 0;
            switch (d.phase) {
                case FLY -> out.add(Battle.effect(EffectKind.RYUHEON_DAGGER, slot(), d.x(), d.y(), d.x() + d.ux,
                        d.y() + d.uy, 0, 0));
                case STUCK -> out.add(Battle.effect(EffectKind.RYUHEON_STUCK, slot(), d.x(), d.y(), d.x() + d.ux,
                        d.y() + d.uy, 0, progress));
                case LINE -> {
                    out.add(Battle.effect(EffectKind.RYUHEON_LINE, slot(), d.x(), d.y(), d.ox, d.oy, width,
                            progress));
                    out.add(Battle.effect(EffectKind.RYUHEON_STUCK, slot(), d.x(), d.y(), d.x() + d.ux,
                            d.y() + d.uy, 0, progress));
                }
                case RETURN -> {
                    // 남은 피격선과 돌아오는 비도
                    out.add(Battle.effect(EffectKind.RYUHEON_LINE, slot(), d.x(), d.y(), d.ox, d.oy, width, 1));
                    out.add(Battle.effect(EffectKind.RYUHEON_RETURN, slot(), d.x(), d.y(), d.ox, d.oy, width, 0));
                }
            }
        }
    }
}
