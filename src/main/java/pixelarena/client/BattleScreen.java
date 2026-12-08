package pixelarena.client;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.Game.EventType;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 대전 화면: 내가 항상 아래쪽에 보이는 탑다운 화면 하나.
// 서버 상태(월드 좌표)를 받아 그리기만 한다. 슬롯 1은 전장을 180도 돌려서 본다.
// 매 프레임 키 상태를 서버로 보낸다(바뀌었을 때, 그리고 0.1초마다 한 번).
// 기술 이펙트는 effect/, 궁극기 컷인은 CutinRenderer, 아래 HUD는 Hud 가 그린다.
final class BattleScreen extends JPanel {
    // 화면 명세(임시): 384×720 게임 px 캔버스 = 전장 384×624(벽 포함) + HUD 96. 화면에 맞게 확대해서 띄운다(pixelScale).
    static final int VIEW_W = 384;
    static final int VIEW_H = 720;
    static final int HUD_HEIGHT = 96;
    static final int ARENA_H = VIEW_H - HUD_HEIGHT;
    static final int WALL_X = (VIEW_W - Game.FIELD_WIDTH) / 2;  // 24
    static final int WALL_Y = (ARENA_H - Game.FIELD_HEIGHT) / 2; // 24
    private String arena = "";      // 이번 경기 전장 id (MatchStart)
    private BufferedImage background; // 전장 그림. 경기마다 다시 고른다
    private static final long FLASH_NANOS = 350_000_000L;
    static final boolean DEBUG = Boolean.getBoolean("pixelarena.debug");

    private record Flash(double x, double y, boolean big, boolean onMe, long start) {
    }

    // 캐릭터 동작 상태(슬롯별). 이동은 화면 위치 변화로, 공격·피격·쓰러짐은 서버 이벤트로 정한다.
    private static final class Motion {
        double x = Double.NaN;
        double y;
        long movedAt = Long.MIN_VALUE / 2;
        boolean left;
        String action;   // "attack" / "hit"
        long actionAt;
        boolean down;
        long downAt;
        String syncedAim; // 노바: 공격 동작을 이미 맞춘 조준선
        long hitAt = Long.MIN_VALUE / 2; // 마지막으로 맞은 시각(피격 동작·붉은 번쩍임)
    }

    private static final long WALK_HOLD_MS = 100; // 마지막 이동 후 이만큼은 걷는 동작 유지
    private static final long HIT_FLASH_MS = 180; // 피격 시 붉은 번쩍임 시간, 임시값

    private final ClientMain app;
    private final Timer timer = new Timer(1000 / 60, e -> frame());
    private final List<Flash> flashes = new ArrayList<>();
    private final Motion[] motions = {new Motion(), new Motion()};
    private int lastMask = -1;
    private long lastSentAt;
    private final java.util.Set<Integer> thronedSlots = new java.util.HashSet<>();
    private final EffectRenderer effects;
    private final CutinRenderer cutins;
    private final Hud hud;
    final BattleOverlay overlay;
    private int introCue; // 시작 연출 효과음: 0 아직, 1 READY 냄, 2 FIGHT 냄
    private long lastTickSecond = -1; // 남은 시간 초읽기 효과음을 낸 초

    // 경기 종료 연출: 결과를 받아도 바로 넘어가지 않고 마지막 화면을 잠시 보여 준 뒤 어둡게 사라진다.
    // 쓰러짐(체력 0)이면 쓰러지는 동작을 볼 수 있게 더 길게. 임시값.
    static final long KO_HOLD_MS = 3500;
    static final long END_HOLD_MS = 1000; // 시간 종료·기권·연결 끊김
    static final long END_FADE_MS = 800;
    private Runnable onEnded;   // null 이 아니면 종료 연출 중
    private long endingAt;      // System.nanoTime()
    private long endHoldMs;

