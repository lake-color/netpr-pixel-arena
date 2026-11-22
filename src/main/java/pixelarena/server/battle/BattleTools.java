package pixelarena.server.battle;

import java.util.Random;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.GameData;

// 캐릭터(character/)와 투사체·카드가 쓰는 전투 도구. Battle이 구현한다.
// 진행(tick·input)이나 화면 정보(snapshot)는 여기 없다. 캐릭터는 이 도구로만 전투에 손댄다.
public interface BattleTools {

    GameCharacter character(int slot);

    GameCharacter opponent(GameCharacter c);

    // 페르세포네 참격처럼 무작위가 필요한 기술용. 테스트에서 고정할 수 있다.
    Random random();

    // attacker 가 target 에게 피해. (x, y) = 피격 이벤트 위치. 이미 쓰러진 대상은 무시.
    void damage(GameCharacter attacker, GameCharacter target, String skillId, int amount, double x, double y);

    // 캐릭터 위치에서 정면(상대 진영 방향)으로 발사. count가 2 이상이면 부채꼴.
    void fireProjectile(GameCharacter c, GameData.Skill skill);

    // 잠깐 보였다 사라지는 이펙트를 남긴다.
    void addTimedEffect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size, double ms);

    // 이펙트 정보 하나. 진행도는 0~1로 자른다.
    static Game.EffectView effect(EffectKind kind, int owner, double x, double y, double x2, double y2,
                                  double size, double progress) {
        return new Game.EffectView(kind, owner, (float) x, (float) y, (float) x2, (float) y2, (float) size,
                (float) Math.max(0, Math.min(1, progress)));
    }
}
