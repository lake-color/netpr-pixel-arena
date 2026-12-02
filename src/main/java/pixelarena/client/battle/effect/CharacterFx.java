package pixelarena.client.battle.effect;

import java.awt.Color;
import java.awt.Graphics2D;
import java.util.Set;
import pixelarena.client.Sprites;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;

// 캐릭터 한 명의 기술 이펙트 그리기. 서버 battle/character/ 의 같은 이름 캐릭터와 짝을 이룬다.
abstract class CharacterFx {
    // 이펙트 하나: 화면 좌표 (x, y) → (x2, y2), 진행도 t(0 → 1), 주인 색 team.
    record Shot(Game.Snapshot snap, int me, Game.EffectView e, double x, double y, double x2, double y2, float t,
                Color team) {
    }

    final EffectRenderer r;
    private final String characterId;

    CharacterFx(EffectRenderer r, String characterId) {
        this.r = r;
        this.characterId = characterId;
    }

    // 이 캐릭터 그림(없으면 null → 임시 도형).
    Sprites sprites() {
        return r.sprites(characterId);
    }

    // 맡은 이펙트 종류.
    abstract Set<EffectKind> kinds();

    // 바닥에 깔리는 이펙트(캐릭터 아래에 그린다).
    boolean onGround(EffectKind kind) {
        return false;
    }

    abstract void draw(Graphics2D g, Shot s);
}
