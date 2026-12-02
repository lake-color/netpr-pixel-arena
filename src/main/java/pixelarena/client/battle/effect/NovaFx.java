package pixelarena.client.battle.effect;

import static pixelarena.client.battle.effect.FxDraw.drawBeam;
import static pixelarena.client.battle.effect.FxDraw.drawCell;
import static pixelarena.common.Game.EffectKind.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.EnumSet;
import java.util.Set;
import pixelarena.client.Sprites;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;

// 노바: 조준선, 격발 레이저(총구에서), 타격(강화 중엔 다른 그림).
final class NovaFx extends CharacterFx {
    // 노바 시트 공격 동작 발사 프레임(6번째 칸)의 총구 반짝임 위치(칸 안 좌표). 뒷모습 2행, 정면 5행(좌우 반전해서 씀).
    private static final int[] MUZZLE_BACK = {45, 9};
    private static final int[] MUZZLE_FRONT = {64 - 51, 49};

    NovaFx(EffectRenderer r) {
        super(r, "nova");
    }

    @Override
    Set<EffectKind> kinds() {
        return EnumSet.of(NOVA_AIM, NOVA_LASER, NOVA_BLAST, NOVA_BLAST_EMPOWERED);
    }

    @Override
    void draw(Graphics2D g, Shot s) {
        Game.EffectView e = s.e();
        double x = s.x();
        double y = s.y();
        double x2 = s.x2();
        double y2 = s.y2();
        float t = s.t();
        Color team = s.team();
        Sprites nova = sprites();
        switch (e.kind()) {
            case NOVA_AIM -> {
                // 조준선은 캐릭터 위에. 격발이 가까울수록 진해진다.
                drawCell(g, r.fx(nova, "aim", 0, team), x, y, e.size() * 2.4, 0, 0, 0.6f + 0.4f * t, team);
                syncShot(nova, s);
            }
            case NOVA_LASER -> { // 레이저는 공격 동작 발사 프레임의 총구 반짝임 자리에서 나간다
                double[] muzzle = EffectRenderer.spritePoint(s.snap(), e.ownerSlot(), s.me(), MUZZLE_BACK, MUZZLE_FRONT);
                if (muzzle != null) {
                    x = muzzle[0];
                    y = muzzle[1];
                }
                drawBeam(g, r.fx(nova, "laser", 0, team), x, y, x2, y2, 1 - t * t);
            }
            case NOVA_BLAST -> drawCell(g, r.fx(nova, "blast", 0, team), x, y, e.size() * 2.6, 0, 0, 1 - t * 0.7f, team);
            case NOVA_BLAST_EMPOWERED ->
                    drawCell(g, r.fx(nova, "blast_empowered", 0, team), x, y, e.size() * 2.6, 0, 0, 1 - t * 0.7f, team);
            default -> {
            }
        }
    }

    // 노바 공격 동작을 격발에 맞춘다: 발사 프레임(총구 반짝)이 레이저·타격이 뜨는 순간과 겹치도록
    // 격발까지 남은 시간이 '동작 시작 → 발사 프레임' 시간과 같아질 때 공격 동작을 시작한다.
    private void syncShot(Sprites nova, Shot s) {
        if (nova == null) {
            return;
        }
        Game.EffectView aim = s.e();
        String face = aim.ownerSlot() == s.me() ? "back_" : "front_";
        double lead = nova.fireLeadMs(face + "attack");
        double remain = (1 - s.t()) * r.app().data.skill("nova_basic").param("aimDelayMs");
        if (remain <= lead) {
            r.startAttack(aim.ownerSlot(), aim.x() + "," + aim.y(), r.now() - (long) (lead - remain));
        }
    }
}
