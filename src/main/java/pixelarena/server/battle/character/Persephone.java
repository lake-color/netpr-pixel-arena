package pixelarena.server.battle.character;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.BattleTools;
import pixelarena.server.battle.GameCharacter;
import pixelarena.server.battle.Hitbox;
import pixelarena.server.battle.StatusEffect;

// 페르세포네.
// 기본 공격: 공격 동작 시작 → castMs 뒤 손끝 줄을 따라 정면 벽까지 빔. 맞으면 피해 + 속박(ROOT).
// 궁극기: 왕좌에 앉아(CHANNELING: 이동·기본 공격 멈춤) 상대 진영에 밤.
//         대각선 참격 slashCount번(둔화 SLOW) → 마지막 큰 참격.
public final class Persephone extends GameCharacter {

    private static final double BEAM_MS = 250;          // 빔이 남는 시간, 임시값
    private static final double BURST_MS = 400;         // 빔 적중 이펙트(꽃), 임시값
    private static final double SLASH_MS = 350;         // 참격 이펙트, 임시값
    private static final double FINAL_MS = 600;         // 마지막 큰 참격 이펙트, 임시값
    private static final double SLASH_MARGIN = 10;      // 참격선이 상대 진영 위아래 끝에서 떨어지는 거리, 임시값
    private static final double SLASH_MIN_SLOPE = 0.25; // 참격이 대각선으로 보이도록 최소 기울기(약 14도), 임시값

    // 궁극기 진행(밤). elapsedMs 기준으로 참격·마지막 참격 시각을 정한다.
    // 궁극기 정지(컷신)가 끝난 뒤 firstSlashDelayMs 가 지나야 첫 참격 예고가 뜬다.
    private static final class Night {
        double elapsedMs;
        int issued; // 예고를 시작한 참격 수

        Night(double firstDelayMs) {
            this.elapsedMs = -firstDelayMs; // 0이 되면 첫 참격 예고
        }
    }

    // 참격 하나: 좌우 벽을 잇는 선 (x1, y1) → (x2, y2). 예고 leftMs 뒤에 벤다.
    private static final class Slash {
        final double x1;
        final double y1;
        final double x2;
        final double y2;
        final double totalMs;
        double leftMs;

