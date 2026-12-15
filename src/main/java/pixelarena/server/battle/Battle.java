package pixelarena.server.battle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.function.ToIntFunction;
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
// - 매 틱 캐릭터·투사체·이펙트를 순서대로 진행
// - 궁극기 정지·컷인, 승패 판정
// - 받는 사람별 화면 정보(Snapshot)
// - 네트워크 모름, 스레드 안전 X(MatchRunner 가 동기화)
public final class Battle {

    // 피격 정보(로그용)
    public record Hit(int attacker, int target, String skillId, int damage, int hpLeft) {
    }

    // 캐릭터 표: ID, 만들기, 판정 순서(같은 틱 update·피해·이벤트), 그리는 순서(예: 페르세포네 밤 < 류헌 피격선)
    // - 새 캐릭터는 여기 한 줄
    private interface Maker {
        GameCharacter make(int slot, GameData data, Loadout loadout);
    }

    private record Entry(String id, Maker maker, int updateOrder, int effectOrder) {
    }

    private static final List<Entry> CHARACTERS = List.of(
            new Entry("nova", Nova::new, 0, 0),
            new Entry("ryuheon", Ryuheon::new, 1, 2),
            new Entry("persephone", Persephone::new, 2, 1),
            new Entry("oscar_crucia", OscarCrucia::new, 3, 3),
            new Entry("nazar", Nazar::new, 4, 4));

    // 잠깐 보였다 사라지는 표시(레이저, 타격): 자리·시간 = Mark
    private record TimedEffect(EffectKind kind, int owner, double size, Mark at) {
    }

    // 자리에 고정된 예고: delayMs 뒤 그 자리를 때림
    // - 점: 노바 조준선, 나자르 촉수, 메테오 / 선: 페르세포네 참격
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

        public boolean due(double dtMs) {
            leftMs -= dtMs;
            return leftMs <= 0;
        }

