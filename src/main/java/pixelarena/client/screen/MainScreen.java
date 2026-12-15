package pixelarena.client.screen;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Button;
import pixelarena.client.ui.Canvas;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 메인 화면: 고정 캔버스 528×990(대전 화면과 같은 비율), 창에 맞춰 키움
// - 위: 프로필(얼굴·닉네임·전적) + 키 설정·소리 버튼
// - 가운데: 고른 탭(CardTab / MatchTab / RoomTab)
// - 아래: 탭 버튼 3개(고른 탭 = _on 그림)
// - 바탕·버튼은 구운 그림(assets/ui/main/), 바뀌는 글자만 코드
public final class MainScreen extends Canvas {
    public static final int W = 528;
    public static final int H = 990;
    static final int CARDS = 0;
    public static final int MATCH = 1;
    static final int ROOMS = 2;

    private final ClientMain app;
    private final Button keyButton;
    private final Button muteButton;
    private final Button[] tabButtons = new Button[3];
    public final CardTab cards;
    final KeyPanel keySettings;
    private final MatchTab match;
    private final RoomTab rooms;
    private final Tab[] tabs;
    private int tab = MATCH;

    public MainScreen(ClientMain app) {
        super(W, H);
        this.app = app;
        cards = new CardTab(app, this);
        keySettings = new KeyPanel(app, cards::refresh);
        match = new MatchTab(app, this);
        rooms = new RoomTab(app, this);
        tabs = new Tab[]{cards, match, rooms};
        keyButton = new Button("keys", 312, 18, 88, 44, () -> keySettings.open(this));
        muteButton = new Button("sound_on", 406, 18, 98, 43, () -> app.setMuted(!app.muted()));
        String[] names = {"tab_cards", "tab_match", "tab_rooms"};
        for (int i = 0; i < 3; i++) {
            int id = i;
            tabButtons[i] = new Button(names[i], 11 + i * 170, 938, 166, 42, () -> showTab(id));
        }
        showTab(MATCH);
    }

    @Override
    protected void draw(Graphics2D g) {
        Ui.drawImage(g, app.assets.image("ui/main/bg.png"), 0, 0, W, H, false);
        drawProfile(g, 18, 18, 46);
        muteButton.name = app.muted() ? "sound_off" : "sound_on"; // 타이틀에서 바꾼 것도 맞춤
        tabs[tab].draw(g);
        for (Button b : buttons()) b.draw(g, app.assets);
    }

    // 지금 보이는 버튼 전부
    private List<Button> buttons() {
        List<Button> all = new ArrayList<>(List.of(keyButton, muteButton));
        all.addAll(List.of(tabButtons));
        all.addAll(tabs[tab].buttons());
        return all;
    }

    @Override
    protected void hover(int x, int y) {
        boolean hand = Button.hover(buttons(), x, y) | tabs[tab].move(x, y);
        setCursor(Cursor.getPredefinedCursor(hand ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        repaint();
    }

    @Override
    protected void press(int x, int y, int clicks) {
        if (!Button.press(buttons(), x, y)) tabs[tab].press(x, y, clicks);
        repaint();
    }

    @Override
    protected void release(int x, int y) {
        Button.release(buttons(), x, y);
        repaint();
    }

    @Override
    protected void wheel(int x, int y, int notches) {
        tabs[tab].wheel(x, y, notches);
        repaint();
    }

    public void showTab(int id) {
        keySettings.cancelCapture();
        tab = id;
        for (int i = 0; i < 3; i++) tabButtons[i].selected = i == id;
        repaint();
    }

    public void onWelcome() {
        updateRecord();
        showTab(MATCH);
    }

    public void updateRecord() {
        repaint();
    }

    public void reset() {
        onQueue(false);
        onRoomState(Net.RoomState.NONE);
    }

    public void showError(String text) {
        app.toast(text, true);
    }

    // 고른 캐릭터 + 덱
    Loadout loadout() {
        return new Loadout(match.character().id(), cards.cardIds());
    }

    // 매칭·방에 들고 갈 설정, 문제 있으면 오류 띄우고 null
    Loadout readyLoadout() {
        Loadout l = loadout();
        String error = app.data.validate(l);
        if (error == null && !app.keys.conflicts().isEmpty()) error = "키 설정에 충돌이 있습니다. 위쪽 '키 설정'에서 고쳐 주세요.";
        if (error != null) {
            showError(error);
            return null;
        }
        return l;
    }

    // 위쪽 바 왼쪽: 얼굴 + 닉네임 + 전적·승률
    private void drawProfile(Graphics2D g, int x, int y, int h) {
        int d = Math.min(40, h - 4);
        GameData.Character ch = match.character();
        portrait(g, app, ch.id(), x + 4, y + (h - d) / 2, d, app.assets.characterColor(ch.id()));
        int tx = x + 4 + d + 10;
        g.setFont(Ui.font(Font.BOLD, 16));
        g.setColor(Colors.GOLD);
        g.drawString(app.nickname == null ? "" : app.nickname, tx, y + h / 2 - 2);
        int games = app.wins + app.losses + app.draws;
        String rec = app.wins + "승 " + app.losses + "패" + (app.draws > 0 ? " " + app.draws + "무" : "");
        g.setFont(Ui.font(Font.PLAIN, 12));
        g.setColor(Colors.MUTED);
        g.drawString(rec, tx, y + h / 2 + 15);
        if (games > 0) {
            String rate = "승률 " + Math.round(app.wins * 100.0 / games) + "%";
            Ui.paintChip(g, rate, tx + g.getFontMetrics().stringWidth(rec) + 8, y + h / 2 + 2,
                    app.wins * 2 >= games ? Colors.GOOD : Colors.MUTED, 10);
        }
    }

    // 원 안 얼굴(테두리 ring)
    static void portrait(Graphics2D g, ClientMain app, String characterId, int x, int y, int d, Color ring) {
        Ui.portrait(g, app.assets.sprites(characterId), x, y, d, Ui.mix(ring, Colors.BG, 0.7), ring, 2f);
    }

    public void onQueue(boolean queued) {
        match.onQueue(queued);
        updateLock();
    }

    public void onRoomList(List<Net.RoomInfo> list) {
        rooms.onRoomList(list);
    }

    public void onRoomState(Net.RoomState state) {
        if (rooms.onRoomState(state)) showTab(ROOMS);
        updateLock();
    }

    // 매칭·방 안에서는 캐릭터·덱·키 잠금
    private void updateLock() {
        boolean locked = match.queued() || rooms.inRoom();
        cards.setLocked(locked);
        keySettings.setLocked(locked);
        match.locked = locked;
        repaint();
    }
}
