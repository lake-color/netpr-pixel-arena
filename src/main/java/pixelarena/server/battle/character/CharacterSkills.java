package pixelarena.server.battle.character;

import java.util.List;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.GameData;
import pixelarena.server.battle.Battle;
import pixelarena.server.battle.Fighter;

// 캐릭터 하나의 기본 공격·궁극기. 한 판에 캐릭터 종류마다 인스턴스 하나를 만들고,
// 그 캐릭터를 고른 사람(같은 캐릭터끼리 붙으면 두 명 다)의 진행 중인 기술 상태를 함께 가진다.
//
// 새 캐릭터 추가: XxxSkills 클래스를 만들고 create() 와 두 순서 목록에 ID를 넣는다.
public interface CharacterSkills {

    // 판정 순서. 같은 틱 안의 피해·이벤트·로그 순서가 이 순서를 따른다.
    List<String> UPDATE_ORDER = List.of("nova", "ryuheon", "persephone", "oscar_crucia", "nazar", "lasen_ernoa");

    // 이펙트 순서. 클라이언트가 이 순서대로 겹쳐 그린다(예: 페르세포네 밤이 류헌 피격선보다 아래).
    List<String> EFFECT_ORDER = List.of("nova", "persephone", "ryuheon", "oscar_crucia", "nazar", "lasen_ernoa");

    static CharacterSkills create(String characterId) {
        return switch (characterId) {
            case "nova" -> new NovaSkills();
            case "ryuheon" -> new RyuheonSkills();
            case "persephone" -> new PersephoneSkills();
            case "oscar_crucia" -> new OscarCruciaSkills();
            case "nazar" -> new NazarSkills();
            case "lasen_ernoa" -> new LasenErnoaSkills();
            default -> throw new IllegalArgumentException("기술 구현이 없는 캐릭터: " + characterId);
        };
    }

    // 기본 공격(Ability.BASIC)·궁극기(Ability.ULTIMATE) 사용.
    // false면 이번에는 쓰지 않는다(쿨타임도 돌지 않고 다음 틱에 다시 시도).
    boolean use(Fighter user, Ability ability, GameData.Skill skill, Battle battle);

    // 매 틱, 상태 시간이 줄어든 뒤에 진행 중인 기술(조준선·비도·참격 등)을 갱신한다.
    default void update(double dt, double dtMs, Battle battle) {
    }

    // 숨음이 끝난 틱(상태 시간을 줄이는 중)에 한 번.
    default void onHiddenEnd(Fighter fighter, Battle battle) {
    }

    // viewer 슬롯에게 보낼 이펙트를 그릴 순서대로 넣는다. viewer < 0 이면 전부(테스트용).
    default void addEffects(List<Game.EffectView> out, int viewer, Battle battle) {
    }
}
