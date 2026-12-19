package arena.client.battle;

import arena.client.App;
import arena.client.Keys;
import arena.client.screen.Screen;
import arena.client.ui.Assets;
import arena.client.ui.Draw;
import arena.common.Game;
import arena.common.Net;
import java.awt.Graphics2D;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

// 대전 화면(384×720 = 전장 624 + HUD 96): 흐름만 맡음
// - 키 보내기, 기권, 소리, 경기 끝 → 결과 화면
// - 그리기는 Field(전장) → Hud(아래 판) → Overlay(컷인·시작·끝) 순서로 맡김
public final class BattleScreen extends Screen {
    public static final int W = 384;
    public static final int H = 720;
    static final int ARENA_H = 624;
    private static final long END_FADE_MS = 800; // 결과 화면 전에 어두워지는 시간

    private final Net.MatchStart start;
    private final int me;
    private final Keys keys;
    private final Field field;
    private final Hud hud;
    private final Overlay overlay;
    private final long startedAt = System.currentTimeMillis();
    private Net.State state;
    private int sentKeys = -1;
    private long sentAt;
    private boolean escHeld;
    private boolean askingSurrender;
    private JDialog surrenderDialog; // 떠 있는 기권 확인 창 (경기가 끝나면 닫음)
    private int soundedStep; // 소리 낸 시작 연출 단계
    private long soundedSecond = -1; // 소리 낸 마지막 5초 초읽기
    private Net.Result result;
    private long endAt;

    public BattleScreen(App app, Net.MatchStart start) {
        super(app, -1, W, H);
        pixelArt = true;
        this.start = start;
        this.me = start.slot();
        this.keys = app.keys();
        this.field = new Field(start, app.data());
        this.hud = new Hud(app.data(), keys);
        this.overlay = new Overlay(start, app.data());
    }

    // 대전 화면이 뜬 뒤 지난 ms
    private long now() {
        return System.currentTimeMillis() - startedAt;
    }

    // 서버 상태 받음: 이번 틱 사건(동작·소리) 먼저, 그다음 화면 상태
    public void onState(Net.State s) {
        for (Game.Event e : s.events()) onEvent(e);
        field.onState(s, now());
        state = s;
    }

    // 서버 사건: 동작·소리
    private void onEvent(Game.Event e) {
        field.onEvent(e, now());
        boolean mine = e.slot() == me;
        switch (e.type()) {
            case SKILL_USED -> { // 카드만 소리(카드 이름 소리 파일), 상대 카드는 작게
                if (app.data().cardIds().contains(e.skillId())) Assets.play(e.skillId(), mine ? 1f : 0.65f);
            }
            case HIT -> Assets.play(mine ? "hurt" : "hit", 0.45f);
            case DEFEATED -> Assets.play("defeated", 1f);
        }
    }

    // 경기 끝: 입력 멈춤 → 마지막 장면 잠시 → 어두워짐 → 결과 화면
    public void onResult(Net.Result r) {
        result = r;
        endAt = now();
        if (surrenderDialog != null) surrenderDialog.dispose();
        if (knockedOut()) field.shake(endAt, 9);
    }

    // 누가 쓰러져서 끝났나
    private boolean knockedOut() {
        return result.hpLeft().stream().anyMatch(hp -> hp <= 0);
    }

    // 마지막 장면을 보여 주는 시간: 쓰러지면 길게
    private long endHoldMs() {
        return knockedOut() ? 3500 : 1000;
    }

    // 승리·패배·무승부 글자
    private String outcomeText() {
        return switch (result.outcome(me)) {
            case "win" -> "승리";
            case "lose" -> "패배";
            default -> "무승부";
        };
    }

    // 매 프레임: 동작 시계 → 끝났으면 결과 화면으로, 아니면 소리·키 보내기·ESC 기권
    @Override
    public void frame() {
        long now = now();
        field.tick(state != null && state.freezeLeftMs() > 0, now);
        if (result != null) {
            if (now - endAt >= endHoldMs() + END_FADE_MS) app.showResult(start, result);
            return;
        }
        playCountdown(now);
        sendKeys(now);
        boolean esc = keys.isHeld(Keys.ESC);
        boolean focused = SwingUtilities.getWindowAncestor(this).isFocused(); // 한 PC 에 창 둘이면 ESC 는 둘 다 받음
        if (esc && !escHeld && !askingSurrender && focused) askSurrender();
        escHeld = esc;
    }

