package pixelarena.client.screen;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import pixelarena.client.ClientMain;
import pixelarena.client.asset.Sprites;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 3번 탭: 방
// - 방 목록: 만들기 · 입장
// - 방 안: 두 사람 · 전장 고르기 · 준비 · 나가기
final class RoomTab extends JPanel {
    private final ClientMain app;
    private final Supplier<Loadout> readyLoadout; // 방에 들고 갈 설정. 문제가 있으면 오류를 보여 주고 null
    private boolean leaveRequested; // 내가 '나가기'를 눌렀다(경기 시작으로 방이 비워질 때는 알림을 띄우지 않는다)
    private final CardLayout roomCards = new CardLayout();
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
    private final JLabel roomTitle = Ui.title(" ", 20);
    private final JComponent members = membersView();
    private final JToggleButton readyButton = Ui.toggle("준비", Ui.Style.PRIMARY, 16);
    // 방 안: 전장 고르기(방장만). 순서 = 무작위, Game.ARENAS
    private final JButton prevArena = Ui.button("◀");
    private final JButton nextArena = Ui.button("▶");
    private final JLabel arenaName = Ui.title(" ", 15);
    private final JLabel arenaNote = Ui.muted(" ");
    private final JComponent arenaPreview = arenaPreview();
    private Net.RoomState room = Net.RoomState.NONE;

