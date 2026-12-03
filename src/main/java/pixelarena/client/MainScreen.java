package pixelarena.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import pixelarena.common.Game;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 메인 화면: 위쪽 바(닉네임·전적·키 설정·소리) + 하단 탭으로 3개 화면을 오간다. (1 카드 / 2 캐릭터·매칭 / 3 방 목록)
final class MainScreen extends JPanel {
    static final String CARDS = "cards";
    static final String MATCH = "match";
    static final String ROOMS = "rooms";

    private final ClientMain app;
    private final CardLayout tabs = new CardLayout();
    private final JPanel tabPanel = new JPanel(tabs);
    private final JToggleButton[] tabButtons = new JToggleButton[3];
    private final JLabel who = Ui.title(" ", 15);
    private final JLabel record = Ui.text(" ");
    private final JButton keyButton = Ui.button("키 설정");
    private final JLabel message = Ui.muted(" ");
    final CardTab cards;
    final KeyPanel keySettings;

    // 2번 탭: 캐릭터 · 빠른 매칭
    private final List<GameData.Character> characters;
    private int characterIndex;
    private final JComponent illustration;
    private final JButton prevCharacter = Ui.button("◀");
    private final JButton nextCharacter = Ui.button("▶");
    private final JLabel characterName = Ui.title(" ", 22);
    private final JLabel characterPage = Ui.muted(" ");
    private final JLabel characterInfo = Ui.muted(" ");
    private final JButton queueButton = Ui.bigButton("빠른 매칭 시작");
    private final JLabel queueStatus = Ui.title(" ", 15);
    private final Timer queueTimer;
    private long queuedAt;
    private boolean queued;