    // 시작 연출 READY·3·2·1·FIGHT!, 경기 마지막 5초 초읽기
    private void playCountdown(long now) {
        int step = overlay.introStep(now);
        if (step > soundedStep) {
            soundedStep = step;
            String sound = switch (step) {
                case 1 -> "ready";
                case 5 -> "fight";
                default -> "tick"; // 3, 2, 1
            };
            Assets.play(sound, 1f);
        }
        if (state == null || soundedStep < 5) return;
        long second = (state.timeLeftMs() + 999) / 1000;
        if (second >= 1 && second <= 5 && second != soundedSecond) Assets.play("tick", 1f);
        soundedSecond = second;
    }

    // 누른 키가 바뀌면 바로, 그대로여도 0.1초마다 다시 보냄 (시작 연출 중·기권 확인 중엔 안 누른 것으로)
    private void sendKeys(long now) {
        boolean fighting = overlay.introStep(now) == 5;
        int pressed = fighting && !askingSurrender ? keys.pressedActions() : 0;
        if (pressed == sentKeys && now - sentAt <= 100) return;
        sentKeys = pressed;
        sentAt = now;
        app.sendKeys(pressed);
    }

    // ESC = 기권 확인 창
    private void askSurrender() {
        askingSurrender = true;
        SwingUtilities.invokeLater(() -> {
            JOptionPane pane = new JOptionPane("기권하면 패배로 기록됩니다. 경기를 나갈까요?", JOptionPane.WARNING_MESSAGE,
                    JOptionPane.OK_CANCEL_OPTION);
            surrenderDialog = pane.createDialog(this, "기권");
            surrenderDialog.setVisible(true); // 닫힐 때까지 기다림
            surrenderDialog = null;
            askingSurrender = false;
            boolean ok = Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue());
            if (ok && result == null) app.surrender();
        });
    }

    // 전장 → 아래 HUD → 덮는 연출 (상태가 오기 전엔 기다림 글자)
    @Override
    protected void draw(Graphics2D g) {
        if (state == null) {
            Draw.shadowText(g, "서버 상태를 기다리는 중...", W / 2, H / 2, Assets.color("white"), 16, 0.5);
            return;
        }
        long now = now();
        field.draw(g, state, now);

        // 아래 HUD
        Game.PlayerView mine = state.player(me);
        Graphics2D bottom = (Graphics2D) g.create();
        bottom.translate(0, ARENA_H);
        double myTrail = field.hpTrail(me, Hud.ratio(mine.hp(), mine.maxHp()), now);
        hud.draw(bottom, mine, state.timeLeftMs(), myTrail);
        bottom.dispose();

        // 덮는 연출: 붉은 가장자리 → 컷인 → 상대 체력바 → 시작·끝
        Overlay.redEdge(g, mine, field.hurt(now), now);
        if (!state.cutins().isEmpty()) overlay.ultimate(g, state);
        if (overlay.introStep(now) == 5) {
            Game.PlayerView foe = state.player(1 - me); // 숨었으면 null
            double trail = foe == null ? 0 : field.hpTrail(1 - me, Hud.ratio(foe.hp(), foe.maxHp()), now);
            Hud.foeBar(g, start.nicknames().get(1 - me), foe, trail);
        }
        overlay.intro(g, now);
        if (result != null) drawEnd(g, now);
    }

    // 끝 연출 + 결과 화면 전 어두워짐. 리본: 쓰러졌으면 승패, 아니면 끝난 까닭(시간 종료, 기권 …)
    private void drawEnd(Graphics2D g, long now) {
        String ribbon = knockedOut() ? outcomeText() : result.reason();
        overlay.end(g, now - endAt, result.outcome(me), knockedOut(), ribbon);
        double fade = (now - endAt - endHoldMs()) / (double) END_FADE_MS;
        g.setColor(Assets.color("black", fade));
        g.fillRect(0, 0, W, H);
    }
}