    RoomTab(ClientMain app, Supplier<Loadout> readyLoadout) {
        this.app = app;
        this.readyLoadout = readyLoadout;
        setLayout(roomCards);
        setOpaque(false);
        // 방 목록을 판으로 감싼다: 제목줄 / 목록 / 버튼줄
        JPanel listView = Ui.framed(new JPanel(new BorderLayout(0, 8)), 12);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(Ui.heading("방 목록"), BorderLayout.WEST);
        head.add(roomCount, BorderLayout.EAST);
        listView.add(head, BorderLayout.NORTH);

        roomList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        roomList.setOpaque(false);
        roomList.setForeground(Ui.TEXT);
        roomList.setFont(Ui.font(Font.PLAIN, 14));
        roomList.setFixedCellHeight(58);
        RoomRow row = new RoomRow();
        roomList.setCellRenderer((list, r, index, selected, focus) -> row.set(r, selected));
        roomList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    joinRoom();
                }
            }
        });
        JPanel listBox = Ui.inset(new JPanel(new BorderLayout()), 4);
        listBox.add(Ui.scroll(roomList));
        listView.add(listBox, BorderLayout.CENTER);

        JButton refresh = Ui.button("새로고침");
        JButton create = Ui.button("방 만들기");
        JButton join = Ui.styled(new JButton("입장"), Ui.Style.PRIMARY, 14);
        JPanel buttons = new JPanel(new GridLayout(1, 3, 6, 0));
        buttons.setOpaque(false);
        buttons.add(refresh);
        buttons.add(create);
        buttons.add(join);
        listView.add(buttons, BorderLayout.SOUTH);
        refresh.addActionListener(e -> app.send(new Net.RoomListRequest()));
        create.addActionListener(e -> createRoom());
        join.addActionListener(e -> joinRoom());
        join.setEnabled(false); // 방을 고르면 켜진다(가득 찬 방은 못 들어간다)
        roomList.addListSelectionListener(e -> {
            Net.RoomInfo r = roomList.getSelectedValue();
            join.setEnabled(r != null && r.players() < 2);
        });

        JPanel inside = Ui.framed(new JPanel(), 12);
        inside.setLayout(new BoxLayout(inside, BoxLayout.Y_AXIS));
        inside.add(Box.createVerticalGlue());
        inside.add(roomTitle);
        inside.add(Box.createVerticalStrut(12));
        inside.add(members);
        inside.add(Box.createVerticalStrut(14));
        JPanel arenaRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        arenaRow.setOpaque(false);
        prevArena.setPreferredSize(new Dimension(36, 30));
        nextArena.setPreferredSize(new Dimension(36, 30));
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
        readyButton.setPreferredSize(new Dimension(280, 46));
        readyButton.setMaximumSize(new Dimension(280, 46));
        readyButton.setAlignmentX(CENTER_ALIGNMENT);
        readyButton.addActionListener(e -> app.send(new Net.RoomReady(readyButton.isSelected())));
        inside.add(readyButton);
        inside.add(Box.createVerticalStrut(8));
        JButton leave = Ui.bigButton("방 나가기", Ui.Style.DANGER);
        leave.setPreferredSize(new Dimension(280, 40));
        leave.setMaximumSize(new Dimension(280, 40));
        leave.setFont(Ui.font(Font.BOLD, 15));
        leave.addActionListener(e -> {
            leaveRequested = true;
            app.send(new Net.RoomLeave());
        });
        inside.add(leave);
        inside.add(Box.createVerticalStrut(8));
        JLabel hint = Ui.muted("두 사람이 모두 준비하면 경기가 시작됩니다.");
        hint.setAlignmentX(CENTER_ALIGNMENT);
        inside.add(hint);
        inside.add(Box.createVerticalGlue());

        add(listView, "list");
        add(inside, "inside");
    }

    // 방 목록 한 줄: 번호 표, 방 이름, 방장, 사람 수 점(●○).
    // 목록이 줄마다 같은 컴포넌트에 값만 바꿔 그린다(렌더러).
    private static final class RoomRow extends JComponent {
        private Net.RoomInfo r;
        private boolean selected;

        RoomRow set(Net.RoomInfo r, boolean selected) {
            this.r = r;
            this.selected = selected;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            boolean full = r.players() >= 2;
            Graphics2D g = Ui.smooth(g0);
            int w = getWidth();
            int h = getHeight();
            g.setColor(selected ? new Color(52, 58, 86) : Ui.PANEL);
            g.fill(Ui.chamfer(2, 3, w - 4, h - 6, 4));
            if (selected) {
                g.setColor(Ui.GOLD);
                g.fillRect(2, 9, 3, h - 18);
            }
            String no = "#" + r.id();
            g.setFont(Ui.font(Font.BOLD, 12));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Ui.MUTED);
            g.drawString(no, 14, h / 2 + fm.getAscent() / 2 - 1);
            int tx = 14 + Math.max(28, fm.stringWidth(no) + 10);
            g.setFont(Ui.font(Font.BOLD, 15));
            g.setColor(full ? Ui.MUTED : Ui.TEXT);
            g.drawString(r.name(), tx, h / 2 - 3);
            g.setFont(Ui.font(Font.PLAIN, 12));
            g.setColor(Ui.MUTED);
            g.drawString("방장 " + r.host() + (full ? "  ·  가득 참" : ""), tx, h / 2 + 15);
            for (int i = 0; i < 2; i++) { // 사람 수
                int cx = w - 40 + i * 16;
                g.setColor(i < r.players() ? (full ? Ui.MUTED : Ui.GOOD) : Ui.LINE);
                if (i < r.players()) {
                    g.fillOval(cx - 5, h / 2 - 5, 10, 10);
                } else {
                    g.drawOval(cx - 5, h / 2 - 5, 10, 10);
                }
            }
            g.dispose();
        }
    }

    // 방 안 두 사람: 왼쪽 방장, 가운데 VS, 오른쪽 상대(없으면 빈 자리). 캐릭터 정면 그림 + 닉네임 + 준비 표.
    private JComponent membersView() {
        JComponent c = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                int w = getWidth();
                int h = getHeight();
                int plateW = Math.min(170, (w - 50) / 2);
                int gap = w - plateW * 2;
                for (int i = 0; i < 2; i++) {
                    int x = i == 0 ? 0 : plateW + gap;
                    memberPlate(g, i < room.members().size() ? room.members().get(i) : null, i == 0, x, 0, plateW, h);
                }
                g.setFont(Ui.font(Font.BOLD, 22));
                FontMetrics fm = g.getFontMetrics();
                g.setColor(Ui.GOLD);
                g.drawString("VS", (w - fm.stringWidth("VS")) / 2, h / 2 + fm.getAscent() / 2 - 2);
                g.dispose();
            }
        };
        c.setPreferredSize(new Dimension(380, 150));
        c.setMaximumSize(new Dimension(400, 150));
        c.setAlignmentX(CENTER_ALIGNMENT);
        return c;
    }

    private void memberPlate(Graphics2D g, Net.RoomMember m, boolean host, int x, int y, int w, int h) {
        Ui.paintFrame(g, x, y, w, h, Ui.PANEL_DEEP);
        if (m == null) {
            g.setFont(Ui.font(Font.PLAIN, 13));
            FontMetrics fm = g.getFontMetrics();
            String t = "상대를 기다리는 중…";
            g.setColor(Ui.MUTED);
            g.drawString(t, x + (w - fm.stringWidth(t)) / 2, y + h / 2);
            return;
        }
        GameData.Character ch = app.data.character(m.characterId());
        Sprites sprites = app.assets.sprites(ch.id());
        if (sprites != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(sprites.frame("front_idle", 0, true), x + (w - 80) / 2, y + 4, 80, 80, null);
        }
        g.setFont(Ui.font(Font.BOLD, 15));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(m.nickname().equals(app.nickname) ? Ui.GOLD : Ui.TEXT);
        g.drawString(m.nickname(), x + (w - fm.stringWidth(m.nickname())) / 2, y + 100);
        String sub = (host ? "방장 · " : "") + ch.name();
        g.setFont(Ui.font(Font.PLAIN, 12));
        fm = g.getFontMetrics();
        g.setColor(Ui.MUTED);
        g.drawString(sub, x + (w - fm.stringWidth(sub)) / 2, y + 117);
        String state = m.ready() ? "준비 완료" : "준비 중";
        int cw = Ui.chipWidth(g, state, 11);
        Ui.paintChip(g, state, x + (w - cw) / 2, y + 124, m.ready() ? Ui.GOOD : Ui.MUTED, 11);
    }

    // 방장이 ◀ ▶ 로 전장을 바꾼다. 서버가 바꾼 뒤 RoomState 로 다시 알려 준다.
    private void stepArena(int step) {
        List<String> ids = arenaChoices();
        int i = Math.max(0, ids.indexOf(room.arena()));
        app.send(new Net.RoomArena(ids.get(Math.floorMod(i + step, ids.size()))));
    }

    private static List<String> arenaChoices() {
        List<String> ids = new ArrayList<>();
        ids.add(Game.RANDOM_ARENA);
        Game.ARENAS.forEach(a -> ids.add(a.id()));
        return ids;
    }

    // 고른 전장의 작은 미리보기(캔버스 384×624 의 1/4).
    private JComponent arenaPreview() {
        JComponent c = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                BufferedImage img = app.assets.image("arenas/" + room.arena() + ".png"); // 무작위 = arenas/random.png
                if (img != null) {
                    Ui.drawImage(g, img, 0, 0, getWidth(), getHeight(), false);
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
        Loadout l = readyLoadout.get();
        if (l == null) {
            return;
        }
        String name = Ui.prompt(this, "방 만들기", "방 이름을 정하세요. (20자까지, 비우면 기본 이름)", app.nickname + "의 방");
        if (name != null) {
            app.send(new Net.RoomCreate(name, l));
        }
    }

    private void joinRoom() {
        Net.RoomInfo r = roomList.getSelectedValue();
        if (r == null) {
            app.toast("입장할 방을 고르세요.", true);
            return;
        }
        Loadout l = readyLoadout.get();
        if (l != null) {
            app.send(new Net.RoomJoin(r.id(), l));
        }
    }

    void onRoomList(List<Net.RoomInfo> rooms) {
        Net.RoomInfo selected = roomList.getSelectedValue();
        roomModel.clear();
        rooms.forEach(roomModel::addElement);
        roomCount.setText("방 " + rooms.size() + "개");
        if (selected != null) {
            for (int i = 0; i < roomModel.size(); i++) {
                if (roomModel.get(i).id() == selected.id()) {
                    roomList.setSelectedIndex(i);
                }
            }
        }
    }

    // 방 상태를 받는다. 방에 새로 들어왔으면 true(메인 화면이 이 탭을 보여 준다).
    boolean onRoomState(Net.RoomState state) {
        boolean wasInRoom = room.id() >= 0;
        room = state;
        if (state.id() < 0) {
            roomCards.show(this, "list");
            if (wasInRoom && leaveRequested) {
                app.toast("방에서 나왔습니다.", false);
            }
            leaveRequested = false;
        } else {
            roomCards.show(this, "inside");
            roomTitle.setText("#" + state.id() + "  " + state.name());
            for (Net.RoomMember m : state.members()) {
                if (m.nickname().equals(app.nickname)) {
                    readyButton.setSelected(m.ready());
                    readyButton.setText(m.ready() ? "준비 취소" : "준비");
                }
            }
            members.repaint();
            arenaName.setText("전장: " + Game.arenaName(state.arena()));
            boolean host = !state.members().isEmpty() && state.members().get(0).nickname().equals(app.nickname);
            prevArena.setEnabled(host);
            nextArena.setEnabled(host);
            arenaNote.setText(host ? "전장을 바꾸면 두 사람 모두 준비가 풀립니다." : "전장은 방장이 고릅니다.");
            arenaPreview.repaint();
        }
        return !wasInRoom && state.id() >= 0;
    }

    boolean inRoom() {
        return room.id() >= 0;
    }
}