    BattleScreen(ClientMain app) {
        this.app = app;
        effects = new EffectRenderer(app, this::nowMs, this::startAttack);
        cutins = new CutinRenderer(app);
        hud = new Hud(app);
        overlay = new BattleOverlay(app);
        setBackground(Color.BLACK);
        timer.setCoalesce(true);
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "surrender");
        getActionMap().put("surrender", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!timer.isRunning() || onEnded != null) {
                    return;
                }
                app.keys.clearHeld();
                if (Ui.confirm(BattleScreen.this, "기권", "기권하면 패배로 기록됩니다. 경기를 나갈까요?", "기권",
                        Ui.Style.DANGER) && onEnded == null) {
                    app.send(new Net.Surrender());
                }
            }
        });
    }

    // 서버가 알려 준 경기 시작: 전장, 두 사람 닉네임·캐릭터, 시작 연출 시간.
    void start(Net.MatchStart m) {
        start(m.arena());
        overlay.start(m.nicknames(), m.characterIds(), m.introMs());
        introCue = m.introMs() > 0 ? 0 : 2;
    }

    void start(String arena) {
        overlay.start(app.names, List.of("", ""), 0);
        introCue = 2;
        lastTickSecond = -1;
        this.arena = arena;
        background = null;
        app.keys.clearHeld();
        flashes.clear();
        motions[0] = new Motion();
        motions[1] = new Motion();
        lastMask = -1;
        onEnded = null;
        cutins.reset(); // 이번 대전 캐릭터를 다시 확인해 컷신 그림을 준비한다
        timer.start();
    }

    void stop() {
        onEnded = null;
        timer.stop();
    }

    // 경기가 끝났다: 입력은 더 보내지 않고, 잠시 보여 준 뒤 페이드아웃하고 then 을 부른다(화면 스레드).
    void finish(boolean knockedOut, Net.Result r, Runnable then) {
        boolean draw = r.winnerSlot() < 0;
        boolean won = r.winnerSlot() == app.mySlot;
        String outcome = draw ? "무승부" : won ? "승리" : "패배";
        Color color = draw ? new Color(210, 210, 220) : won ? Ui.GOLD : Ui.ENEMY;
        if (knockedOut) {
            overlay.finish("K.O.", outcome, color);
        } else {
            overlay.finish(outcome, r.reason(), color);
        }
        app.keys.clearHeld();
        endingAt = System.nanoTime();
        endHoldMs = knockedOut ? KO_HOLD_MS : END_HOLD_MS;
        onEnded = then;
        if (!timer.isRunning()) {
            timer.start();
        }
    }

    private long endingMs() {
        return (System.nanoTime() - endingAt) / 1_000_000;
    }

    private void frame() {
        if (onEnded != null) {
            if (endingMs() >= endHoldMs + END_FADE_MS) {
                Runnable then = onEnded;
                stop();
                then.run();
                return;
            }
            repaint();
            return;
        }
        if (introCue == 0 && overlay.readyShown()) { // 시작 연출 효과음
            introCue = 1;
            app.playSound("ready");
        }
        if (introCue == 1 && !overlay.intro()) {
            introCue = 2;
            app.playSound("fight");
        }
        Game.Snapshot snap = app.snapshot;
        if (snap != null && introCue == 2) { // 마지막 5초 초읽기
            long sec = (snap.timeLeftMs() + 999) / 1000;
            if (sec >= 1 && sec <= 5 && sec != lastTickSecond) {
                app.playSound("tick");
            }
            lastTickSecond = sec;
        }
        int mask = app.keys.poll();
        long now = System.nanoTime();
        if (mask != lastMask || now - lastSentAt > 100_000_000L) {
            lastMask = mask;
            lastSentAt = now;
            app.send(new Net.Input(mask));
        }
        repaint();
    }

    // ===== 시점 변환: 그릴 때만 쓴다. 서버 좌표는 바꾸지 않는다. =====

    static double viewX(int mySlot, double worldX) {
        return mySlot == 0 ? worldX : Game.FIELD_WIDTH - worldX;
    }

    static double viewY(int mySlot, double worldY) {
        return mySlot == 0 ? worldY : Game.FIELD_HEIGHT - worldY;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Game.Snapshot snap = app.snapshot;
        int me = app.mySlot;
        if (snap == null) {
            Hud.text(g, "서버 상태를 기다리는 중...", getWidth() / 2, getHeight() / 2, Color.LIGHT_GRAY, 16);
            g.dispose();
            return;
        }
        if (background == null) {
            BufferedImage skin = app.image("arenas/" + arena + ".png"); // 있으면 전장 그림, 없으면 임시 도트 배경
            background = skin != null ? skin
                    : ArenaArt.render(VIEW_W, ARENA_H, WALL_X, WALL_Y, Game.FIELD_WIDTH, Game.FIELD_HEIGHT);
        }
        tickClock(snap.freezeLeftMs() > 0);
        // 물리 픽셀 기준 배율과 위치(Windows 배율 무시).
        AffineTransform t = g.getTransform();
        double dpi = t.getScaleX();
        int physW = (int) Math.floor(getWidth() * dpi);
        int physH = (int) Math.floor(getHeight() * dpi);
        double s = pixelScale(physW, physH);
        int w = (int) Math.round(VIEW_W * s);
        int arenaH = (int) Math.round(ARENA_H * s);
        int px = (physW - w) / 2;
        int py = (physH - (int) Math.round(VIEW_H * s)) / 2;
        cutins.prepare(snap, me, s); // 컷신 그림은 미리 백그라운드에서 준비(새 캐릭터·새 배율일 때만)
        // 1) 전장: 1배 캔버스를 키우면(소수배) 흐려지므로, 화면 배율 그대로 직접 그린다.
        //    그림은 nearest(도트 유지), 선·면은 화면 픽셀 단위로 그려져 선명하다.
        Graphics2D f = (Graphics2D) g0.create();
        overlay.observe(snap, me);
        f.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX() + px, t.getTranslateY() + py));
        f.scale(s, s);
        f.clipRect(0, 0, VIEW_W, ARENA_H);
        f.translate(overlay.shakeX(), overlay.shakeY()); // 내가 맞으면 전장이 흔들린다
        f.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        f.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (background.getWidth() > VIEW_W) {
            Ui.drawImage(f, background, 0, 0, VIEW_W, ARENA_H, false); // 큰 그림(그린 그림, 2배): 화면 크기로 곱게 줄임
        } else {
            f.drawImage(background, 0, 0, VIEW_W, ARENA_H, null); // 1배 도트 그림
        }
        f.translate(WALL_X, WALL_Y); // 이하 월드 좌표 = 활동 영역
        collectFlashes(me);
        int sign = Game.viewSign(me);
        effects.draw(f, snap, me, true); // 바닥: 피격선, 박힌 비도
        for (Game.ProjectileView p : snap.projectiles()) {
            effects.drawProjectile(f, p, viewX(me, p.x()), viewY(me, p.y()), p.vx() * sign, p.vy() * sign, p.ownerSlot() == me);
        }
        // 숨은 상대(류헌 궁극기)는 서버가 보내지 않으므로 목록에 없다.
        thronedSlots.clear(); // 페르세포네 궁극기: 왕좌에 앉은 캐릭터는 8행 6열 그림으로
        for (Game.EffectView e : snap.effects()) {
            if (e.kind() == EffectKind.PERSEPHONE_THRONE) {
                thronedSlots.add(e.ownerSlot());
            }
        }
        for (Game.PlayerView p : snap.players()) {
            drawPlayer(f, p, viewX(me, p.x()), viewY(me, p.y()), p.facingX() * sign, p.facingY() * sign,
                    p.slot() == me);
        }
        effects.draw(f, snap, me, false); // 캐릭터 위: 조준선, 레이저, 타격, 비도
        effects.drawCardHits(f);
        drawFlashes(f);
        overlay.drawWorld(f);
        f.dispose();

        Graphics2D p = (Graphics2D) g0.create();
        p.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX(), t.getTranslateY()));

        // 3) HUD는 글자가 선명하도록 확대 이미지가 아니라 같은 배율로 직접 그린다.
        Game.PlayerView mine = snap.player(me);
        if (mine != null) {
            p.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            p.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            p.translate(px, py + arenaH);
            p.scale(s, s);
            hud.draw(p, mine, snap.timeLeftMs(), 0, 0, VIEW_W, overlay.trail(me, Hud.hpRatio(mine)));
        }
        p.dispose();

        // 4) 궁극기 컷신: 캔버스 전체(384×720) 기준으로 위에 덮어 그린다.
        if (!snap.cutins().isEmpty()) {
            Graphics2D c = (Graphics2D) g0.create();
            c.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX() + px, t.getTranslateY() + py));
            c.scale(s, s);
            c.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            c.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            cutins.draw(c, snap, me);
            c.dispose();
        }
        // 5) 연출: 상대 체력 막대, 붉은 가장자리, 시작(VS·READY·FIGHT)·끝(K.O.) 문구
        Graphics2D o = (Graphics2D) g0.create();
        o.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX() + px, t.getTranslateY() + py));
        o.scale(s, s);
        overlay.drawCanvas(o, snap, me);
        o.dispose();
        if (onEnded != null) { // 종료 연출: 잠시 뒤 화면 전체가 어두워진다
            double fade = Math.max(0, Math.min(1, (endingMs() - endHoldMs) / (double) END_FADE_MS));
            if (fade > 0) {
                g.setColor(new Color(0, 0, 0, (int) Math.round(255 * fade)));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        }
        g.dispose();
    }


    // 캔버스 VIEW_W×VIEW_H를 물리 픽셀 영역에 맞추는 배율.
    // 정수배로 화면의 90% 이상을 채우면 정수배(가장 선명), 아니면 꽉 차는 소수배. 1배보다 작아지면 작은 소수배 그대로.
    static double pixelScale(int physW, int physH) {
        double fit = Math.min(physW / (double) VIEW_W, physH / (double) VIEW_H);
        int k = (int) Math.floor(fit);
        return k >= 1 && k / fit >= 0.9 ? k : fit;
    }

    // 창 크기: 사용 가능한 화면(작업표시줄 제외)에 맞춘 배율로 캔버스를 띄우는 크기.
    static java.awt.Dimension preferredWindowContent(java.awt.GraphicsConfiguration gc) {
        double dpi = gc.getDefaultTransform().getScaleX();
        java.awt.Rectangle usable = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        double s = pixelScale((int) (usable.width * dpi), (int) ((usable.height - 40) * dpi)); // 40: 제목 표시줄
        return new java.awt.Dimension((int) Math.ceil(VIEW_W * s / dpi), (int) Math.ceil(VIEW_H * s / dpi));
    }

    private void drawPlayer(Graphics2D g, Game.PlayerView p, double x, double y, double fx, double fy, boolean mine) {
        GameData.Character ch = app.data.character(p.characterId());
        int hw = Game.BODY_HALF_W;
        int hh = Game.BODY_HALF_H;
        double r = hh;
        // 내 캐릭터는 뒷모습, 상대는 정면. 동작(대기·이동·공격·피격·쓰러짐)은 시트에서 고른다.
        // 판정: 몸통 사각형 24×38(위치 = 사각형 중심), 발밑 = 사각형 아래 변.
        Sprites sprites = ch != null ? app.sprites(ch.id()) : null;
        Color color = mine ? Ui.MINE : Ui.ENEMY;
        if (sprites != null) {
            BufferedImage img = pose(sprites, p.slot(), x, y, mine);
            int left = (int) Math.round(x - Sprites.CELL / 2.0);
            int top = (int) Math.round(y + hh - Sprites.FOOT_Y); // 칸의 발바닥 y = 60, 그림자는 그림에 들어 있다
            BufferedImage throne = thronedSlots.contains(p.slot()) ? sprites.fx("throne") : null;
            if (throne != null) { // 페르세포네 궁극기: 가시 왕좌(아치)를 캐릭터 뒤에, 조금 크게
                int size = (int) (Sprites.CELL * 1.25);
                g.drawImage(throne, (int) Math.round(x - size / 2.0), top + Sprites.CELL - size + 4, size, size, null);
            }
            Composite saved = g.getComposite();
            if (p.hidden()) { // 류헌 궁극기: 내 화면에서만 반투명하게 보인다
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.4f));
            }
            g.drawImage(img, left, top, null);
            long sinceHit = nowMs() - motions[p.slot()].hitAt;
            if (sinceHit < HIT_FLASH_MS) { // 피격: 캐릭터가 붉게 번쩍인다
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,
                        0.75f * (1 - sinceHit / (float) HIT_FLASH_MS)));
                g.drawImage(silhouette(img), left, top, null);
            }
            BufferedImage aura = p.empowered() ? sprites.fx("aura", (int) (nowMs() / 120 % 2)) : null;
            if (aura != null && !mine && sprites.mirrorFront()) {
                aura = mirroredAura.computeIfAbsent(aura, Sprites::flipped); // 반전한 정면 그림에 맞춘다
            }
            if (aura != null) { // 노바 궁극기 오라: 두 장 번갈아, 캐릭터 위에 반투명하게
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f)); // 임시값
                g.drawImage(aura, left, top, null);
            }
            g.setComposite(saved);
            if (DEBUG) { // 판정 사각형(개발 확인용: -Dpixelarena.debug=true)
                g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 150));
                g.drawRect((int) Math.round(x - hw), (int) Math.round(y - hh), hw * 2 - 1, hh * 2 - 1);
            }
            r = 50 - hh; // 이름·체력바를 머리 위로 (64칸 캐릭터 키 50)
        } else {
            // 그림이 없으면 판정 사각형을 그대로 그린다.
            g.setColor(color);
            g.fillRect((int) Math.round(x - hw), (int) Math.round(y - hh), hw * 2, hh * 2);
            g.setColor(Color.WHITE);
            g.drawRect((int) Math.round(x - hw), (int) Math.round(y - hh), hw * 2 - 1, hh * 2 - 1);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawLine((int) x, (int) y, (int) (x + fx * (r + 10)), (int) (y + fy * (r + 10)));
            g.setStroke(new BasicStroke(1f));
        }
        Hud.text(g, app.names.get(p.slot()), (int) x, (int) (y - r - 9), Color.WHITE, 11);
        if (!mine) { // 상대 체력은 머리 위, 내 체력은 HUD
            int bw = (int) (r * 2.6);
            int bx = (int) (x - bw / 2.0);
            int by = (int) (y - r - 6);
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRect(bx, by, bw, 3);
            g.setColor(Ui.ENEMY);
            g.fillRect(bx, by, (int) (bw * Hud.hpRatio(p)), 3);
            if (p.shield() > 0) { // 보호막: 체력바 위에 흰 막대
                g.setColor(new Color(240, 240, 255));
                g.fillRect(bx, by - 2, (int) (bw * Hud.shieldRatio(p)), 2);
            }
        }
    }

    private final Map<BufferedImage, BufferedImage> mirroredAura = new IdentityHashMap<>();

    // 이번 프레임에 그릴 동작. 우선순위: 쓰러짐 > 피격 > 공격 > 이동 > 대기.
    // 공격은 발사 프레임에 실제 공격이 나가므로 움직이는 중에도 끝까지 보여 준다(걷기 그림은 제자리 동작이라 미끄러지듯 보임).
    private BufferedImage pose(Sprites sprites, int slot, double x, double y, boolean mine) {
        Motion m = motions[slot];
        long now = nowMs();
        if (!Double.isNaN(m.x) && (Math.abs(x - m.x) > 0.01 || Math.abs(y - m.y) > 0.01)) {
            m.movedAt = now;
            if (Math.abs(x - m.x) > 0.01) {
                m.left = x < m.x; // 화면 기준 왼쪽/오른쪽
            }
        }
        m.x = x;
        m.y = y;
        String face = mine ? "back_" : "front_";
        if (m.down) {
            return sprites.frame(face + "down", now - m.downAt, false);
        }
        if (now - m.hitAt < sprites.length(face + "hit")) {
            return sprites.frame(face + "hit", now - m.hitAt, false);
        }
        if (m.action != null && now - m.actionAt < sprites.length(face + m.action)) {
            return sprites.frame(face + m.action, now - m.actionAt, false);
        }
        if (now - m.movedAt < WALK_HOLD_MS) {
            return sprites.frame(face + (m.left ? "walk_left" : "walk_right"), now, true);
        }
        return sprites.frame(face + "idle", now, true);
    }

    // 동작·이펙트용 시계. 궁극기 정지 중에는 흐르지 않는다.
    private long animClock;
    private long lastRealMs = -1;

    private void tickClock(boolean frozen) {
        long real = System.nanoTime() / 1_000_000L;
        if (lastRealMs >= 0 && !frozen) {
            animClock += real - lastRealMs;
        }
        lastRealMs = real;
    }

    private long nowMs() {
        return animClock;
    }

    // 노바: 격발 순간에 공격 동작의 발사 프레임이 오도록, 이펙트 쪽(EffectRenderer.syncShot)이 시작 시각을 정해 준다. 같은 조준선은 한 번만.
    private void startAttack(int slot, String aimKey, long atMs) {
        Motion m = motions[slot];
        if (!aimKey.equals(m.syncedAim)) {
            m.syncedAim = aimKey;
            m.action = "attack";
            m.actionAt = atMs;
        }
    }

    // 피격 번쩍임용: 그림 모양 그대로 붉게 칠한 실루엣.
    private final Map<BufferedImage, BufferedImage> silhouettes = new IdentityHashMap<>();

    private BufferedImage silhouette(BufferedImage src) {
        return silhouettes.computeIfAbsent(src, s -> {
            BufferedImage out = new BufferedImage(s.getWidth(), s.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < s.getHeight(); y++) {
                for (int x = 0; x < s.getWidth(); x++) {
                    int a = s.getRGB(x, y) >>> 24;
                    if (a > 0) {
                        out.setRGB(x, y, a << 24 | 0xFF3030);
                    }
                }
            }
            return out;
        });
    }

    // ===== 피격 효과 =====

    private void collectFlashes(int me) {
        long now = System.nanoTime();
        Net.Event e;
        while ((e = app.events.poll()) != null) {
            Motion m = motions[e.slot()];
            if (e.type() == EventType.ABILITY_USED) {
                String cue = castSound(e.abilityId());
                if (cue != null) {
                    app.playSound(cue, e.slot() == me ? 1f : 0.65f); // 상대 기술은 조금 작게
                }
                if (e.abilityId().equals("nova_basic")) {
                    continue; // 노바 기본 공격 동작은 조준선이 생길 때가 아니라 격발 시점에 맞춘다(EffectRenderer.syncShot)
                }
                m.action = "attack";
                m.actionAt = nowMs();
                continue;
            }
            if (e.type() == EventType.HIT) {
                m.hitAt = nowMs();
                effects.addCardHit(e.abilityId(), viewX(me, e.x()), viewY(me, e.y()), e.slot() != me);
            } else if (!m.down) {
                m.down = true;
                m.downAt = nowMs();
            }
            flashes.add(new Flash(viewX(me, e.x()), viewY(me, e.y()), e.type() == EventType.DEFEATED,
                    e.slot() == me, now));
            app.playSound(e.type() == EventType.DEFEATED ? "defeated" : e.slot() == me ? "hurt" : "hit");
        }
        flashes.removeIf(f -> now - f.start() > FLASH_NANOS);
    }

    // 기술을 쓸 때 소리: 궁극기 → "ult", 카드 → 종류별, 기본 공격은 소리 없음(자주 나서 시끄럽다).
    private String castSound(String skillId) {
        if (skillId.endsWith("_ult")) {
            return "ult";
        }
        for (GameData.Card c : app.data.cards()) {
            if (c.skillId().equals(skillId)) {
                return switch (c.kind()) {
                    case "projectile" -> "cast";
                    case "meteor", "blink", "barrier", "heal", "haste" -> c.kind();
                    default -> null;
                };
            }
        }
        return null;
    }

    private void drawFlashes(Graphics2D g) {
        long now = System.nanoTime();
        g.setStroke(new BasicStroke(3f));
        for (Flash f : flashes) {
            double t = (now - f.start()) / (double) FLASH_NANOS;
            double r = (f.big() ? 60 : 24) * (0.4 + t);
            Color base = f.onMe() ? Ui.ENEMY : Color.WHITE; // 내가 맞으면 붉게
            g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (220 * Math.max(0, 1 - t))));
            g.draw(new Ellipse2D.Double(f.x() - r, f.y() - r, r * 2, r * 2));
        }
        g.setStroke(new BasicStroke(1f));
    }
}
