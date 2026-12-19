package arena.client.battle;

import arena.client.battle.character.fx.Effects;
import arena.client.battle.character.fx.NovaFx;
import arena.client.battle.character.fx.PersephoneFx;
import arena.client.ui.Assets;
import arena.client.ui.Draw;
import arena.client.ui.Sprites;
import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.List;

// 전장 그리기(배경 위 264×552, 내 캐릭터가 항상 아래)
// - 그리는 순서: 바닥 이펙트 → 투사체 → 캐릭터 → 위 이펙트 → 맞은 자리 원 → 피해 숫자
// - 캐릭터 동작(걷기·공격·피격·쓰러짐)은 서버 사건으로 시작하고, 궁극기 정지 중엔 멈춤
final class Field {
    private static final long NEVER = -100_000; // 아직 일어나지 않은 일의 시각(아주 오래전)
    private static final long FLASH_MS = 350; // 맞은 자리 원
    private static final long NUMBER_MS = 800; // 피해 숫자
    private static final long RED_MS = 180; // 맞은 캐릭터 붉은 실루엣
    private static final long HURT_MS = 450; // 내가 맞으면 화면 가장자리가 붉어짐
    private static final long SHAKE_MS = 260;

    // 캐릭터 하나의 동작 상태(시각은 동작 시계 기준)
    private static final class Motion {
        boolean placed;
        double x;
        double y;
        boolean facingLeft;
        long movedAt = NEVER;
        long attackAt = NEVER;
        long hitAt = NEVER;
        long downAt = NEVER;
        long syncedFireAt = NEVER; // 노바: 이미 동작을 맞춘 조준선의 격발 시각
        int lastHealth = -1; // 체력 + 보호막
        double hpTrail = -1; // 체력 막대 뒤에 남는 깎인 자리(비율)
        long hpTrailHoldUntil;
    }

    private record Flash(double x, double y, boolean big, boolean onMe, long at) {
    }

    private record DamageNumber(double x, double y, int amount, boolean onMe, long at) {
    }

    private record Pose(String sheet, long ms, boolean loop) {
    }

    private final int me;
    private final Net.MatchStart start;
    private final GameData data;
    private final Effects effects;
    private final Motion[] motions = {new Motion(), new Motion()};
    private final List<Flash> flashes = new ArrayList<>();
    private final List<DamageNumber> numbers = new ArrayList<>();
    private long clock; // 동작 시계: 궁극기 정지 중엔 멈춤
    private long lastNow = -1;
    private long shakeAt = NEVER;
    private double shakePower;
    private long hurtAt = NEVER;

    Field(Net.MatchStart start, GameData data) {
        this.me = start.slot();
        this.start = start;
        this.data = data;
        this.effects = new Effects(me, data);
    }

    // 매 프레임: 동작 시계 진행, 체력 막대 뒤 깎인 자리 줄이기, 다 보여 준 원·숫자 지우기 (s = null 이면 아직 상태 없음)
    void tick(Net.State s, long now) {
        boolean frozen = s != null && s.freezeLeftMs() > 0;
        if (lastNow >= 0 && !frozen) clock += now - lastNow;
        lastNow = now;
        if (s != null) {
            for (Game.PlayerView p : s.players()) shrinkTrail(motions[p.slot()], Hud.ratio(p.hp(), p.maxHp()), now);
        }
        flashes.removeIf(f -> now - f.at() > FLASH_MS);
        numbers.removeIf(n -> now - n.at() > NUMBER_MS);
    }

    // 움직임 기록 + 체력·보호막이 줄었으면 피해 숫자, 내가 맞았으면 흔들림 + 붉은 가장자리
    void onState(Net.State s, long now) {
        for (Game.PlayerView p : s.players()) {
            Motion m = motions[p.slot()];
            trackMovement(m, Game.viewX(me, p.x()), Game.viewY(me, p.y()));
            int health = p.hp() + p.shield();
            if (m.lastHealth >= 0 && health < m.lastHealth) damaged(p, m.lastHealth - health, now);
            m.lastHealth = health;
        }
        for (Game.EffectView v : s.effects()) {
            if (v.kind() == EffectKind.NOVA_AIM) syncNovaAttack(v);
        }
    }

    // 노바 공격 동작: 조준선 남은 시간 = 동작 시작부터 발사 칸까지 걸리는 시간이 되면 시작
    private void syncNovaAttack(Game.EffectView aim) {
        Motion m = motions[aim.owner()];
        String sheet = (aim.owner() == me ? "back_" : "front_") + "attack";
        double lead = Sprites.fireLeadMs("nova", sheet);
        double remain = (1 - aim.progress()) * data.skill("nova_basic").get("aimDelayMs");
        long fireAt = clock + (long) remain; // 조준선은 좌표가 같을 수 있어(상대가 서 있으면) 격발 시각으로 구분
        if (remain > lead || Math.abs(fireAt - m.syncedFireAt) < 200) return; // 아직 이르거나 이미 맞춘 조준선
        m.syncedFireAt = fireAt;
        m.attackAt = clock - (long) (lead - remain);
    }

