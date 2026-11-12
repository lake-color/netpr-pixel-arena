package pixelarena.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 메인 화면: 하단 탭으로 3개 화면을 오간다. (1 설정 / 2 빠른 매칭 / 3 방)
final class MainScreen extends JPanel {
    static final String SETUP = "setup";
    static final String MATCH = "match";
    static final String ROOMS = "rooms";

    private final ClientMain app;
    private final CardLayout tabs = new CardLayout();
    private final JPanel tabPanel = new JPanel(tabs);
    private final JToggleButton[] tabButtons = new JToggleButton[3];
    private final JLabel who = Ui.text(" ");
    private final JLabel message = Ui.muted(" ");
    final SetupTab setup;

    // 2번 탭: 빠른 매칭
    private final JButton queueButton = Ui.bigButton("빠른 매칭 시작");
    private final JLabel queueStatus = Ui.title(" ", 16);
    private final JLabel queueLoadout = Ui.muted(" ");
    private final Timer queueTimer;
    private long queuedAt;
    private boolean queued;

    // 3번 탭: 방 목록 / 방 안
    private final CardLayout roomCards = new CardLayout();
    private final JPanel roomPanel = new JPanel(roomCards);
    private final DefaultListModel<Net.RoomInfo> roomModel = new DefaultListModel<>();
    private final JList<Net.RoomInfo> roomList = new JList<>(roomModel);
    private final JLabel roomTitle = Ui.title(" ", 22);
    private final JLabel[] memberLabels = {Ui.title(" ", 16), Ui.title(" ", 16)};
    private final JToggleButton readyButton = new JToggleButton("준비");
    private Net.RoomState room = new Net.RoomState(-1, "", List.of());

