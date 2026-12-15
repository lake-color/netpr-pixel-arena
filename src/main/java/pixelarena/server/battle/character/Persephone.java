package pixelarena.server.battle.character;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.server.battle.Battle;
import pixelarena.server.battle.GameCharacter;
import pixelarena.server.battle.Hitbox;
import pixelarena.server.battle.StatusEffect;

// 페르세포네
// - 기본 공격: castMs 뒤 손끝 줄을 따라 정면 벽까지 빔 → 피해 + 속박(ROOT)
// - 궁극기: 큰 보호막(끝나면 사라짐) + 왕좌(CHANNELING) + 상대 진영에 밤
//   → 대각선 참격 slashCount 번(둔화) → 마지막 큰 참격
public final class Persephone extends GameCharacter {

    private static final double BEAM_MS = 250; // 빔 시간
    private static final double BURST_MS = 400; // 빔 적중(꽃)
    private static final double SLASH_MS = 350; // 참격
    private static final double FINAL_MS = 600; // 마지막 큰 참격
    private static final double SLASH_MARGIN = 10; // 참격선과 진영 위아래 끝 거리
    private static final double SLASH_MIN_SLOPE = 0.25; // 최소 기울기(약 14도)

    // 궁극기 진행(밤), nightMs 기준으로 참격 시각 정함
    // - 정지가 끝나고 firstSlashDelayMs 뒤 첫 예고
    private boolean night;
    private double nightMs; // 0 = 첫 참격 예고
    private int slashesIssued; // 예고 시작한 참격 수
    private final List<Battle.Mark> slashes = new ArrayList<>(); // 좌우 벽을 잇는 예고선

    public Persephone(int slot, GameData data, Loadout loadout) {
        super(slot, data, loadout);
    }

    @Override
    protected void ultimateAttack(Battle battle) {
        apply(StatusEffect.CHANNELING);
        setShield((int) ultimateSkill().param("shield"));
        night = true;
        nightMs = -ultimateSkill().param("firstSlashDelayMs");
        slashesIssued = 0;
    }

    @Override
    protected void update(double dt, double dtMs, Battle battle) {
        GameData.Skill ult = ultimateSkill();
        if (night) {
            nightMs += dtMs;
            int count = (int) ult.param("slashCount");
            while (slashesIssued < count && nightMs >= slashesIssued * ult.param("slashIntervalMs")) {
                slashesIssued++;
                issueSlash(battle);
            }
            if (nightMs >= finalAt(ult)) {
                night = false;
                remove(StatusEffect.CHANNELING);
                setShield(0); // 보호막은 궁극기와 함께 사라짐
                finalSlash(battle);
            }
        }
        slashes.removeIf(sl -> {
            if (!sl.due(dtMs)) return false;
            double width = ult.param("slashWidth");
            battle.addTimedEffect(EffectKind.PERSEPHONE_SLASH, slot(), sl.x, sl.y, sl.x2, sl.y2, width, SLASH_MS);
            GameCharacter target = battle.opponent(this);
            if (Hitbox.line(sl.x, sl.y, sl.x2, sl.y2, width, target)) {
                battle.damage(this, target, ult.id(), (int) ult.param("slashDamage"), target.x(), target.y());
                target.apply(StatusEffect.SLOW, ult.param("slowMs"), ult.param("slowPercent") / 100.0); // 둔화는 참격만
            }
            return true;
        });
    }

    // 손끝 줄 → 정면 벽 빔(즉시): 피해 + 꽃 + 속박
    @Override
    protected boolean basicAttack(Battle battle) {
        GameData.Skill basic = basicSkill();
        double bx = handX(basic.param("beamOffsetX"));
        double y0 = y() + Game.forwardY(slot()) * Game.BODY_HALF_H;
        double wall = enemyWallY();
        double width = basic.param("beamWidth");
        battle.addTimedEffect(EffectKind.PERSEPHONE_BEAM, slot(), bx, y0, bx, wall, width, BEAM_MS);
        GameCharacter target = battle.opponent(this);
        if (Hitbox.column(bx, width, Math.min(y0, wall), Math.max(y0, wall), target)) {
            battle.damage(this, target, basic.id(), basic.damage(), target.x(), target.y());
            battle.addTimedEffect(EffectKind.PERSEPHONE_BURST, slot(), target.x(), target.y(), target.x(),
                    target.y(), 0, BURST_MS);
            target.apply(StatusEffect.ROOT, basic.param("rootMs"), 0);
        }
        return true;
    }

