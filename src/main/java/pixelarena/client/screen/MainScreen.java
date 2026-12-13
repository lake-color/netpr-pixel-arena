package pixelarena.client.screen;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.util.List;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 메인 화면
// - 위쪽 바: 닉네임·전적·키 설정·소리
// - 아래 탭: 1 카드 / 2 캐릭터·매칭 / 3 방 목록
public final class MainScreen extends JPanel {
    static final String CARDS = "cards";
    public static final String MATCH = "match";
    static final String ROOMS = "rooms";

    private final ClientMain app;
    private final CardLayout tabs = new CardLayout();
    private final JPanel tabPanel = new JPanel(tabs);
    private final JToggleButton[] tabButtons = new JToggleButton[3];
    private final JComponent profile = profileView();
    private final JButton keyButton = Ui.button("키 설정");
    public final CardTab cards;
    final KeyPanel keySettings;
    private final MatchTab match;
    private final RoomTab rooms;

    public MainScreen(ClientMain app) {
        this.app = app;
        setBackground(Ui.BG);
        setLayout(new BorderLayout(0, 8));
        Ui.pad(this, 10);

        cards = new CardTab(app);
        keySettings = new KeyPanel(app, cards::refresh);

        // ----- 위쪽 바 -----
        JPanel bar = new JPanel(new BorderLayout(10, 0));
        Ui.framed(bar, 6);
        bar.add(profile, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        keyButton.addActionListener(e -> keySettings.open(this));
        right.add(keyButton);
        right.add(app.muteButton());
        bar.add(right, BorderLayout.EAST);
        add(bar, BorderLayout.NORTH);

        tabPanel.setOpaque(false);
        tabPanel.add(cards, CARDS);
        match = new MatchTab(app, this::readyLoadout, profile::repaint);
        rooms = new RoomTab(app, this::readyLoadout);
        tabPanel.add(match, MATCH);
        tabPanel.add(rooms, ROOMS);
        add(tabPanel, BorderLayout.CENTER);

        // ----- 아래: 탭 버튼 -----
        JPanel tabBar = new JPanel(new GridLayout(1, 3, 4, 0));
        tabBar.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        String[][] defs = {{CARDS, "카드"}, {MATCH, "캐릭터 · 매칭"}, {ROOMS, "방 목록"}};
        for (int i = 0; i < 3; i++) {
            String id = defs[i][0];
            JToggleButton b = Ui.toggle(defs[i][1], Ui.Style.TAB, 15);
            b.setPreferredSize(new Dimension(100, 42));
            b.addActionListener(e -> showTab(id));
            group.add(b);
            tabBar.add(b);
            tabButtons[i] = b;
        }
        add(tabBar, BorderLayout.SOUTH);

        showTab(MATCH);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Ui.paintBackdrop((Graphics2D) g, getWidth(), getHeight());
    }

    public void showTab(String id) {
        keySettings.cancelCapture();
        tabs.show(tabPanel, id);
        tabButtons[id.equals(CARDS) ? 0 : id.equals(MATCH) ? 1 : 2].setSelected(true);
    }

    public void onWelcome() {
        updateRecord();
        showTab(MATCH);
    }

    public void updateRecord() {
        profile.repaint();
    }

    public void reset() {
        onQueue(false);
        onRoomState(Net.RoomState.NONE);
    }

    public void showError(String text) {
        app.toast(text, true);
    }

    // 지금 고른 캐릭터(2번 탭) + 덱(1번 탭).
    Loadout loadout() {
        return new Loadout(match.character().id(), cards.cardIds());
    }

    // 매칭/방에 들고 갈 설정. 문제가 있으면 오류를 보여 주고 null.
    private Loadout readyLoadout() {
        Loadout l = loadout();
        String error = app.data.validate(l);
        if (error == null && !app.keys.conflicts().isEmpty()) {
            error = "키 설정에 충돌이 있습니다. 위쪽 '키 설정'에서 고쳐 주세요.";
        }
        if (error != null) {
            showError(error);
            return null;
        }
        return l;
    }

    // 위쪽 바 왼쪽: 고른 캐릭터 얼굴(원) + 닉네임 + 전적·승률.
    private JComponent profileView() {
        JComponent c = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                int h = getHeight();
                int d = Math.min(40, h - 4);
                GameData.Character ch = match.character();
                MatchTab.portrait(g, app, ch.id(), 4, (h - d) / 2, d, app.assets.characterColor(ch.id()));
                int tx = 4 + d + 10;
                g.setFont(Ui.font(Font.BOLD, 16));
                g.setColor(Ui.GOLD);
                String nick = app.nickname == null ? "" : app.nickname;
                g.drawString(nick, tx, h / 2 - 2);
                int games = app.wins + app.losses + app.draws;
                String rec = app.wins + "승 " + app.losses + "패" + (app.draws > 0 ? " " + app.draws + "무" : "");
                g.setFont(Ui.font(Font.PLAIN, 12));
                g.setColor(Ui.MUTED);
                g.drawString(rec, tx, h / 2 + 15);
                if (games > 0) {
                    String rate = "승률 " + Math.round(app.wins * 100.0 / games) + "%";
                    Ui.paintChip(g, rate, tx + g.getFontMetrics().stringWidth(rec) + 8, h / 2 + 2,
                            app.wins * 2 >= games ? Ui.GOOD : Ui.MUTED, 10);
                }
                g.dispose();
            }
        };
        c.setPreferredSize(new Dimension(200, 46));
        return c;
    }


    public void onQueue(boolean queued) {
        match.onQueue(queued);
        updateLock();
    }

    public void onRoomList(List<Net.RoomInfo> list) {
        rooms.onRoomList(list);
    }

    public void onRoomState(Net.RoomState state) {
        if (rooms.onRoomState(state)) {
            showTab(ROOMS);
        }
        updateLock();
    }

    // 매칭 대기·방에 있는 동안은 들고 들어간 캐릭터·덱·키가 바뀌지 않게 잠근다.
    private void updateLock() {
        boolean locked = match.queued() || rooms.inRoom();
        cards.setLocked(locked);
        keySettings.setLocked(locked);
        match.setLocked(locked);
    }
}