        public double progress() {
            return 1 - leftMs / totalMs;
        }
    }

    private record Meteor(GameCharacter owner, GameData.Skill skill, Mark at) {
    }

    private final GameCharacter[] characters;
    private final List<GameCharacter> updateOrder;
    private final List<GameCharacter> effectOrder;
    private final List<Projectile> projectiles = new ArrayList<>();
    private final List<TimedEffect> timedEffects = new ArrayList<>();
    private final List<Meteor> meteors = new ArrayList<>();
    private final Random random;
    private final List<int[]> cutins = new ArrayList<>(); // {slot, ageMs}
    private double freezeMs;
    private final List<Hit> hits = new ArrayList<>();
    private List<Net.Event> events = new ArrayList<>(); // 이번 틱 사건
    private boolean finished;
    private int winner = -1;
    private String finishReason = "";
    private double elapsedMs;
    private boolean resolvingIncoming; // 반사 피해는 다시 바꾸지 않음

    public Battle(GameData data, Loadout slot0, Loadout slot1) {
        this(data, slot0, slot1, new Random());
    }

    // random: 페르세포네 참격용(테스트에서 고정)
    public Battle(GameData data, Loadout slot0, Loadout slot1, Random random) {
        characters = new GameCharacter[]{entry(slot0.characterId()).maker().make(0, data, slot0),
                entry(slot1.characterId()).maker().make(1, data, slot1)};
        this.random = random;
        updateOrder = sorted(Entry::updateOrder);
        effectOrder = sorted(Entry::effectOrder);
    }

    private static Entry entry(String id) {
        for (Entry e : CHARACTERS) {
            if (e.id().equals(id)) return e;
        }
        throw new IllegalArgumentException("구현이 없는 캐릭터: " + id);
    }

    // 표의 순서대로(같은 캐릭터끼리는 슬롯 순)
    private List<GameCharacter> sorted(ToIntFunction<Entry> order) {
        List<GameCharacter> out = new ArrayList<>(List.of(characters));
        out.sort(Comparator.comparingInt(c -> order.applyAsInt(entry(c.characterId()))));
        return out;
    }

    // ===== 경기 진행 (MatchRunner 가 부름) =====

    public void input(int slot, int mask) {
        characters[slot].input(mask);
    }

    // 한 틱 진행, 이번 틱 사건 반환
    public List<Net.Event> tick(double dtMs) {
        events = new ArrayList<>();
        hits.clear();
        if (finished) return events;
        if (freezeMs > 0) {
            // 궁극기 정지: 궁극기만 쓸 수 있음(쓰면 정지 시간 다시 채움)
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
        // 2. 버프/디버프 시간(끝나면 onStatusEnded)
        for (GameCharacter c : characters) {
            c.tickStatuses(dtMs, this);
        }
        // 3. 잠깐 이펙트 시간
        timedEffects.removeIf(f -> f.at().due(dtMs));
        // 4. 진행 중인 캐릭터 기술(조준선, 비도, 참격 …)
        for (GameCharacter c : updateOrder) {
            c.update(dt, dtMs, this);
        }
        // 5. 투사체, 메테오
        projectiles.removeIf(p -> !p.tick(dt, this));
        meteors.removeIf(m -> {
            boolean land = m.at().due(dtMs);
            if (land) landMeteor(m);
            return land;
        });
        // 6. 승패
        checkFinish();
        return events;
    }

    // 승리 조건(단판)
    // - 체력 0 = 패배(동시면 무승부) / 3분 지나면 체력 많은 쪽 승(같으면 무승부)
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
        } else if (elapsedMs + 1e-6 >= Game.MATCH_TIME_MS) { // 틱 누적 오차
            finished = true;
            int hp0 = characters[0].hp();
            int hp1 = characters[1].hp();
            winner = hp0 == hp1 ? -1 : (hp0 > hp1 ? 0 : 1);
            finishReason = "시간 종료";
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

    // ===== 캐릭터(character/)가 부르는 도구 =====

    public GameCharacter character(int slot) {
        return characters[slot];
    }

    public GameCharacter opponent(GameCharacter c) {
        return characters[1 - c.slot()];
    }

    public Random random() {
        return random;
    }

    // 실제로 들어갔으면 true
    public boolean damage(GameCharacter attacker, GameCharacter target, String skillId, int amount, double x,
                          double y) {
        if (target.hp() <= 0) return false;
        int dealt = (int) Math.round(amount * (1 + target.value(StatusEffect.VULNERABLE)));
        if (!resolvingIncoming) {
            resolvingIncoming = true;
            try {
                dealt = target.incomingDamage(attacker, dealt, this);
            } finally {
                resolvingIncoming = false;
            }
        }
        if (dealt <= 0) return false; // 나자르 실: 피격 표시 없음
        target.takeDamage(dealt);
        hits.add(new Hit(attacker.slot(), target.slot(), skillId, dealt, target.hp()));
        events.add(new Net.Event(EventType.HIT, target.slot(), skillId, (float) x, (float) y));
        return true;
    }

    // 원 범위 폭발(파이어볼), 그림은 항상 남김
    void explode(GameCharacter attacker, GameData.Skill skill, double x, double y, double radius) {
        GameCharacter target = opponent(attacker);
        if (Hitbox.circle(x, y, radius, target)) damage(attacker, target, skill.id(), skill.damage(), x, y);
        addTimedEffect(EffectKind.CARD_EXPLOSION, attacker.slot(), x, y, radius, 350);
    }

    // 상대 자리에 예고(숨었으면 상대 진영 무작위), delayMs 뒤 타격
    public Mark markOpponent(GameCharacter c, double delayMs) {
        GameCharacter target = opponent(c);
        double[] at = target.hidden() ? randomEnemyPoint(c) : new double[]{target.x(), target.y()};
        return new Mark(at[0], at[1], at[0], at[1], delayMs);
    }

    void dropMeteor(GameCharacter c, GameData.Skill skill) {
        meteors.add(new Meteor(c, skill, markOpponent(c, skill.param("delayMs"))));
    }

    private void landMeteor(Meteor m) {
        Mark at = m.at();
        GameCharacter target = opponent(m.owner());
        if (Hitbox.circle(at.x, at.y, m.skill().radius(), target)) {
            damage(m.owner(), target, m.skill().id(), m.skill().damage(), at.x, at.y);
        }
        addTimedEffect(EffectKind.CARD_METEOR, m.owner().slot(), at.x, at.y, m.skill().radius(), 450);
    }

    // 부채꼴 k번째 각도(라디안), 양 끝 사이 = spreadDegrees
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
            double r = Game.BODY_HALF_H; // 몸통 앞 끝에서 발사
            projectiles.add(new Projectile(c.slot(), skill, c.x() + dx * r, c.y() + dy * r,
                    dx * skill.speed(), dy * skill.speed()));
        }
    }

    public void addTimedEffect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size,
                               double ms) {
        timedEffects.add(new TimedEffect(kind, owner, size, new Mark(x, y, x2, y2, ms)));
    }

    // 한 점 이펙트(x2 = x, y2 = y)
    public void addTimedEffect(EffectKind kind, int owner, double x, double y, double size, double ms) {
        addTimedEffect(kind, owner, x, y, x, y, size, ms);
    }

    // 상대 진영 안 무작위 {x, y}(숨은 상대 노릴 때)
    private double[] randomEnemyPoint(GameCharacter c) {
        Random r = random();
        double top = Game.enemyHalfTop(c.slot()) + Game.BODY_HALF_H;
        double bottom = Game.enemyHalfBottom(c.slot()) - Game.BODY_HALF_H;
        return new double[]{Game.BODY_HALF_W + r.nextDouble() * (Game.FIELD_WIDTH - Game.BODY_HALF_W * 2),
                top + r.nextDouble() * (bottom - top)};
    }

    // 진행도는 0~1로 자름
    public static Game.EffectView effect(EffectKind kind, int owner, double x, double y, double x2, double y2,
                                          double size, double progress) {
        return new Game.EffectView(kind, owner, (float) x, (float) y, (float) x2, (float) y2, (float) size,
                (float) Math.max(0, Math.min(1, progress)));
    }

    // 한 점 이펙트(x2 = x, y2 = y)
    public static Game.EffectView effect(EffectKind kind, int owner, double x, double y, double size, double progress) {
        return effect(kind, owner, x, y, x, y, size, progress);
    }

    // 기술 사용: 이벤트, 궁극기면 컷신·2초 정지
    void abilityUsed(GameCharacter c, GameData.Skill skill, boolean ultimate) {
        events.add(new Net.Event(EventType.ABILITY_USED, c.slot(), skill.id(), (float) c.x(), (float) c.y()));
        if (ultimate) {
            cutins.removeIf(cut -> cut[0] == c.slot());
            cutins.add(new int[]{c.slot(), 0});
            freezeMs = Game.ULT_FREEZE_MS;
        }
    }

    // ===== 화면 정보 =====

    // 전부 담은 상태(테스트)
    public Game.Snapshot snapshot(long tick) {
        return snapshot(tick, -1);
    }

    // viewer 에게 보낼 상태
    // - 숨은 상대(류헌 궁극기)는 위치를 안 넣음
    // - 이펙트 순서 = 그리는 순서
    //   캐릭터 기술(표의 그리는 순서, 각자 뒤에 상대 디버프) → 메테오 예고 → 잠깐 이펙트
    public Game.Snapshot snapshot(long tick, int viewer) {
        List<Game.PlayerView> ps = new ArrayList<>();
        for (GameCharacter c : characters) {
            if (viewer >= 0 && c.slot() != viewer && c.hidden()) continue;
            ps.add(c.view());
        }
        List<Game.ProjectileView> prs = new ArrayList<>();
        for (Projectile p : projectiles) {
            prs.add(p.view());
        }
        List<Game.EffectView> fx = new ArrayList<>();
        for (GameCharacter c : effectOrder) {
            c.addEffects(fx, viewer, this);
            // 디버프는 건 쪽 이펙트 바로 뒤
            opponent(c).addStatusEffects(fx, viewer);
        }
        for (Meteor m : meteors) { // 예고는 바닥이라 먼저
            fx.add(effect(EffectKind.CARD_METEOR_WARN, m.owner().slot(), m.at().x, m.at().y, m.skill().radius(),
                    m.at().progress()));
        }
        for (TimedEffect f : timedEffects) {
            boolean onSelf = f.kind() == EffectKind.CARD_BLINK || f.kind() == EffectKind.CARD_HEAL;
            if (onSelf && viewer >= 0 && f.owner() != viewer && characters[f.owner()].hidden()) {
                continue; // 숨은 채 순간이동·회복한 자리는 안 보냄
            }
            Mark m = f.at();
            fx.add(effect(f.kind(), f.owner(), m.x, m.y, m.x2, m.y2, f.size(), m.progress()));
        }
        List<Game.CutinView> cuts = new ArrayList<>();
        for (int[] c : cutins) {
            cuts.add(new Game.CutinView(c[0], characters[c[0]].characterId(), c[1]));
        }
        int timeLeft = (int) Math.max(0, Math.ceil(Game.MATCH_TIME_MS - elapsedMs));
        return new Game.Snapshot(tick, ps, prs, fx, timeLeft, (int) Math.ceil(freezeMs), cuts);
    }
}