    // 피해 숫자, 내가 맞았으면 흔들림·붉은 가장자리
    private void damaged(Game.PlayerView p, int damage, long now) {
        boolean onMe = p.slot() == me;
        numbers.add(new DamageNumber(Game.viewX(me, p.x()), Game.viewY(me, p.y()) - 6, damage, onMe, now));
        motions[p.slot()].hpTrailHoldUntil = now + 350;
        if (!onMe) return;
        hurtAt = now;
        shake(now, Math.min(7, 2 + damage * 0.25));
    }

    // 공격·피격·쓰러짐 동작 시작 + 맞은 자리 원
    // (노바 기본 공격은 격발 순간에 맞춰야 해서 syncNovaAttack 에서 시작)
    void onEvent(Game.Event e, long now) {
        Motion m = motions[e.slot()];
        switch (e.type()) {
            case SKILL_USED -> {
                if (!e.skillId().equals("nova_basic")) m.attackAt = clock;
                return;
            }
            case HIT -> m.hitAt = clock;
            case DEFEATED -> {
                if (m.downAt == NEVER) m.downAt = clock;
            }
        }
        boolean big = e.type() == Game.EventType.DEFEATED;
        flashes.add(new Flash(Game.viewX(me, e.x()), Game.viewY(me, e.y()), big, e.slot() == me, now));
    }

    // 화면 흔들기 시작
    void shake(long now, double power) {
        shakeAt = now;
        shakePower = power;
    }

    // 붉은 가장자리 세기: 맞은 직후 1 → 0
    double hurt(long now) {
        long since = now - hurtAt;
        return since < HURT_MS ? 1 - since / (double) HURT_MS : 0;
    }

    // 체력 막대 뒤 깎인 자리: 잠깐 머문 뒤 실제 체력까지 줄어듦
    private static void shrinkTrail(Motion m, double ratio, long now) {
        if (m.hpTrail < ratio) m.hpTrail = ratio;
        else if (now > m.hpTrailHoldUntil) m.hpTrail = Math.max(ratio, m.hpTrail - 0.012);
    }

    // 체력 막대 뒤 깎인 자리(비율)
    double hpTrail(int slot) {
        return motions[slot].hpTrail;
    }

    // 전장 그리기 (맞으면 화면 흔들림)
    void draw(Graphics2D g, Net.State state, long now) {
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect(0, 0, BattleScreen.W, BattleScreen.ARENA_H);
        long sinceShake = now - shakeAt;
        if (sinceShake < SHAKE_MS) { // 점점 약해지며 흔들림
            double power = shakePower * (1 - sinceShake / (double) SHAKE_MS);
            c.translate(Math.sin(sinceShake * 0.9) * power, Math.cos(sinceShake * 1.3) * power * 0.6);
        }

        // 배경, 그 위에 전장
        c.drawImage(Assets.image("arenas/" + start.arena() + ".png"), 0, 0, BattleScreen.W, BattleScreen.ARENA_H, null);
        c.translate(60, 36); // 배경 가운데의 전장(264×552)
        effects.draw(c, state, true, clock);
        for (Game.ProjectileView p : state.projectiles()) effects.projectile(c, p);
        for (Game.PlayerView p : state.players()) fighter(c, p); // 숨은 상대는 목록에 없음
        effects.draw(c, state, false, clock);
        flashes(c, now);
        damageNumbers(c, now);
        c.dispose();
    }

    // 맞은 자리 원: 커지며 사라짐(쓰러지면 크게, 내가 맞으면 붉게)
    private void flashes(Graphics2D g, long now) {
        g.setStroke(new BasicStroke(3f));
        for (Flash f : flashes) {
            double t = (now - f.at()) / (double) FLASH_MS;
            double r = (f.big() ? 60 : 24) * (0.4 + t);
            g.setColor(Assets.color(f.onMe() ? "enemy" : "white", 220 * (1 - t) / 255.0));
            g.draw(new Ellipse2D.Double(f.x() - r, f.y() - r, r * 2, r * 2));
        }
        g.setStroke(new BasicStroke(1f));
    }