        Slash(double x1, double y1, double x2, double y2, double ms) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
            this.totalMs = ms;
            this.leftMs = ms;
        }
    }

    private final List<double[]> casts = new ArrayList<>(); // 기본 공격 준비: {빔까지 남은 ms}
    private final List<Night> nights = new ArrayList<>();
    private final List<Slash> slashes = new ArrayList<>();

    public Persephone(int slot, GameData data, Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected boolean basicAttack(BattleTools battle) {
        casts.add(new double[]{basicSkill().param("castMs")});
        return true;
    }

    @Override
    protected void ultimateAttack(BattleTools battle) {
        apply(StatusEffect.CHANNELING);
        nights.add(new Night(ultimateSkill().param("firstSlashDelayMs")));
    }

    @Override
    protected void update(double dt, double dtMs, BattleTools battle) {
        Iterator<double[]> ci = casts.iterator();
        while (ci.hasNext()) {
            double[] c = ci.next();
            c[0] -= dtMs;
            if (c[0] <= 0) {
                ci.remove();
                beam(battle);
            }
        }
        GameData.Skill ult = ultimateSkill();
        Iterator<Night> ni = nights.iterator();
        while (ni.hasNext()) {
            Night n = ni.next();
            n.elapsedMs += dtMs;
            int count = (int) ult.param("slashCount");
            while (n.issued < count && n.elapsedMs >= n.issued * ult.param("slashIntervalMs")) {
                n.issued++;
                issueSlash(battle);
            }
            if (n.elapsedMs >= finalAt(ult)) {
                ni.remove();
                remove(StatusEffect.CHANNELING);
                finalSlash(battle);
            }
        }
        Iterator<Slash> si = slashes.iterator();
        while (si.hasNext()) {
            Slash sl = si.next();
            sl.leftMs -= dtMs;
            if (sl.leftMs > 0) {
                continue;
            }
            si.remove();
            double width = ult.param("slashWidth");
            battle.addTimedEffect(EffectKind.PERSEPHONE_SLASH, slot(), sl.x1, sl.y1, sl.x2, sl.y2, width, SLASH_MS);
            GameCharacter target = battle.opponent(this);
            if (Hitbox.line(sl.x1, sl.y1, sl.x2, sl.y2, width, target)) {
                battle.damage(this, target, ult.id(), (int) ult.param("slashDamage"), target.x(), target.y());
                target.apply(StatusEffect.SLOW, ult.param("slowMs"), ult.param("slowPercent") / 100.0); // 둔화는 이 참격에만
            }
        }
    }

    // 손끝 줄을 따라 정면 벽까지 곧은 레이저(즉시). 닿으면 피해 + 그 자리에 꽃 이펙트 + 속박.
    private void beam(BattleTools battle) {
        if (hp() <= 0) {
            return;
        }
        GameData.Skill basic = basicSkill();
        int dir = Game.forwardY(slot());
        // 판정선 = 손끝 줄: 내 화면 기준 오른쪽 beamOffsetX (슬롯 1은 화면이 돌아가 월드에서는 왼쪽).
        double bx = x() + Game.viewSign(slot()) * basic.param("beamOffsetX");
        double y0 = y() + dir * Game.BODY_HALF_H;
        double wall = dir < 0 ? 0 : Game.FIELD_HEIGHT;
        double width = basic.param("beamWidth");
        battle.addTimedEffect(EffectKind.PERSEPHONE_BEAM, slot(), bx, y0, bx, wall, width, BEAM_MS);
        GameCharacter target = battle.opponent(this);
        if (Hitbox.column(bx, width, Math.min(y0, wall), Math.max(y0, wall), target)) {
            battle.damage(this, target, basic.id(), basic.damage(), target.x(), target.y());
            battle.addTimedEffect(EffectKind.PERSEPHONE_BURST, slot(), target.x(), target.y(), target.x(),
                    target.y(), 0, BURST_MS);
            target.apply(StatusEffect.ROOT, basic.param("rootMs"), 0);
        }
    }

    // 마지막 큰 참격 시각(밤이 시작된 뒤 ms): 마지막 참격이 벤 뒤 finalDelayMs + 밝아지는 finalWarnMs.
    public static double finalAt(GameData.Skill ult) {
        double lastSlash = (ult.param("slashCount") - 1) * ult.param("slashIntervalMs") + ult.param("slashWarnMs");
        return lastSlash + ult.param("finalDelayMs") + ult.param("finalWarnMs");
    }

    // 참격 하나 예고: 상대 위치(숨었거나 쓰러졌으면 상대 진영 안 무작위)를 지나고, 좌우 벽을 잇고,
    // 상대 진영 밖으로 넘어가지 않는 대각선. 기울기는 가능한 범위에서 무작위.
    private void issueSlash(BattleTools battle) {
        GameCharacter target = battle.opponent(this);
        Random random = battle.random();
        double top = Game.enemyHalfTop(slot()) + SLASH_MARGIN;
        double bottom = Game.enemyHalfBottom(slot()) - SLASH_MARGIN;
        double w = Game.FIELD_WIDTH;
        double tx;
        double ty;
        if (target.hidden() || target.hp() <= 0) {
            tx = random.nextDouble() * w;
            ty = top + random.nextDouble() * (bottom - top);
        } else {
            tx = target.x();
            ty = target.y();
        }
        tx = Hitbox.clamp(tx, 1, w - 1);
        ty = Hitbox.clamp(ty, top, bottom); // 상대가 내 진영에 들어와 있어도 선은 상대 진영 안에
        double slope = slashSlope(tx, ty, top, bottom, w, random);
        slashes.add(new Slash(0, ty - slope * tx, w, ty + slope * (w - tx), ultimateSkill().param("slashWarnMs")));
    }

    // (tx, ty)를 지나는 선의 좌우 끝(x = 0, x = w)이 [top, bottom] 안에 들도록 하는 기울기 중 무작위.
    // 최소 기울기를 지킬 수 없으면(위아래 끝 가까이) 가능한 가장 큰 기울기.
    private static double slashSlope(double tx, double ty, double top, double bottom, double w, Random random) {
        double lo = Math.max((ty - bottom) / tx, (top - ty) / (w - tx));
        double hi = Math.min((ty - top) / tx, (bottom - ty) / (w - tx));
        boolean up = hi >= SLASH_MIN_SLOPE;
        boolean down = lo <= -SLASH_MIN_SLOPE;
        if (!up && !down) {
            return Math.abs(lo) > Math.abs(hi) ? lo : hi;
        }
        if (up && (!down || random.nextBoolean())) {
            return SLASH_MIN_SLOPE + random.nextDouble() * (hi - SLASH_MIN_SLOPE);
        }
        return lo + random.nextDouble() * (-SLASH_MIN_SLOPE - lo);
    }

    // 상대 진영 세로 중앙 기준, 높이 finalHeightPercent% 가로 띠 전체에 1회 피해(둔화 없음).
    private void finalSlash(BattleTools battle) {
        GameData.Skill ult = ultimateSkill();
        double cy = Game.enemyHalfTop(slot()) + Game.FIELD_HEIGHT / 4.0;
        double h = Game.FIELD_HEIGHT / 2.0 * ult.param("finalHeightPercent") / 100;
        battle.addTimedEffect(EffectKind.PERSEPHONE_FINAL, slot(), 0, cy, Game.FIELD_WIDTH, cy, h, FINAL_MS);
        GameCharacter target = battle.opponent(this);
        if (Hitbox.band(cy - h / 2, cy + h / 2, target)) {
            battle.damage(this, target, ult.id(), ult.damage(), target.x(), target.y());
        }
    }

    // 밤(바닥) → 왕좌 → 참격 예고 → 상대 속박 순서.
    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer, BattleTools battle) {
        GameData.Skill ult = ultimateSkill();
        for (Night n : nights) {
            double warn = ult.param("finalWarnMs");
            double bright = warn > 0 ? (n.elapsedMs - (finalAt(ult) - warn)) / warn : 0;
            out.add(BattleTools.effect(EffectKind.PERSEPHONE_NIGHT, slot(), 0, Game.enemyHalfTop(slot()),
                    Game.FIELD_WIDTH, Game.enemyHalfBottom(slot()), Math.max(0, Math.min(1, bright)),
                    n.elapsedMs / finalAt(ult)));
            out.add(BattleTools.effect(EffectKind.PERSEPHONE_THRONE, slot(), x(), y(), x(), y(), 0, 0));
        }
        for (Slash sl : slashes) {
            out.add(BattleTools.effect(EffectKind.PERSEPHONE_SLASH_WARN, slot(), sl.x1, sl.y1, sl.x2, sl.y2,
                    ult.param("slashWidth"), 1 - sl.leftMs / sl.totalMs));
        }
        // 속박: 숨은 상대의 위치가 새지 않도록 보이는 상대만
        GameCharacter target = battle.opponent(this);
        if (target.has(StatusEffect.ROOT) && !(viewer >= 0 && target.slot() != viewer && target.hidden())) {
            out.add(BattleTools.effect(EffectKind.PERSEPHONE_ROOT, slot(), target.x(), target.y(), target.x(),
                    target.y(), 0, target.progress(StatusEffect.ROOT)));
        }
    }
}
