package pixelarena.client;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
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
    private final JComponent profile = profileView();
    private final JButton keyButton = Ui.button("키 설정");
    final CardTab cards;
    final KeyPanel keySettings;

    // 2번 탭: 캐릭터 · 빠른 매칭
    private final List<GameData.Character> characters;
    private int characterIndex;
    private final JComponent illustration;
    private final JButton prevCharacter = Ui.button("◀");
    private final JButton nextCharacter = Ui.button("▶");
    private final JComponent characterInfo = characterInfoView();
    private final JButton queueButton = Ui.bigButton("빠른 매칭 시작");
    private final JLabel queueStatus = Ui.title(" ", 14);
    private final Timer queueTimer;
    private long queuedAt;
    private boolean queued;
    private boolean leaveRequested; // 내가 '나가기'를 눌렀다(경기 시작으로 방이 비워질 때는 알림을 띄우지 않는다)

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

    MainScreen(ClientMain app) {
        this.app = app;
        this.characters = app.data.characters();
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
        bottom.add(tabBar, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        queueTimer = new Timer(500, e -> updateQueueStatus());
        int savedCharacter = 0;
        for (int i = 0; i < characters.size(); i++) {
            if (characters.get(i).id().equals(app.settings.get("character", ""))) {
                savedCharacter = i;
            }
        }
        showCharacter(savedCharacter);
        showTab(MATCH);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Ui.paintBackdrop((Graphics2D) g, getWidth(), getHeight());
    }

    void showTab(String id) {
        keySettings.cancelCapture();
        tabs.show(tabPanel, id);
        tabButtons[id.equals(CARDS) ? 0 : id.equals(MATCH) ? 1 : 2].setSelected(true);
    }

    void onWelcome() {
        updateRecord();
        showTab(MATCH);
    }

    void updateRecord() {
        profile.repaint();
    }

    void reset() {
        queued = false;
        queueTimer.stop();
        onQueue(false);
        onRoomState(Net.RoomState.NONE);
    }

    void showError(String text) {
        app.toast(text, true);
    }

    private void info(String text) {
        app.toast(text, false);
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

    // 위쪽 바 왼쪽: 고른 캐릭터 얼굴(원) + 닉네임 + 전적·승률.
    private JComponent profileView() {
        JComponent c = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                int h = getHeight();
                int d = Math.min(40, h - 4);
                GameData.Character ch = characters.get(characterIndex);
                portrait(g, ch.id(), 4, (h - d) / 2, d, characterColor(ch.id()));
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

    // 캐릭터 정면 그림의 얼굴 쪽을 원 안에(테두리 = 캐릭터 색). 그림이 없으면 이름 첫 글자.
    void portrait(Graphics2D g, String characterId, int x, int y, int d, Color ring) {
        Ellipse2D circle = new Ellipse2D.Double(x, y, d, d);
        g.setColor(Ui.mix(ring, Ui.BG, 0.7));
        g.fill(circle);
        Sprites sprites = app.sprites(characterId);
        if (sprites != null) {
            Graphics2D c = (Graphics2D) g.create();
            c.clip(circle);
            c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            int s = d * 64 / 34;
            c.drawImage(sprites.frame("front_idle", 0, true), x + d / 2 - s / 2, y - s * 7 / 64, s, s, null);
            c.dispose();
        } else {
            GameData.Character ch = app.data.character(characterId);
            String t = ch == null ? "?" : ch.name().substring(0, 1);
            g.setFont(Ui.font(Font.BOLD, d / 2));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(Ui.TEXT);
            g.drawString(t, x + (d - fm.stringWidth(t)) / 2, y + (d - fm.getHeight()) / 2 + fm.getAscent());
        }
        g.setStroke(new java.awt.BasicStroke(2f));
        g.setColor(ring);
        g.draw(circle);
        g.setStroke(new java.awt.BasicStroke(1f));
    }

    // 캐릭터마다 테마 색(일러스트 뒤 빛, 얼굴 테두리).
    static Color characterColor(String id) {
        return switch (id) {
            case "nova" -> new Color(235, 80, 125);
            case "ryuheon" -> new Color(80, 205, 200);
            case "oscar_crucia" -> new Color(240, 190, 90);
            case "persephone" -> new Color(210, 60, 85);
            case "nazar" -> new Color(150, 115, 235);
            default -> Ui.GOLD;
        };
    }

    // ===== 2번 탭: 캐릭터 · 빠른 매칭 =====

    private JPanel buildMatchTab() {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        Ui.framed(p, 12);
        p.add(Ui.heading("캐릭터 선택"), BorderLayout.NORTH);

        // 가운데: ◀ 캐릭터 ▶
        JPanel center = new JPanel(new BorderLayout(6, 0));
        center.setOpaque(false);
        prevCharacter.addActionListener(e -> showCharacter(characterIndex - 1));
        nextCharacter.addActionListener(e -> showCharacter(characterIndex + 1));
        center.add(arrow(prevCharacter), BorderLayout.WEST);
        center.add(illustration, BorderLayout.CENTER);
        center.add(arrow(nextCharacter), BorderLayout.EAST);
        p.add(center, BorderLayout.CENTER);

        // 아래: 이름·능력치·기술, 매칭 버튼
        JPanel south = new JPanel();
        south.setOpaque(false);
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        south.add(characterInfo);
        south.add(Box.createVerticalStrut(12));
        south.add(queueButton);
        south.add(Box.createVerticalStrut(6));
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
        b.setMargin(new Insets(0, 0, 0, 0));
        b.setPreferredSize(new Dimension(36, 56));
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        p.add(b);
        return p;
    }

    // 캐릭터 보기: 일러스트(assets/<art>/illust.png)가 있으면 그것, 없으면 정면 대기 동작을 크게 키워 받침대 위에.
    private JComponent illustrationView() {
        JComponent v = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                int w = getWidth();
                int h = getHeight();
                GameData.Character ch = characters.get(characterIndex);
                BufferedImage art = app.image(ch.art() + "/illust.png");
                if (art != null) {
                    Ui.drawImage(g, art, 0, 0, w, h, false);
                    g.dispose();
                    return;
                }
                // 뒤쪽 빛 + 받침대
                Color theme = characterColor(ch.id());
                g.setPaint(new RadialGradientPaint(w / 2f, h * 0.55f, Math.max(w, h) * 0.55f,
                        new float[]{0f, 1f}, new Color[]{Ui.alpha(theme, 70), Ui.alpha(Ui.PANEL, 0)}));
                g.fillRect(0, 0, w, h);
                if (queued) { // 매칭 중: 받침대에서 퍼지는 고리(레이더)
                    long t = System.currentTimeMillis();
                    for (int k = 0; k < 3; k++) {
                        double p = ((t / 1600.0) + k / 3.0) % 1.0;
                        double rr = 40 + p * Math.min(w, h) * 0.55;
                        g.setColor(Ui.alpha(Ui.GOLD, (int) (150 * (1 - p))));
                        g.setStroke(new java.awt.BasicStroke(2f));
                        g.draw(new Ellipse2D.Double(w / 2.0 - rr, h - 26 - rr * 0.35, rr * 2, rr * 0.7));
                    }
                    g.setStroke(new java.awt.BasicStroke(1f));
                }
                Sprites sprites = app.sprites(ch.id());
                int scale = Math.max(2, Math.min(5, Math.min(w / 64, (h - 20) / 64)));
                int size = Sprites.CELL * scale;
                int feetY = h - 26;
                g.setColor(new Color(0, 0, 0, 90));
                g.fill(new Ellipse2D.Double(w / 2.0 - size * 0.34, feetY - 10, size * 0.68, 22));
                g.setColor(Ui.alpha(theme, 150));
                g.draw(new Ellipse2D.Double(w / 2.0 - size * 0.4, feetY - 12, size * 0.8, 26));
                if (sprites == null) {
                    Ui.drawPlaceholder(g, w / 2 - 80, h / 2 - 90, 160, 180, Ui.LINE, ch.name());
                } else {
                    BufferedImage frame = sprites.frame("front_idle", System.currentTimeMillis(), true);
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                            RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g.drawImage(frame, w / 2 - size / 2, feetY - Sprites.FOOT_Y * scale, size, size, null);
                }
                g.dispose();
            }
        };
        v.setPreferredSize(new Dimension(260, 260));
        // 일러스트를 눌러도 이전·다음 캐릭터
        v.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (prevCharacter.isEnabled()) {
                    showCharacter(characterIndex + (e.getX() < v.getWidth() / 2 ? -1 : 1));
                }
            }
        });
        // 대기 동작 재생: 보일 때만 돈다.
        Timer anim = new Timer(80, e -> v.repaint());
        v.addHierarchyListener(e -> {
            if (v.isShowing()) {
                anim.start();
            } else {
                anim.stop();
            }
        });
        return v;
    }

    // 캐릭터 정보: 쪽 점, 이름·유형, 능력치 막대(체력·이동 속도, 5종 중 최댓값 기준), 기본 공격·궁극기.
    private JComponent characterInfoView() {
        JComponent c = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                int w = getWidth();
                int n = characters.size();
                GameData.Character ch = characters.get(characterIndex);
                for (int i = 0; i < n; i++) { // 캐릭터 얼굴 줄: 눌러서 바로 고른다
                    int px = stripX(w, n) + i * (STRIP_D + STRIP_GAP);
                    boolean sel = i == characterIndex;
                    if (!sel) {
                        g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.55f));
                    }
                    portrait(g, characters.get(i).id(), px, 2, STRIP_D,
                            sel ? Ui.GOLD : Ui.mix(characterColor(characters.get(i).id()), Ui.BG, 0.3));
                    g.setComposite(java.awt.AlphaComposite.SrcOver);
                }
                g.translate(0, STRIP_H); // 아래 내용은 얼굴 줄 밑으로
                g.setFont(Ui.font(Font.BOLD, 24));
                FontMetrics fm = g.getFontMetrics();
                int nameW = fm.stringWidth(ch.name());
                int chipW = Ui.chipWidth(g, ch.description(), 11);
                int nx = (w - nameW - 8 - chipW) / 2;
                g.setColor(Ui.TEXT);
                g.drawString(ch.name(), nx, 16 + fm.getAscent());
                Ui.paintChip(g, ch.description(), nx + nameW + 8, 24, Ui.GOLD, 11);

                int maxHp = characters.stream().mapToInt(GameData.Character::maxHp).max().orElse(1);
                double maxSpeed = characters.stream().mapToDouble(GameData.Character::moveSpeed).max().orElse(1);
                int bx = Math.max(10, w / 2 - 140);
                int bw = Math.min(w - 20, 280);
                statBar(g, "체력", String.valueOf(ch.maxHp()), ch.maxHp() / (double) maxHp, bx, 56, bw, Ui.GOOD);
                statBar(g, "이동", String.valueOf((int) ch.moveSpeed()), ch.moveSpeed() / maxSpeed, bx, 76, bw, Ui.ACCENT);

                GameData.Skill basic = app.data.skill(ch.basicAttackId());
                GameData.Skill ult = app.data.skill(ch.ultimateId());
                skillLine(g, "기본", basic.name() + "  ·  " + CardArt.trim(basic.cooldownMs() / 1000.0) + "초마다 자동",
                        bx, 108, Ui.MUTED);
                skillLine(g, "궁극기", ult.name(), bx, 130, Ui.GOLD);
                g.dispose();
            }
        };
        c.setPreferredSize(new Dimension(300, 140 + STRIP_H));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 140 + STRIP_H));
        c.setAlignmentX(CENTER_ALIGNMENT);
        c.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        c.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int n = characters.size();
                int rel = e.getX() - stripX(c.getWidth(), n);
                if (e.getY() < STRIP_H && rel >= 0 && prevCharacter.isEnabled()) {
                    int i = rel / (STRIP_D + STRIP_GAP);
                    if (i < n && rel % (STRIP_D + STRIP_GAP) < STRIP_D) {
                        showCharacter(i);
                    }
                }
            }
        });
        return c;
    }

    private static final int STRIP_D = 34;
    private static final int STRIP_GAP = 10;
    private static final int STRIP_H = 44;

    private static int stripX(int w, int n) {
        return (w - (n * STRIP_D + (n - 1) * STRIP_GAP)) / 2;
    }

    private static void statBar(Graphics2D g, String label, String value, double ratio, int x, int y, int w,
                                Color color) {
        g.setFont(Ui.font(Font.BOLD, 12));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Ui.MUTED);
        g.drawString(label, x, y + fm.getAscent() - 2);
        int barX = x + 40;
        int barW = w - 40 - 34;
        g.setColor(Ui.PANEL_DEEP);
        g.fillRect(barX, y, barW, 10);
        g.setColor(color);
        g.fillRect(barX, y, (int) (barW * Math.max(0, Math.min(1, ratio))), 10);
        g.setColor(Ui.alpha(Color.WHITE, 60));
        g.drawLine(barX, y, barX + (int) (barW * ratio) - 1, y);
        g.setColor(Ui.TEXT);
        g.drawString(value, barX + barW + 8, y + fm.getAscent() - 2);
    }

    private static void skillLine(Graphics2D g, String label, String text, int x, int y, Color color) {
        Ui.paintChip(g, label, x, y - 13, color, 11);
        g.setFont(Ui.font(Font.PLAIN, 13));
        g.setColor(Ui.TEXT);
        g.drawString(text, x + Ui.chipWidth(g, label, 11) + 8, y + 1);
    }

    private void showCharacter(int index) {
        int n = characters.size();
        characterIndex = (index % n + n) % n;
        app.settings.put("character", characters.get(characterIndex).id());
        characterInfo.repaint();
        illustration.repaint();
        profile.repaint();
    }

    void onQueue(boolean queued) {
        this.queued = queued;
        queueButton.setText(queued ? "매칭 취소" : "빠른 매칭 시작");
        Ui.styled(queueButton, queued ? Ui.Style.DANGER : Ui.Style.PRIMARY, 18);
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
        String dots = ".".repeat((int) (System.currentTimeMillis() / 500 % 3) + 1);
        queueStatus.setText(String.format("상대를 찾는 중%-3s  %02d:%02d", dots, sec / 60, sec % 60));
        queueStatus.setForeground(Ui.GOLD);
    }

    // ===== 3번 탭: 방 목록 · 생성 · 입장 =====

    private JPanel buildRoomTab() {
        roomPanel.setOpaque(false);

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

        roomPanel.add(listView, "list");
        roomPanel.add(inside, "inside");
        return roomPanel;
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
        Sprites sprites = ch == null ? null : app.sprites(ch.id());
        if (sprites != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(sprites.frame("front_idle", 0, true), x + (w - 80) / 2, y + 4, 80, 80, null);
        }
        g.setFont(Ui.font(Font.BOLD, 15));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(m.nickname().equals(app.nickname) ? Ui.GOLD : Ui.TEXT);
        g.drawString(m.nickname(), x + (w - fm.stringWidth(m.nickname())) / 2, y + 100);
        String sub = (host ? "방장 · " : "") + (ch != null ? ch.name() : "");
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
        String name = Ui.prompt(this, "방 만들기", "방 이름을 정하세요. (20자까지, 비우면 기본 이름)", app.nickname + "의 방");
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
        roomCount.setText("방 " + rooms.size() + "개");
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
            if (wasInRoom && leaveRequested) {
                info("방에서 나왔습니다.");
            }
            leaveRequested = false;
        } else {
            roomCards.show(roomPanel, "inside");
            roomTitle.setText("#" + state.id() + "  " + state.name());
            for (Net.RoomMember m : state.members()) {
                if (m.nickname().equals(app.nickname)) {
                    readyButton.setSelected(m.ready());
                    readyButton.setText(m.ready() ? "준비 취소" : "준비");
                }
            }
            members.repaint();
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
        Ui.styled(queueButton, Ui.Style.PRIMARY, 18);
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