    // 3번 탭: 방 목록 / 방 안
    private final CardLayout roomCards = new CardLayout();
    private final JPanel roomPanel = new JPanel(roomCards);
    private final DefaultListModel<Net.RoomInfo> roomModel = new DefaultListModel<>();
    private final JList<Net.RoomInfo> roomList = new JList<>(roomModel) {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (roomModel.isEmpty()) {
                g.setColor(Ui.MUTED);
                g.setFont(getFont().deriveFont(14f));
                String s = "열린 방이 없습니다. 방을 만들어 보세요.";
                FontMetrics fm = g.getFontMetrics();
                g.drawString(s, (getWidth() - fm.stringWidth(s)) / 2, 40);
            }
        }
    };
    private final JLabel roomCount = Ui.muted(" ");
    private final JLabel roomTitle = Ui.title(" ", 22);
    private final JLabel[] memberLabels = {Ui.title(" ", 16), Ui.title(" ", 16)};
    private final JToggleButton readyButton = new JToggleButton("준비");
    // 방 안: 전장 고르기(방장만). 순서 = 무작위, Game.ARENAS
    private final JButton prevArena = Ui.button("◀");
    private final JButton nextArena = Ui.button("▶");
    private final JLabel arenaName = Ui.title(" ", 16);
    private final JLabel arenaNote = Ui.muted(" ");
    private final JComponent arenaPreview = arenaPreview();
    private Net.RoomState room = Net.RoomState.NONE;

    MainScreen(ClientMain app) {
        this.app = app;
        this.characters = app.data.characters();
        setBackground(Ui.BG);
        setLayout(new BorderLayout(0, 8));
        Ui.pad(this, 12);

        cards = new CardTab(app);
        keySettings = new KeyPanel(app, cards::refresh);

        // ----- 위쪽 바 -----
        JPanel bar = new JPanel(new BorderLayout(10, 0));
        bar.setBackground(Ui.PANEL);
        Ui.framed(bar, 6);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        left.add(who);
        left.add(record);
        bar.add(left, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        keyButton.addActionListener(e -> keySettings.open(this));
        right.add(keyButton);
        right.add(Ui.muteButton(app));
        bar.add(right, BorderLayout.EAST);
        add(bar, BorderLayout.NORTH);

        tabPanel.setOpaque(false);
        tabPanel.add(cards, CARDS);
        illustration = illustrationView();
        tabPanel.add(buildMatchTab(), MATCH);
        tabPanel.add(buildRoomTab(), ROOMS);
        add(tabPanel, BorderLayout.CENTER);

        // ----- 아래: 메시지 + 탭 버튼 -----
        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setOpaque(false);
        bottom.add(message, BorderLayout.NORTH);
        JPanel tabBar = new JPanel(new GridLayout(1, 3, 6, 0));
        tabBar.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        String[][] defs = {{CARDS, "카드"}, {MATCH, "캐릭터 · 매칭"}, {ROOMS, "방 목록"}};
        for (int i = 0; i < 3; i++) {
            String id = defs[i][0];
            JToggleButton b = new JToggleButton(defs[i][1]);
            b.setFocusable(false);
            b.setFont(b.getFont().deriveFont(15f));
            b.addActionListener(e -> showTab(id));
            group.add(b);
            tabBar.add(b);
            tabButtons[i] = b;
        }
        bottom.add(tabBar, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        queueTimer = new Timer(500, e -> updateQueueStatus());
        showCharacter(0);
        showTab(MATCH);
    }

    void showTab(String id) {
        keySettings.cancelCapture();
        tabs.show(tabPanel, id);
        tabButtons[id.equals(CARDS) ? 0 : id.equals(MATCH) ? 1 : 2].setSelected(true);
        message.setText(" ");
    }

    void onWelcome() {
        who.setText(app.nickname);
        updateRecord();
        showTab(MATCH);
    }

    void updateRecord() {
        record.setText(app.wins + "승 " + app.losses + "패" + (app.draws > 0 ? " " + app.draws + "무" : ""));
    }

    void reset() {
        queued = false;
        queueTimer.stop();
        onQueue(false);
        onRoomState(Net.RoomState.NONE);
    }

    void showError(String text) {
        message.setForeground(Ui.WARN);
        message.setText(text);
    }

    private void info(String text) {
        message.setForeground(Ui.MUTED);
        message.setText(text);
    }

    // 지금 고른 캐릭터(2번 탭) + 덱(1번 탭).
    Loadout loadout() {
        return new Loadout(characters.get(characterIndex).id(), cards.cardIds());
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

    // ===== 2번 탭: 캐릭터 · 빠른 매칭 =====

    private JPanel buildMatchTab() {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBackground(Ui.PANEL);
        Ui.framed(p, 12);

        // 가운데: ◀ 일러스트 ▶
        JPanel center = new JPanel(new BorderLayout(6, 0));
        center.setOpaque(false);
        prevCharacter.addActionListener(e -> showCharacter(characterIndex - 1));
        nextCharacter.addActionListener(e -> showCharacter(characterIndex + 1));
        center.add(arrow(prevCharacter), BorderLayout.WEST);
        center.add(illustration, BorderLayout.CENTER);
        center.add(arrow(nextCharacter), BorderLayout.EAST);
        p.add(center, BorderLayout.CENTER);

        // 아래: 이름, 작은 글씨 설명, 매칭 버튼
        JPanel south = new JPanel();
        south.setOpaque(false);
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        characterPage.setAlignmentX(CENTER_ALIGNMENT);
        south.add(characterPage);
        south.add(characterName);
        south.add(Box.createVerticalStrut(4));
        characterInfo.setAlignmentX(CENTER_ALIGNMENT);
        characterInfo.setHorizontalAlignment(JLabel.CENTER);
        south.add(characterInfo);
        south.add(Box.createVerticalStrut(14));
        south.add(queueButton);
        south.add(Box.createVerticalStrut(8));
        south.add(queueStatus);
        p.add(south, BorderLayout.SOUTH);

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

    // 화살표 버튼은 일러스트 높이로 늘어나지 않게 세로 가운데에 작게.
    private static JPanel arrow(JButton b) {
        b.setMargin(new java.awt.Insets(0, 0, 0, 0));
        b.setPreferredSize(new Dimension(40, 56));
        JPanel p = new JPanel(new java.awt.GridBagLayout());
        p.setOpaque(false);
        p.add(b);
        return p;
    }

    // 캐릭터 일러스트: assets/<art>/illust.png (예: characters/nova/illust.png). 없으면 자리 표시.
    private JComponent illustrationView() {
        JComponent v = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                GameData.Character ch = characters.get(characterIndex);
                BufferedImage art = app.image(ch.art() + "/illust.png");
                if (art != null) {
                    Ui.drawImage(g, art, 0, 0, getWidth(), getHeight(), false);
                } else {
                    Ui.drawPlaceholder(g, 0, 0, getWidth(), getHeight(), Ui.LINE, ch.name() + "\n일러스트 자리");
                }
                g.dispose();
            }
        };
        v.setPreferredSize(new Dimension(260, 300));
        // 일러스트를 눌러도 다음 캐릭터
        v.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (prevCharacter.isEnabled()) {
                    showCharacter(characterIndex + (e.getX() < v.getWidth() / 2 ? -1 : 1));
                }
            }
        });
        return v;
    }

    private void showCharacter(int index) {
        int n = characters.size();
        characterIndex = (index % n + n) % n;
        GameData.Character ch = characters.get(characterIndex);
        characterName.setText(ch.name());
        characterPage.setText((characterIndex + 1) + " / " + n);
        GameData.Skill basic = app.data.skill(ch.basicAttackId());
        GameData.Skill ult = app.data.skill(ch.ultimateId());
        characterInfo.setText("<html><div style='text-align:center'>" + Ui.escape(ch.description())
                + " · 체력 " + ch.maxHp()
                + "<br>기본 공격: " + Ui.escape(basic.name()) + " (" + basic.cooldownMs() / 1000.0 + "초마다 자동)"
                + "<br>궁극기: " + Ui.escape(ult.name()) + "</div></html>");
        illustration.repaint();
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

        // 방 목록을 테두리 상자로 감싼다: 제목줄 / 목록 / 버튼줄
        JPanel listView = Ui.framed(new JPanel(new BorderLayout(0, 8)), 12);
        listView.setBackground(Ui.PANEL);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(Ui.title("방 목록", 20), BorderLayout.WEST);
        head.add(roomCount, BorderLayout.EAST);
        listView.add(head, BorderLayout.NORTH);

        roomList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        roomList.setBackground(Ui.BG);
        roomList.setForeground(Ui.TEXT);
        roomList.setSelectionBackground(Ui.LINE);
        roomList.setSelectionForeground(Ui.TEXT);
        roomList.setFont(roomList.getFont().deriveFont(15f));
        roomList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                Net.RoomInfo r = (Net.RoomInfo) value;
                boolean full = r.players() >= 2;
                String text = "<html><b>#" + r.id() + "  " + Ui.escape(r.name()) + "</b>"
                        + "<br><font color='#969aaa'>방장 " + Ui.escape(r.host()) + " · " + r.players() + "/2"
                        + (full ? " · 가득 참" : "") + "</font></html>";
                JLabel l = (JLabel) super.getListCellRendererComponent(list, text, index, selected, false);
                l.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.PANEL),
                        BorderFactory.createEmptyBorder(8, 10, 8, 10)));
                if (full && !selected) {
                    l.setForeground(Ui.MUTED);
                }
                return l;
            }
        });
        roomList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    joinRoom();
                }
            }
        });
        JScrollPane scroll = new JScrollPane(roomList);
        scroll.setBorder(BorderFactory.createLineBorder(Ui.BG.brighter()));
        listView.add(scroll, BorderLayout.CENTER);

        JButton refresh = Ui.button("새로고침");
        JButton create = Ui.button("방 만들기");
        JButton join = Ui.button("입장");
        JPanel buttons = new JPanel(new GridLayout(1, 3, 6, 0));
        buttons.setOpaque(false);
        buttons.add(refresh);
        buttons.add(create);
        buttons.add(join);
        listView.add(buttons, BorderLayout.SOUTH);
        refresh.addActionListener(e -> app.send(new Net.RoomListRequest()));
        create.addActionListener(e -> createRoom());
        join.addActionListener(e -> joinRoom());

        JPanel inside = Ui.framed(new JPanel(), 12);
        inside.setBackground(Ui.PANEL);
        inside.setLayout(new BoxLayout(inside, BoxLayout.Y_AXIS));
        inside.add(Box.createVerticalGlue());
        inside.add(roomTitle);
        inside.add(Box.createVerticalStrut(24));
        for (JLabel l : memberLabels) {
            inside.add(l);
            inside.add(Box.createVerticalStrut(10));
        }
        inside.add(Box.createVerticalStrut(14));
        JPanel arenaRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        arenaRow.setOpaque(false);
        arenaRow.add(prevArena);
        arenaRow.add(arenaName);
        arenaRow.add(nextArena);
        arenaRow.setAlignmentX(CENTER_ALIGNMENT);
        arenaRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, arenaRow.getPreferredSize().height));
        prevArena.addActionListener(e -> stepArena(-1));
        nextArena.addActionListener(e -> stepArena(1));
        inside.add(arenaRow);
        inside.add(Box.createVerticalStrut(6));
        inside.add(arenaPreview);
        inside.add(Box.createVerticalStrut(4));
        arenaNote.setAlignmentX(CENTER_ALIGNMENT);
        inside.add(arenaNote);
        inside.add(Box.createVerticalStrut(14));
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
        return roomPanel;
    }

    // 방장이 ◀ ▶ 로 전장을 바꾼다. 서버가 바꾼 뒤 RoomState 로 다시 알려 준다.
    private void stepArena(int step) {
        List<String> ids = arenaChoices();
        int i = Math.max(0, ids.indexOf(room.arena()));
        app.send(new Net.RoomArena(ids.get(Math.floorMod(i + step, ids.size()))));
    }

    private static List<String> arenaChoices() {
        List<String> ids = new java.util.ArrayList<>();
        ids.add(Game.RANDOM_ARENA);
        Game.ARENAS.forEach(a -> ids.add(a.id()));
        return ids;
    }

    // 고른 전장의 작은 미리보기(캔버스 384×624 의 1/4). 무작위면 자리 표시.
    private JComponent arenaPreview() {
        JComponent c = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                Game.Arena a = Game.arena(room.arena());
                BufferedImage img = a == null ? null : app.image("arenas/" + a.id() + ".png");
                if (img != null) {
                    Ui.drawImage(g, img, 0, 0, getWidth(), getHeight(), false);
                } else {
                    Ui.drawPlaceholder(g, 0, 0, getWidth(), getHeight(), Ui.LINE, a == null ? "무작위" : a.name());
                }
                g.dispose();
            }
        };
        Dimension d = new Dimension(96, 156);
        c.setPreferredSize(d);
        c.setMinimumSize(d);
        c.setMaximumSize(d);
        c.setAlignmentX(CENTER_ALIGNMENT);
        return c;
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
        roomCount.setText(rooms.size() + "개");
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
            Game.Arena a = Game.arena(state.arena());
            arenaName.setText("전장: " + (a == null ? "무작위" : a.name()));
            boolean host = !state.members().isEmpty() && state.members().get(0).nickname().equals(app.nickname);
            prevArena.setEnabled(host);
            nextArena.setEnabled(host);
            arenaNote.setText(host ? "전장을 바꾸면 두 사람 모두 준비가 풀립니다." : "전장은 방장이 고릅니다.");
            arenaPreview.repaint();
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

    // 매칭 대기·방에 있는 동안은 들고 들어간 캐릭터·덱·키가 바뀌지 않게 잠근다.
    private void updateLock() {
        boolean locked = queued || room.id() >= 0;
        cards.setLocked(locked);
        keySettings.setLocked(locked);
        prevCharacter.setEnabled(!locked);
        nextCharacter.setEnabled(!locked);
    }
}
