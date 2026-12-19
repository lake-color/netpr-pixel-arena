package arena.client.battle.character.fx;

import arena.client.ui.DrawImage;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 서버가 보낸 이펙트·투사체를 주인 캐릭터의 그림 클래스에 넘김 (전장 좌표, 내 쪽이 아래)
// - EffectKind.owner = 주인 캐릭터, null = 카드
public final class Effects {
    private final int me;
    private final GameData data;
    private final Fx card;
    private final Map<String, Fx> characters; // 캐릭터 id → 그 캐릭터 이펙트
    private final List<Fx> all; // card + 캐릭터 이펙트 전부 (매 프레임 상태를 넣음)

    public Effects(int me, GameData data) {
        this.me = me;
        this.data = data;
        card = new CardFx(me, data);
        characters = Map.of("nova", new NovaFx(me), "ryuheon", new RyuheonFx(me), "oscar_crucia", new OscarFx(me),
                "persephone", new PersephoneFx(me), "nazar", new NazarFx(me));
        all = new ArrayList<>(characters.values());
        all.add(card);
    }

    // ground = 바닥(캐릭터 아래) 이펙트만, 아니면 캐릭터 위 이펙트만. clock = 동작 시계
    public void draw(Graphics2D g, Net.State s, boolean ground, long clock) {
        for (Fx f : all) {
            f.snap = s;
            f.clock = clock;
        }

        // 이펙트마다 주인 그림 클래스로
        for (Game.EffectView v : s.effects()) {
            if (v.kind().ground != ground) continue;
            Fx.ViewEffect e = new Fx.ViewEffect(v.kind(), v.owner(), Game.viewX(me, v.x()), Game.viewY(me, v.y()),
                    Game.viewX(me, v.x2()), Game.viewY(me, v.y2()), v.size(), v.progress(), v.owner() == me);
            Fx fx = v.kind().owner == null ? card : characters.get(v.kind().owner);
            fx.draw(g, e);
        }
    }

    // 카드 투사체: 원래 크기, 그림 위쪽 = 날아가는 방향
    public void projectile(Graphics2D g, Game.ProjectileView p) {
        GameData.Skill skill = data.skill(p.skillId());
        BufferedImage img = card.loopFrame(Fx.teamPath(skill.text("projectile"), p.owner() == me));
        int flip = Game.sign(me); // 슬롯 1 화면은 위아래·좌우가 뒤집힘
        DrawImage.rotated(g, img, Game.viewX(me, p.x()), Game.viewY(me, p.y()), img.getWidth(), p.vx() * flip, p.vy() * flip, 1);
    }
}