    // 피해 숫자: 톡 커졌다가 떠오르며 사라짐(15 이상은 크게)
    private void damageNumbers(Graphics2D g, long now) {
        for (DamageNumber n : numbers) {
            double t = (now - n.at()) / (double) NUMBER_MS;
            double pop = t < 0.15 ? 0.7 + t / 0.15 * 0.5 : 1.2 - Math.min(0.2, t - 0.15); // 0.7 → 1.2배로 톡 → 1배
            boolean big = n.amount() >= 15;
            String color = big ? "dmg_big" : "white";
            if (n.onMe()) color = "dmg_on_me";
            Color fill = Assets.color(color);
            int size = (int) Math.round((big ? 17 : 13) * pop);
            double x = n.x() + (n.onMe() ? -8 : 8) * t;
            Graphics2D c = Draw.withAlpha(g, (1 - t) * 1.6);
            Draw.outlinedText(c, String.valueOf(n.amount()), x, n.y() - 26 * t, size, fill, Assets.color("dmg_edge"), 3f);
            c.dispose();
        }
    }

    // 캐릭터: 내 것 = 뒷모습, 상대 = 정면
    // 왕좌 → 캐릭터(숨으면 반투명) → 붉은 실루엣 → 노바 오라 → 닉네임(·상대 체력바)
    private void fighter(Graphics2D g, Game.PlayerView p) {
        boolean mine = p.slot() == me;
        double x = Game.viewX(me, p.x());
        double y = Game.viewY(me, p.y());
        Pose pose = pose(p, mine);
        int left = (int) Math.round(x - Sprites.CELL / 2.0);
        int top = (int) Math.round(y + Game.BODY_HALF_H - Sprites.FOOT_Y);
        if (p.channeling()) PersephoneFx.throne(g, x, top);

        // 캐릭터 그림 (숨으면 반투명, 맞으면 붉은 실루엣, 노바 오라)
        Composite normal = g.getComposite();
        if (p.hidden()) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.4f));
        g.drawImage(Sprites.frame(p.characterId(), pose.sheet(), pose.ms(), pose.loop(), false), left, top, null);
        long sinceHit = clock - motions[p.slot()].hitAt;
        if (sinceHit < RED_MS) { // 같은 동작의 붉은 실루엣을 겹쳐 사라지게
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.75f * (1 - sinceHit / (float) RED_MS)));
            g.drawImage(Sprites.frame(p.characterId(), pose.sheet(), pose.ms(), pose.loop(), true), left, top, null);
        }
        if (p.empowered()) NovaFx.aura(g, clock, mine, left, top);
        g.setComposite(normal);
        nameAndHp(g, p, x, y - 31, mine); // 머리 위
    }

    // 닉네임, 상대면 그 아래 작은 체력바(+ 보호막)
    private void nameAndHp(Graphics2D g, Game.PlayerView p, double x, double headY, boolean mine) {
        Draw.shadowText(g, start.nicknames().get(p.slot()), (int) x, (int) (headY - 9), Assets.color("white"), 11, 0.5);
        if (mine) return;
        int w = 80;
        int left = (int) (x - w / 2.0);
        int top = (int) (headY - 6);
        g.setColor(Assets.color("black", 160 / 255.0));
        g.fillRect(left, top, w, 3);
        g.setColor(Assets.color("enemy"));
        g.fillRect(left, top, (int) (w * Hud.ratio(p.hp(), p.maxHp())), 3);
        if (p.shield() <= 0) return;
        g.setColor(Assets.color("pale"));
        g.fillRect(left, top - 2, (int) (w * Hud.ratio(p.shield(), p.maxHp())), 2);
    }

    // 지난 상태보다 움직였으면 걷는 중 + 좌우 방향
    private void trackMovement(Motion m, double x, double y) {
        boolean movedX = Math.abs(x - m.x) > 0.01;
        boolean movedY = Math.abs(y - m.y) > 0.01;
        if (m.placed && (movedX || movedY)) m.movedAt = clock;
        if (m.placed && movedX) m.facingLeft = x < m.x;
        m.placed = true;
        m.x = x;
        m.y = y;
    }

    // 이번 프레임 동작: 쓰러짐 > 피격 > 공격 > 걷기 > 대기
    private Pose pose(Game.PlayerView p, boolean mine) {
        Motion m = motions[p.slot()];
        String face = mine ? "back_" : "front_";
        String c = p.characterId();
        if (m.downAt != NEVER) return new Pose(face + "down", clock - m.downAt, false);
        if (clock - m.hitAt < Sprites.length(c, face + "hit")) return new Pose(face + "hit", clock - m.hitAt, false);
        if (clock - m.attackAt < Sprites.length(c, face + "attack")) return new Pose(face + "attack", clock - m.attackAt, false);
        boolean walking = clock - m.movedAt < 100; // 마지막 이동 뒤 0.1초는 걷는 동작 유지
        String walk = m.facingLeft ? "walk_left" : "walk_right";
        return new Pose(face + (walking ? walk : "idle"), clock, true);
    }
}
