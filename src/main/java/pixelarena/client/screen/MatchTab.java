package pixelarena.client.screen;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 2번 탭: 캐릭터 선택 + 빠른 매칭
// - 일러스트 · 얼굴 줄 · 능력치
final class MatchTab extends JPanel {
    private final ClientMain app;
    private final Supplier<Loadout> readyLoadout; // 매칭에 들고 갈 설정. 문제가 있으면 오류를 보여 주고 null
    private final Runnable onCharacterChanged;    // 캐릭터를 바꾸면(위쪽 바 프로필 다시 그리기)
    private final List<GameData.Character> characters;
    private int characterIndex;
    private final JComponent illustration = illustrationView();
    private final JButton prevCharacter = Ui.button("◀");
    private final JButton nextCharacter = Ui.button("▶");
    private final JComponent characterInfo = characterInfoView();
    private final JButton queueButton = Ui.bigButton("빠른 매칭 시작");
    private final JLabel queueStatus = Ui.title(" ", 14);
    private final Timer queueTimer = new Timer(500, e -> updateQueueStatus());
    private long queuedAt;
    private boolean queued;
    private boolean locked; // 매칭 대기·방 안: 캐릭터를 바꿀 수 없다

    MatchTab(ClientMain app, Supplier<Loadout> readyLoadout, Runnable onCharacterChanged) {
        super(new BorderLayout(0, 8));
        this.app = app;
        this.readyLoadout = readyLoadout;
        this.onCharacterChanged = onCharacterChanged;
        this.characters = app.data.characters();
        Ui.framed(this, 12);
        add(Ui.heading("캐릭터 선택"), BorderLayout.NORTH);

        // 가운데: ◀ 캐릭터 ▶
        JPanel center = new JPanel(new BorderLayout(6, 0));
        center.setOpaque(false);
        prevCharacter.addActionListener(e -> showCharacter(characterIndex - 1));
        nextCharacter.addActionListener(e -> showCharacter(characterIndex + 1));
        center.add(arrow(prevCharacter), BorderLayout.WEST);
        center.add(illustration, BorderLayout.CENTER);
        center.add(arrow(nextCharacter), BorderLayout.EAST);
        add(center, BorderLayout.CENTER);

        // 아래: 이름·능력치·기술, 매칭 버튼
        JPanel south = new JPanel();
        south.setOpaque(false);
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        south.add(characterInfo);
        south.add(Box.createVerticalStrut(12));
        south.add(queueButton);
        south.add(Box.createVerticalStrut(6));
        south.add(queueStatus);
        add(south, BorderLayout.SOUTH);

        queueButton.addActionListener(e -> {
            if (queued) {
                app.send(new Net.QueueLeave());
                return;
            }
            Loadout l = readyLoadout.get();
            if (l != null) {
                app.send(new Net.QueueJoin(l));
            }
        });

        int savedCharacter = 0;
        for (int i = 0; i < characters.size(); i++) {
            if (characters.get(i).id().equals(app.settings.get("character", ""))) {
                savedCharacter = i;
            }
        }
        showCharacter(savedCharacter);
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

    // 캐릭터 보기: 일러스트(assets/<art>/illust.png).
    private JComponent illustrationView() {
        JComponent v = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                int w = getWidth();
                int h = getHeight();
                GameData.Character ch = characters.get(characterIndex);
                BufferedImage art = app.assets.image(ch.art() + "/illust.png");
                if (art != null) {
                    Ui.drawImage(g, art, 0, 0, w, h, false);
                }
                g.dispose();
            }
        };
        v.setPreferredSize(new Dimension(260, 260));
        // 일러스트를 눌러도 이전·다음 캐릭터
        v.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!locked) {
                    showCharacter(characterIndex + (e.getX() < v.getWidth() / 2 ? -1 : 1));
                }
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
                    Graphics2D face = Ui.layer(g, sel ? 1 : 0.55); // 고르지 않은 얼굴은 흐리게
                    portrait(face, app, characters.get(i).id(), px, 2, STRIP_D,
                            sel ? Ui.GOLD : Ui.mix(app.assets.characterColor(characters.get(i).id()), Ui.BG, 0.3));
                    face.dispose();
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
        c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        c.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int n = characters.size();
                int rel = e.getX() - stripX(c.getWidth(), n);
                if (e.getY() < STRIP_H && rel >= 0 && !locked) {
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
        g.fillRect(barX, y, (int) (barW * Ui.clamp01(ratio)), 10);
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
        onCharacterChanged.run();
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
    }

    boolean queued() {
        return queued;
    }

    // 지금 고른 캐릭터.
    GameData.Character character() {
        return characters.get(characterIndex);
    }

    // 매칭 대기·방 안에서는 캐릭터를 바꿀 수 없다.
    void setLocked(boolean locked) {
        this.locked = locked;
        prevCharacter.setEnabled(!locked);
        nextCharacter.setEnabled(!locked);
    }

    // 캐릭터 얼굴을 원 안에(테두리 = ring). 위쪽 바 프로필도 쓴다.
    static void portrait(Graphics2D g, ClientMain app, String characterId, int x, int y, int d, Color ring) {
        Ui.portrait(g, app.assets.sprites(characterId), x, y, d, Ui.mix(ring, Ui.BG, 0.7), ring, 2f);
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
}