    // 마지막 참격 시각(밤 시작 후 ms)
    public static double finalAt(GameData.Skill ult) {
        double lastSlash = (ult.param("slashCount") - 1) * ult.param("slashIntervalMs") + ult.param("slashWarnMs");
        return lastSlash + ult.param("finalDelayMs") + ult.param("finalWarnMs");
    }

    // 참격 예고: 상대 위치(숨었으면 무작위)를 지나 좌우 벽을 잇는 대각선
    // - 상대 진영 밖으로 안 넘어감, 기울기는 무작위
    private void issueSlash(Battle battle) {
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
        ty = Hitbox.clamp(ty, top, bottom); // 선은 항상 상대 진영 안
        double slope = slashSlope(tx, ty, top, bottom, w, random);
        slashes.add(new Battle.Mark(0, ty - slope * tx, w, ty + slope * (w - tx), ultimateSkill().param("slashWarnMs")));
    }

    // (tx, ty)를 지나고 양 끝이 [top, bottom] 안인 기울기 중 무작위
    // - 최소 기울기가 안 되면 가능한 가장 큰 값
    private static double slashSlope(double tx, double ty, double top, double bottom, double w, Random random) {
        double lo = Math.max((ty - bottom) / tx, (top - ty) / (w - tx));
        double hi = Math.min((ty - top) / tx, (bottom - ty) / (w - tx));
        boolean up = hi >= SLASH_MIN_SLOPE;
        boolean down = lo <= -SLASH_MIN_SLOPE;
        if (!up && !down) return Math.abs(lo) > Math.abs(hi) ? lo : hi;
        if (up && (!down || random.nextBoolean())) {
            return SLASH_MIN_SLOPE + random.nextDouble() * (hi - SLASH_MIN_SLOPE);
        }
        return lo + random.nextDouble() * (-SLASH_MIN_SLOPE - lo);
    }

    // 상대 진영 중앙의 가로 띠(높이 finalHeightPercent%)에 한 번 피해
    private void finalSlash(Battle battle) {
        GameData.Skill ult = ultimateSkill();
        double cy = Game.enemyHalfTop(slot()) + Game.FIELD_HEIGHT / 4.0;
        double h = Game.FIELD_HEIGHT / 2.0 * ult.param("finalHeightPercent") / 100;
        battle.addTimedEffect(EffectKind.PERSEPHONE_FINAL, slot(), 0, cy, Game.FIELD_WIDTH, cy, h, FINAL_MS);
        GameCharacter target = battle.opponent(this);
        if (Hitbox.band(cy - h / 2, cy + h / 2, target)) {
            battle.damage(this, target, ult.id(), ult.damage(), target.x(), target.y());
        }
    }

    // 밤 → 왕좌 → 참격 예고 순서
    @Override
    protected void addEffects(List<Game.EffectView> out, int viewer, Battle battle) {
        GameData.Skill ult = ultimateSkill();
        if (night) {
            double warn = ult.param("finalWarnMs");
            double bright = warn > 0 ? (nightMs - (finalAt(ult) - warn)) / warn : 0;
            out.add(Battle.effect(EffectKind.PERSEPHONE_NIGHT, slot(), 0, Game.enemyHalfTop(slot()),
                    Game.FIELD_WIDTH, Game.enemyHalfBottom(slot()), Hitbox.clamp(bright, 0, 1),
                    nightMs / finalAt(ult)));
            out.add(Battle.effect(EffectKind.PERSEPHONE_THRONE, slot(), x(), y(), x(), y(), 0, 0));
        }
        for (Battle.Mark sl : slashes) {
            out.add(Battle.effect(EffectKind.PERSEPHONE_SLASH_WARN, slot(), sl.x, sl.y, sl.x2, sl.y2,
                    ult.param("slashWidth"), sl.progress()));
        }
        // 속박 표시는 GameCharacter.addStatusEffects 가 바로 뒤에 넣음
    }
}