    MainScreen(ClientMain app) {
        this.app = app;
        setBackground(Ui.BG);
        setLayout(new BorderLayout(0, 8));
        Ui.pad(this, 12);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(who, BorderLayout.WEST);
        top.add(Ui.muteButton(app), BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        setup = new SetupTab(app);
        tabPanel.setOpaque(false);
        tabPanel.add(setup, SETUP);
        tabPanel.add(buildMatchTab(), MATCH);
        tabPanel.add(buildRoomTab(), ROOMS);
        add(tabPanel, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setOpaque(false);
        bottom.add(message, BorderLayout.NORTH);
        JPanel bar = new JPanel(new GridLayout(1, 3, 6, 0));
        bar.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        String[][] defs = {{SETUP, "캐릭터 · 스킬 · 키"}, {MATCH, "빠른 매칭"}, {ROOMS, "방 목록"}};
        for (int i = 0; i < 3; i++) {
            String id = defs[i][0];
            JToggleButton b = new JToggleButton(defs[i][1]);
            b.setFocusable(false);
            b.setFont(b.getFont().deriveFont(15f));
            b.addActionListener(e -> showTab(id));
            group.add(b);
            bar.add(b);
            tabButtons[i] = b;
        }
        bottom.add(bar, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        queueTimer = new Timer(500, e -> updateQueueStatus());
        showTab(SETUP);
    }

    void showTab(String id) {
        setup.cancelCapture();
        tabs.show(tabPanel, id);
        tabButtons[id.equals(SETUP) ? 0 : id.equals(MATCH) ? 1 : 2].setSelected(true);
        message.setText(" ");
        if (id.equals(MATCH)) {
            queueLoadout.setText(describe(setup.loadout()));
        }
    }

    void onWelcome() {
        who.setText("닉네임: " + app.nickname);
        showTab(SETUP);
    }

    void reset() {
        queued = false;
        queueTimer.stop();
        onQueue(false);
        onRoomState(new Net.RoomState(-1, "", List.of()));
    }

    void showError(String text) {
        message.setForeground(Ui.WARN);
        message.setText(text);
    }

    private void info(String text) {
        message.setForeground(Ui.MUTED);
        message.setText(text);
    }

    // 매칭/방에 들고 갈 설정. 문제가 있으면 오류를 보여 주고 null.
    private Loadout readyLoadout() {
        Loadout l = setup.loadout();
        String error = app.data.validate(l);
        if (error == null && !setup.keyConflicts().isEmpty()) {
            error = "키 설정에 충돌이 있습니다. 1번 탭에서 고쳐 주세요.";
        }
        if (error != null) {
            showError(error);
            return null;
        }
        return l;
    }

    private String describe(Loadout l) {
        if (app.data.validate(l) != null) {
            return "1번 탭에서 캐릭터와 스킬 카드 3장을 먼저 고르세요.";
        }
        StringBuilder s = new StringBuilder(app.data.character(l.characterId()).name()).append(" · ");
        for (String id : l.cardIds()) {
            s.append(app.data.card(id).name()).append(' ');
        }
        return s.toString().strip();
    }

    // ===== 2번 탭: 빠른 매칭 =====

    private JPanel buildMatchTab() {
        JPanel p = new JPanel();
        p.setBackground(Ui.PANEL);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.add(Box.createVerticalGlue());
        p.add(Ui.title("빠른 매칭", 26));
        p.add(Box.createVerticalStrut(10));
        queueLoadout.setAlignmentX(CENTER_ALIGNMENT);
        p.add(queueLoadout);
        p.add(Box.createVerticalStrut(30));
        p.add(queueButton);
        p.add(Box.createVerticalStrut(20));
        p.add(queueStatus);
        p.add(Box.createVerticalGlue());
        queueButton.addActionListener(e -> {
            if (queued) {
                app.send(new Net.QueueLeave());
                return;
            }
            Loadout l = readyLoadout();
            if (l != null) {
                app.send(new Net.QueueJoin(l));
            }
        });
        return p;
    }

    void onQueue(boolean queued) {
        this.queued = queued;
        queueButton.setText(queued ? "매칭 취소" : "빠른 매칭 시작");
        if (queued) {
            queuedAt = System.currentTimeMillis();
            queueTimer.start();
        } else {
            queueTimer.stop();
        }
        updateQueueStatus();
        updateLock();
    }

    private void updateQueueStatus() {
        if (!queued) {
            queueStatus.setText(" ");
            return;
        }
        long sec = (System.currentTimeMillis() - queuedAt) / 1000;
        queueStatus.setText(String.format("상대를 찾는 중... %02d:%02d", sec / 60, sec % 60));
    }

    // ===== 3번 탭: 방 목록 · 생성 · 입장 =====

    private JPanel buildRoomTab() {
        roomPanel.setOpaque(false);

        JPanel listView = new JPanel(new BorderLayout(0, 8));
        listView.setBackground(Ui.PANEL);
        Ui.pad(listView, 12);
        listView.add(Ui.title("방 목록", 22), BorderLayout.NORTH);
        roomList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        roomList.setFont(roomList.getFont().deriveFont(15f));
        roomList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                Net.RoomInfo r = (Net.RoomInfo) value;
                String text = "#" + r.id() + "  " + r.name() + "   ·  방장 " + r.host() + "   ·  " + r.players() + "/2";
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        listView.add(new JScrollPane(roomList), BorderLayout.CENTER);
        JButton refresh = Ui.button("새로고침");
        JButton create = Ui.button("방 만들기");
        JButton join = Ui.button("입장");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.setOpaque(false);
        buttons.add(refresh);
        buttons.add(create);
        buttons.add(join);
        listView.add(buttons, BorderLayout.SOUTH);
        refresh.addActionListener(e -> app.send(new Net.RoomListRequest()));
        create.addActionListener(e -> createRoom());
        join.addActionListener(e -> joinRoom());

        JPanel inside = new JPanel();
        inside.setBackground(Ui.PANEL);
        inside.setLayout(new BoxLayout(inside, BoxLayout.Y_AXIS));
        inside.add(Box.createVerticalGlue());
        inside.add(roomTitle);
        inside.add(Box.createVerticalStrut(24));
        for (JLabel l : memberLabels) {
            inside.add(l);
            inside.add(Box.createVerticalStrut(10));
        }
        inside.add(Box.createVerticalStrut(20));
        readyButton.setFocusable(false);
        readyButton.setFont(readyButton.getFont().deriveFont(16f));
        readyButton.setAlignmentX(CENTER_ALIGNMENT);
        readyButton.addActionListener(e -> app.send(new Net.RoomReady(readyButton.isSelected())));
        inside.add(readyButton);
        inside.add(Box.createVerticalStrut(10));
        JButton leave = Ui.bigButton("방 나가기");
        leave.addActionListener(e -> app.send(new Net.RoomLeave()));
        inside.add(leave);
        inside.add(Box.createVerticalStrut(10));
        JLabel hint = Ui.muted("두 사람이 모두 준비하면 경기가 시작됩니다.");
        hint.setAlignmentX(CENTER_ALIGNMENT);
        inside.add(hint);
        inside.add(Box.createVerticalGlue());

        roomPanel.add(listView, "list");
        roomPanel.add(inside, "inside");
        roomPanel.setBorder(BorderFactory.createEmptyBorder());
        return roomPanel;
    }

    private void createRoom() {
        Loadout l = readyLoadout();
        if (l == null) {
            return;
        }
        String name = JOptionPane.showInputDialog(this, "방 이름 (비우면 기본 이름)", app.nickname + "의 방");
        if (name != null) {
            app.send(new Net.RoomCreate(name, l));
        }
    }

    private void joinRoom() {
        Net.RoomInfo r = roomList.getSelectedValue();
        if (r == null) {
            showError("입장할 방을 고르세요.");
            return;
        }
        Loadout l = readyLoadout();
        if (l != null) {
            app.send(new Net.RoomJoin(r.id(), l));
        }
    }

    void onRoomList(List<Net.RoomInfo> rooms) {
        Net.RoomInfo selected = roomList.getSelectedValue();
        roomModel.clear();
        rooms.forEach(roomModel::addElement);
        if (selected != null) {
            for (int i = 0; i < roomModel.size(); i++) {
                if (roomModel.get(i).id() == selected.id()) {
                    roomList.setSelectedIndex(i);
                }
            }
        }
    }

    void onRoomState(Net.RoomState state) {
        boolean wasInRoom = room.id() >= 0;
        room = state;
        if (state.id() < 0) {
            roomCards.show(roomPanel, "list");
            if (wasInRoom) {
                info("방에서 나왔습니다.");
            }
        } else {
            roomCards.show(roomPanel, "inside");
            roomTitle.setText("#" + state.id() + "  " + state.name());
            for (int i = 0; i < 2; i++) {
                if (i < state.members().size()) {
                    Net.RoomMember m = state.members().get(i);
                    GameData.Character ch = app.data.character(m.characterId());
                    memberLabels[i].setText((i == 0 ? "[방장] " : "") + m.nickname()
                            + (ch != null ? " · " + ch.name() : "") + (m.ready() ? " · 준비 완료" : " · 준비 중"));
                    if (m.nickname().equals(app.nickname)) {
                        readyButton.setSelected(m.ready());
                        readyButton.setText(m.ready() ? "준비 취소" : "준비");
                    }
                } else {
                    memberLabels[i].setText("상대를 기다리는 중...");
                }
            }
            if (!wasInRoom) {
                showTab(ROOMS);
            }
        }
        updateLock();
    }

    void onMatchStart() {
        queued = false;
        queueTimer.stop();
        queueButton.setText("빠른 매칭 시작");
        queueStatus.setText(" ");
        updateLock();
    }

    private void updateLock() {
        setup.setLocked(queued || room.id() >= 0);
    }
}
