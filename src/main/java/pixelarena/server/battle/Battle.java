package pixelarena.server.battle;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.EventType;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;
import pixelarena.server.battle.character.Nazar;
import pixelarena.server.battle.character.Nova;
import pixelarena.server.battle.character.OscarCrucia;
import pixelarena.server.battle.character.Persephone;
import pixelarena.server.battle.character.Ryuheon;

// 전투 한 판(1:1)
// - 전장 위의 것(캐릭터 둘, 투사체, 잠깐 이펙트)을 매 틱 순서대로 움직인다
// - 궁극기 정지·컷인, 승패를 정한다
// - 받는 사람별 화면 정보를 만든다
// - 네트워크는 모른다. 스레드 안전하지 않음(MatchRunner 가 동기화해서 호출)
public final class Battle {

    // 피격 정보(로그용).
    public record Hit(int attacker, int target, String skillId, int damage, int hpLeft) {
    }

    // 잠깐 보였다 사라지는 표시(레이저, 타격 이펙트).
    private static final class TimedEffect {
        final EffectKind kind;
        final int owner;
        final double x;
        final double y;
        final double x2;
        final double y2;
        final double size;
        final double totalMs;
        double leftMs;

        TimedEffect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size, double ms) {
            this.kind = kind;
            this.owner = owner;
            this.x = x;
            this.y = y;
            this.x2 = x2;
            this.y2 = y2;
            this.size = size;
            this.totalMs = ms;
            this.leftMs = ms;
        }
    }

    // 자리에 고정된 예고 표시: delayMs 뒤에 그 자리를 때린다.
    // 점 (x, y): 노바 조준선, 나자르 촉수, 메테오. 선 (x, y) → (x2, y2): 페르세포네 참격.
    public static final class Mark {
        public final double x;
        public final double y;
        public final double x2;
        public final double y2;
        private final double totalMs;
        private double leftMs;

        public Mark(double x, double y, double x2, double y2, double delayMs) {
            this.x = x;
            this.y = y;
            this.x2 = x2;
            this.y2 = y2;
            this.totalMs = delayMs;
            this.leftMs = delayMs;
        }

        // 시간을 흘리고, 때릴 때가 됐으면 true.
        public boolean due(double dtMs) {
            leftMs -= dtMs;
            return leftMs <= 0;
        }

        public double progress() {
            return 1 - leftMs / totalMs;
        }
    }

    // 떨어지기를 기다리는 메테오(카드).
    private record Meteor(GameCharacter owner, GameData.Skill skill, Mark at) {
    }

    private final GameCharacter[] characters;
    private final List<GameCharacter> updateOrder = new ArrayList<>();
    private final List<GameCharacter> effectOrder = new ArrayList<>();
    private final List<Projectile> projectiles = new ArrayList<>();
    private final List<TimedEffect> timedEffects = new ArrayList<>();
    private final List<Meteor> meteors = new ArrayList<>();
    private final Random random;
    private final List<int[]> cutins = new ArrayList<>(); // {slot, ageMs}
    private double freezeMs;
    private final List<Hit> hits = new ArrayList<>();
    private List<Net.Event> events = new ArrayList<>(); // 이번 틱에 일어난 사건
    private boolean finished;
    private int winner = -1;
    private String finishReason = "";
    private double elapsedMs;
    private boolean resolvingIncoming; // incomingDamage 안에서 준 피해(반사)는 다시 바꾸지 않는다

    // loadouts[slot]. 서버가 미리 검증한 값만 넘긴다.
    public Battle(GameData data, Loadout slot0, Loadout slot1) {
        this(data, slot0, slot1, new Random());
    }

    // random: 페르세포네 참격 기울기, 숨은 상대일 때 참격 위치(테스트에서 고정).
    public Battle(GameData data, Loadout slot0, Loadout slot1, Random random) {
        characters = new GameCharacter[]{create(0, data, slot0), create(1, data, slot1)};
        this.random = random;
        sortInto(updateOrder, GameCharacter.UPDATE_ORDER);
        sortInto(effectOrder, GameCharacter.EFFECT_ORDER);
    }

    // 캐릭터 id → 그 캐릭터 클래스(character/).
    private static GameCharacter create(int slot, GameData data, Loadout loadout) {
        return switch (loadout.characterId()) {
            case "nova" -> new Nova(slot, data, loadout);
            case "ryuheon" -> new Ryuheon(slot, data, loadout);
            case "persephone" -> new Persephone(slot, data, loadout);
            case "oscar_crucia" -> new OscarCrucia(slot, data, loadout);
            case "nazar" -> new Nazar(slot, data, loadout);
            default -> throw new IllegalArgumentException("구현이 없는 캐릭터: " + loadout.characterId());
        };
    }

    private void sortInto(List<GameCharacter> out, List<String> order) {
        for (String id : order) {
            for (GameCharacter c : characters) {
                if (c.characterId().equals(id)) {
                    out.add(c);
                }
            }
        }
        if (out.size() != characters.length) {
            throw new IllegalStateException("GameCharacter 순서 목록에 없는 캐릭터");
        }
    }

    // ===== 경기 진행 (MatchRunner가 부른다) =====

    public void input(int slot, int mask) {
        characters[slot].input(mask);
    }

    // 한 틱 진행. 이번 틱에 일어난 사건을 돌려준다.
    public List<Net.Event> tick(double dtMs) {
        events = new ArrayList<>();
        hits.clear();
        if (finished) {
            return events;
        }
        if (freezeMs > 0) {
            // 궁극기 정지: 아무것도 움직이지 않는다. 궁극기만 쓸 수 있다(쓰면 정지 시간을 다시 채움).
            freezeMs -= dtMs;
            for (int[] c : cutins) {
                c[1] += (int) Math.round(dtMs);
            }
            for (GameCharacter c : characters) {
                c.actFrozen(this);
            }
            if (freezeMs <= 0) {
                freezeMs = 0;
                cutins.clear();
            }
            return events;
        }
        elapsedMs += dtMs;
        double dt = dtMs / 1000.0;
        // 1. 캐릭터: 이동 → 기본 공격 → 카드 → 궁극기
        for (GameCharacter c : characters) {
            c.act(dt, dtMs, this);
        }
        // 2. 버프/디버프 시간 (끝나면 onStatusEnded: 류헌 숨음 끝 → 일격)
        for (GameCharacter c : characters) {
            c.tickStatuses(dtMs, this);
        }
        // 3. 잠깐 이펙트 시간
        for (TimedEffect f : timedEffects) {
            f.leftMs -= dtMs;
        }
        timedEffects.removeIf(f -> f.leftMs <= 0);
        // 4. 진행 중인 캐릭터 기술 (조준선, 비도, 참격 …)
        for (GameCharacter c : updateOrder) {
            c.update(dt, dtMs, this);
        }
        // 5. 투사체, 떨어지는 메테오(카드)
        projectiles.removeIf(p -> !p.tick(dt, this));
        meteors.removeIf(m -> {
            boolean land = m.at().due(dtMs);
            if (land) {
                landMeteor(m);
            }
            return land;
        });
        // 6. 승패
        checkFinish();
        return events;
    }

    // 승리 조건: 단판. 상대 체력 0이면 승리(동시에 0이면 무승부).
    // 3분이 지나도 안 끝나면 체력 많은 쪽 승리, 같으면 무승부.
    private void checkFinish() {
        boolean down0 = characters[0].hp() <= 0;
        boolean down1 = characters[1].hp() <= 0;
        if (down0 || down1) {
            finished = true;
            for (GameCharacter c : characters) {
                if (c.hp() <= 0) {
                    events.add(new Net.Event(EventType.DEFEATED, c.slot(), "", (float) c.x(), (float) c.y()));
                }
            }
            winner = down0 && down1 ? -1 : (down0 ? 1 : 0);
            finishReason = winner < 0 ? "동시에 쓰러짐" : "체력 0으로 쓰러짐";
        } else if (elapsedMs + 1e-6 >= Game.MATCH_TIME_MS) { // 1e-6: 틱 시간(16.67ms) 누적 오차
            finished = true;
            int hp0 = characters[0].hp();
            int hp1 = characters[1].hp();
            winner = hp0 == hp1 ? -1 : (hp0 > hp1 ? 0 : 1);
            finishReason = "시간 종료"; // 남은 체력은 결과(hpLeft)로 따로 보낸다
        }
    }

    public boolean finished() {
        return finished;
    }

    public String finishReason() {
        return finishReason;
    }

    public int winner() {
        return winner;
    }

    public List<Hit> lastHits() {
        return List.copyOf(hits);
    }

    // ===== 캐릭터(character/)가 부르는 도구: 피해·투사체·이펙트·상대 찾기 =====

    public GameCharacter character(int slot) {
        return characters[slot];
    }

    public GameCharacter opponent(GameCharacter c) {
        return characters[1 - c.slot()];
    }

    // 페르세포네 참격처럼 무작위가 필요한 기술용. 테스트에서 고정할 수 있다.
    public Random random() {
        return random;
    }

    // 피해를 준다. 실제로 들어갔으면 true(피해 무시·이미 쓰러짐이면 false).
    public boolean damage(GameCharacter attacker, GameCharacter target, String skillId, int amount, double x,
                          double y) {
        if (target.hp() <= 0) {
            return false;
        }
        int dealt = (int) Math.round(amount * (1 + target.value(StatusEffect.VULNERABLE)));
        if (!resolvingIncoming) {
            resolvingIncoming = true;
            try {
                dealt = target.incomingDamage(attacker, dealt, this);
            } finally {
                resolvingIncoming = false;
            }
        }
        if (dealt <= 0) {
            return false; // 피해 무시(나자르 실): 피격 표시도 없다
        }
        target.takeDamage(dealt);
        hits.add(new Hit(attacker.slot(), target.slot(), skillId, dealt, target.hp()));
        events.add(new Net.Event(EventType.HIT, target.slot(), skillId, (float) x, (float) y));
        return true;
    }

    // 원 범위 폭발(파이어볼). 상대가 범위 안이면 피해. 폭발 그림은 맞든 안 맞든 남긴다.
    void explode(GameCharacter attacker, GameData.Skill skill, double x, double y, double radius) {
        GameCharacter target = opponent(attacker);
        if (Hitbox.circle(x, y, radius, target)) {
            damage(attacker, target, skill.id(), skill.damage(), x, y);
        }
        addTimedEffect(EffectKind.CARD_EXPLOSION, attacker.slot(), x, y, x, y, radius, 350);
    }

    // c 의 상대가 지금 선 자리에 예고 표시(숨었으면 상대 진영 아무 데). delayMs 뒤에 때린다.
    public Mark markOpponent(GameCharacter c, double delayMs) {
        GameCharacter target = opponent(c);
        double[] at = target.hidden() ? randomEnemyPoint(c) : new double[]{target.x(), target.y()};
        return new Mark(at[0], at[1], at[0], at[1], delayMs);
    }

    // 메테오 카드: 예고를 깔고 delayMs 뒤 떨어진다.
    void dropMeteor(GameCharacter c, GameData.Skill skill) {
        meteors.add(new Meteor(c, skill, markOpponent(c, skill.param("delayMs"))));
    }

    private void landMeteor(Meteor m) {
        Mark at = m.at();
        GameCharacter target = opponent(m.owner());
        if (Hitbox.circle(at.x, at.y, m.skill().radius(), target)) {
            damage(m.owner(), target, m.skill().id(), m.skill().damage(), at.x, at.y);
        }
        addTimedEffect(EffectKind.CARD_METEOR, m.owner().slot(), at.x, at.y, at.x, at.y, m.skill().radius(), 450);
    }

    // 부채꼴로 count 개를 낼 때 k번째의 정면 기준 각도(라디안). 양 끝 사이 각 = skill.spreadDegrees.
    public static double fanAngle(GameData.Skill skill, int k) {
        int count = Math.max(1, skill.count());
        double spread = Math.toRadians(skill.spreadDegrees());
        return count == 1 ? 0 : -spread / 2 + spread * k / (count - 1);
    }

    public void fireProjectile(GameCharacter c, GameData.Skill skill) {
        double base = Math.atan2(Game.forwardY(c.slot()), 0);
        int count = Math.max(1, skill.count());
        for (int k = 0; k < count; k++) {
            double angle = base + fanAngle(skill, k);
            double dx = Math.cos(angle);
            double dy = Math.sin(angle);
            double r = Game.BODY_HALF_H; // 몸통 앞쪽 끝에서 나간다
            projectiles.add(new Projectile(c.slot(), skill, c.x() + dx * r, c.y() + dy * r,
                    dx * skill.speed(), dy * skill.speed()));
        }
    }

    public void addTimedEffect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size,
                               double ms) {
        timedEffects.add(new TimedEffect(kind, owner, x, y, x2, y2, size, ms));
    }

    // c 의 상대 진영 안 무작위 위치 {x, y} (몸통이 전장 안에 들어가는 범위). 숨은 상대를 노릴 때 쓴다.
    private double[] randomEnemyPoint(GameCharacter c) {
        Random r = random();
        double top = Game.enemyHalfTop(c.slot()) + Game.BODY_HALF_H;
        double bottom = Game.enemyHalfBottom(c.slot()) - Game.BODY_HALF_H;
        return new double[]{Game.BODY_HALF_W + r.nextDouble() * (Game.FIELD_WIDTH - Game.BODY_HALF_W * 2),
                top + r.nextDouble() * (bottom - top)};
    }

    // 이펙트 정보 하나. 진행도는 0~1로 자른다.
    public static Game.EffectView effect(EffectKind kind, int owner, double x, double y, double x2, double y2,
                                          double size, double progress) {
        return new Game.EffectView(kind, owner, (float) x, (float) y, (float) x2, (float) y2, (float) size,
                (float) Math.max(0, Math.min(1, progress)));
    }

    // 기술을 썼다: 사용 이벤트, 궁극기면 컷신과 2초 정지. (GameCharacter가 부른다)
    void abilityUsed(GameCharacter c, GameData.Skill skill, boolean ultimate) {
        events.add(new Net.Event(EventType.ABILITY_USED, c.slot(), skill.id(), (float) c.x(), (float) c.y()));
        if (ultimate) {
            cutins.removeIf(cut -> cut[0] == c.slot());
            cutins.add(new int[]{c.slot(), 0});
            freezeMs = Game.ULT_FREEZE_MS;
        }
    }

    // ===== 화면 정보 =====

    // 모든 것을 담은 상태(테스트용).
    public Game.Snapshot snapshot(long tick) {
        return snapshot(tick, -1);
    }

    // viewer 슬롯에게 보낼 상태
    // - 숨은 상대(류헌 궁극기)는 위치를 아예 넣지 않는다
    // - 이펙트는 클라이언트가 이 순서대로 겹쳐 그린다
    //   캐릭터 기술(EFFECT_ORDER, 각 캐릭터 바로 뒤에 그 상대의 디버프 표시) → 메테오 예고 → 잠깐 이펙트
    public Game.Snapshot snapshot(long tick, int viewer) {
        List<Game.PlayerView> ps = new ArrayList<>();
        for (GameCharacter c : characters) {
            if (viewer >= 0 && c.slot() != viewer && c.hidden()) {
                continue;
            }
            ps.add(c.view());
        }
        List<Game.ProjectileView> prs = new ArrayList<>();
        for (Projectile p : projectiles) {
            prs.add(p.view());
        }
        List<Game.EffectView> fx = new ArrayList<>();
        for (GameCharacter c : effectOrder) {
            c.addEffects(fx, viewer, this);
            // 디버프 표시는 건 쪽(1:1이므로 상대)의 이펙트 바로 뒤에: 페르세포네 참격 예고 → 상대 속박 → 류헌 비도 순서 유지
            opponent(c).addStatusEffects(fx, viewer);
        }
        for (Meteor m : meteors) { // 예고는 바닥에 깔리므로 잠깐 이펙트보다 먼저
            fx.add(effect(EffectKind.CARD_METEOR_WARN, m.owner().slot(), m.at().x, m.at().y, m.at().x, m.at().y,
                    m.skill().radius(), m.at().progress()));
        }
        for (TimedEffect f : timedEffects) {
            boolean onSelf = f.kind == EffectKind.CARD_BLINK || f.kind == EffectKind.CARD_HEAL;
            if (onSelf && viewer >= 0 && f.owner != viewer && characters[f.owner].hidden()) {
                continue; // 숨은 채 순간이동·회복한 자리는 상대에게 보내지 않는다
            }
            fx.add(effect(f.kind, f.owner, f.x, f.y, f.x2, f.y2, f.size, 1 - f.leftMs / f.totalMs));
        }
        List<Game.CutinView> cuts = new ArrayList<>();
        for (int[] c : cutins) {
            cuts.add(new Game.CutinView(c[0], characters[c[0]].characterId(), c[1]));
        }
        int timeLeft = (int) Math.max(0, Math.ceil(Game.MATCH_TIME_MS - elapsedMs));
        return new Game.Snapshot(tick, ps, prs, fx, timeLeft, (int) Math.ceil(freezeMs), cuts);
    }
}
