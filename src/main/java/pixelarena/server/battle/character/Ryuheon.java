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

// 류헌.
// 기본 공격: 비도가 정면 벽까지 날아감 → 벽에 박힘 → 피격선 → 회수(돌아오며 한 번 더 피해).
// 궁극기: durationMs 동안 숨음(HIDDEN). 숨음이 끝나는 순간 상대 진영 3×3 칸에 원형 피해.
public final class Ryuheon extends GameCharacter {

    private static final double HIT_MS = 300;          // 적중·베기 이펙트, 임시값
    private static final double STRIKE_MS = 450;       // 궁극기 이펙트, 임시값
    private static final double STRIKE_LONG_MS = 1500; // 그중 오래 남아 도는 칸, 임시값

    private enum Phase { FLY, STUCK, LINE, RETURN }

    private static final class Dagger {
        final double x;
        final double originY; // 던진 자리(회수 끝점)
        final int dir;        // 월드 y 진행 방향
        double y;             // 날아가는 위치 → 박힌 벽 위치
        double returnY;       // 돌아오는 비도의 지금 위치
        Phase phase = Phase.FLY;
        double leftMs;
        double totalMs;
        boolean flyHit;
        boolean returnHit;

        Dagger(double x, double y, int dir) {
            this.x = x;
            this.y = y;
            this.originY = y;
            this.dir = dir;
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
    protected boolean basicAttack(BattleTools battle) {
        int dir = Game.forwardY(slot());
        daggers.add(new Dagger(x(), y() + dir * Game.BODY_HALF_H, dir));
        return true;
    }

    @Override
    protected void ultimateAttack(BattleTools battle) {
        apply(StatusEffect.HIDDEN, ultimateSkill().param("durationMs"), 0);
    }

    @Override
    protected void update(double dt, double dtMs, BattleTools battle) {
        GameData.Skill skill = basicSkill();
        GameCharacter target = battle.opponent(this);
        Iterator<Dagger> it = daggers.iterator();
        while (it.hasNext()) {
            Dagger d = it.next();
            if (d.phase == Phase.FLY) {
                d.y += d.dir * skill.speed() * dt;
                double wall = d.dir < 0 ? 0 : Game.FIELD_HEIGHT;
                if ((wall - d.y) * d.dir <= 0) {
                    d.y = wall;
                    d.enter(Phase.STUCK, skill.param("stuckMs"));
                } else if (!d.flyHit && Hitbox.circle(d.x, d.y, skill.radius(), target)) {
                    d.flyHit = true; // 맞혀도 벽까지 계속 날아간다
                    battle.damage(this, target, skill.id(), skill.damage(), d.x, d.y);
                    battle.addTimedEffect(EffectKind.RYUHEON_HIT, slot(), d.x, d.y, d.x, d.y, 0, HIT_MS);
                }
                continue;
            }
            if (d.phase == Phase.RETURN) {
                // 피격선을 따라 날아갈 때와 같은 속도로 돌아온다. 지나간 구간(폭 lineWidth 직사각형)에 상대가 있으면 피해.
                double before = d.returnY;
                d.returnY -= d.dir * skill.speed() * dt;
                boolean arrived = (d.originY - d.returnY) * -d.dir <= 0;
                if (arrived) {
                    d.returnY = d.originY;
                }
                double top = Math.min(before, d.returnY);
                double bottom = Math.max(before, d.returnY);
                if (!d.returnHit && Hitbox.column(d.x, skill.param("lineWidth"), top, bottom, target)) {
                    d.returnHit = true;
                    battle.damage(this, target, skill.id(), (int) skill.param("returnDamage"), target.x(),
                            target.y());
                    battle.addTimedEffect(EffectKind.RYUHEON_SLASH, slot(), target.x(), target.y(), d.x,
                            target.y() - d.dir, 0, HIT_MS);
                    battle.addTimedEffect(EffectKind.RYUHEON_HIT, slot(), target.x(), target.y(), target.x(),
                            target.y(), 0, HIT_MS);
                }
                if (arrived) {
                    it.remove();
                }
                continue;
            }
            d.leftMs -= dtMs;
            if (d.leftMs > 0) {
                continue;
            }
            switch (d.phase) {
                case STUCK -> d.enter(Phase.LINE, skill.param("lineMs"));
                default -> { // LINE 끝 → 회수 시작
                    d.returnY = d.y;
                    d.enter(Phase.RETURN, 0);
                }
            }
        }
    }

    // 궁극기: 숨음이 끝나는 순간 상대 쪽 전장을 3×3으로 나눈 각 칸 중심에 원형 피해. 여러 곳에 걸쳐도 한 번만 맞는다.
    @Override
    protected void onStatusEnded(StatusEffect effect, BattleTools battle) {
        if (effect != StatusEffect.HIDDEN) {
            return;
        }
        GameData.Skill ult = ultimateSkill();
        GameCharacter target = battle.opponent(this);
        double cellW = Game.FIELD_WIDTH / 3.0;
        double cellH = Game.FIELD_HEIGHT / 2.0 / 3.0;
        double top = slot() == 0 ? 0 : Game.FIELD_HEIGHT / 2.0; // 슬롯 0의 상대 진영은 위쪽 절반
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
    protected void addEffects(List<Game.EffectView> out, int viewer, BattleTools battle) {
        double width = basicSkill().param("lineWidth");
        for (Dagger d : daggers) {
            double progress = d.totalMs > 0 ? 1 - d.leftMs / d.totalMs : 0;
            switch (d.phase) {
                case FLY -> out.add(BattleTools.effect(EffectKind.RYUHEON_DAGGER, slot(), d.x, d.y, d.x, d.y + d.dir, 0,
                        0));
                case STUCK -> out.add(BattleTools.effect(EffectKind.RYUHEON_STUCK, slot(), d.x, d.y, d.x, d.y + d.dir, 0,
                        progress));
                case LINE -> {
                    out.add(BattleTools.effect(EffectKind.RYUHEON_LINE, slot(), d.x, d.y, d.x, d.originY, width,
                            progress));
                    out.add(BattleTools.effect(EffectKind.RYUHEON_STUCK, slot(), d.x, d.y, d.x, d.y + d.dir, 0,
                            progress));
                }
                case RETURN -> {
                    // 남은 피격선(지금 위치 ~ 던진 자리)과 돌아오는 비도
                    out.add(BattleTools.effect(EffectKind.RYUHEON_LINE, slot(), d.x, d.returnY, d.x, d.originY, width, 1));
                    out.add(BattleTools.effect(EffectKind.RYUHEON_RETURN, slot(), d.x, d.returnY, d.x, d.originY, width,
                            0));
                }
            }
        }
    }
}
