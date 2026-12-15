package pixelarena.client.battle;

import static pixelarena.client.battle.EffectRenderer.*;

import java.awt.Graphics2D;
import pixelarena.client.asset.Sprites;
import pixelarena.common.Game;

// 노바: 레이저, 조준선에 공격 동작 맞추기(조준선·타격 그림은 표)
final class NovaFx {
    // 발사 프레임 총구 위치(칸 안 좌표): 뒷모습 / 정면(반전)
    private static final int[] MUZZLE_BACK = {45, 9};
    private static final int[] MUZZLE_FRONT = {64 - 51, 49};

    private NovaFx() {
    }

    static void draw(EffectRenderer r, Graphics2D g, Shot s) {
        Sprites nova = r.sprites("nova");
        if (s.e().kind() == Game.EffectKind.NOVA_AIM) {
            syncShot(r, nova, s);
            return;
        }
        double[] muzzle = from(s, MUZZLE_BACK, MUZZLE_FRONT); // 총구에서 나감
        float t = s.t();
        drawBeam(g, r.fx(nova, "laser", 0, s.team()), muzzle[0], muzzle[1], s.x2(), s.y2(), 1 - t * t, Sprites.CELL);
    }

    // 공격 동작을 격발에 맞춤
    // - 격발까지 남은 시간 = 동작 시작 → 발사 프레임 시간일 때 시작
    private static void syncShot(EffectRenderer r, Sprites nova, Shot s) {
        if (nova == null) return;
        Game.EffectView aim = s.e();
        String face = aim.ownerSlot() == s.me() ? "back_" : "front_";
        double lead = nova.fireLeadMs(face + "attack");
        double remain = (1 - s.t()) * r.app.data.skill("nova_basic").param("aimDelayMs");
        if (remain <= lead) {
            r.attackSync.startAttack(aim.ownerSlot(), aim.x() + "," + aim.y(), r.now() - (long) (lead - remain));
        }
    }
}
