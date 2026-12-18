package arena.client.battle.character.fx;

import arena.common.Game;
import arena.common.GameData;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

// 서버가 보낸 이펙트·투사체를 주인 캐릭터의 그림 클래스에 넘김 (전장 좌표, 내 쪽이 아래)
// - EffectKind.owner = 주인 캐릭터, null = 카드
public final class Effects {
    private final int me;
    private final GameData data;
    private final List<Fx> all;
    private final Fx nova;
    private final Fx ryuheon;
    private final Fx oscar;
    private final Fx persephone;
    private final Fx nazar;
    private final Fx card;

    public Effects(int me, GameData data) {
        this.me = me;
        this.data = data;
        nova = new NovaFx(me, data);
        ryuheon = new RyuheonFx(me, data);
        oscar = new OscarFx(me, data);
        persephone = new PersephoneFx(me, data);
        nazar = new NazarFx(me, data);
        card = new CardFx(me, data);
        all = List.of(nova, ryuheon, oscar, persephone, nazar, card);
    }

    // ground = 바닥(캐릭터 아래) 이펙트만, 아니면 캐릭터 위 이펙트만. now = 동작 시계
    public void draw(Graphics2D g, Game.Snapshot s, boolean ground, long now) {
        for (Fx f : all) {
            f.snap = s;
            f.now = now;
        }
        for (Game.EffectView v : s.effects()) {
            if (v.kind().ground != ground) continue;
            Fx.Effect e = new Fx.Effect(v.kind(), v.owner(), Game.viewX(me, v.x()), Game.viewY(me, v.y()),
                    Game.viewX(me, v.x2()), Game.viewY(me, v.y2()), v.size(), v.progress(), v.owner() == me ? "blue" : "red");
            fxOf(v.kind().owner).draw(g, e);
        }
    }

    private Fx fxOf(String character) {
        if (character == null) return card;
        return switch (character) {
            case "nova" -> nova;
            case "ryuheon" -> ryuheon;
            case "oscar_crucia" -> oscar;
            case "persephone" -> persephone;
            default -> nazar;
        };
    }

    // 카드 투사체: 원래 크기, 그림 위쪽 = 날아가는 방향
    public void projectile(Graphics2D g, Game.ProjectileView p) {
        GameData.Skill skill = data.skill(p.skillId());
        if (skill == null) return;
        BufferedImage img = card.looping(Fx.teamPath(skill.projectile(), p.owner() == me ? "blue" : "red"));
        int flip = me == 0 ? 1 : -1; // 슬롯 1 화면은 위아래·좌우가 뒤집힘
        if (img != null) Fx.drawRotated(g, img, Game.viewX(me, p.x()), Game.viewY(me, p.y()), img.getWidth(), p.vx() * flip, p.vy() * flip, 1);
    }
}
