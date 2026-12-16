package arena.client.screen;

import arena.client.App;
import arena.client.Keys;
import arena.client.ui.Assets;
import arena.client.ui.Screen;
import arena.common.Game.Action;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

// 키 설정 창(로비 위쪽 '키 설정' 버튼, 따로 뜨는 창)
// - 이동 4줄 · 기술 4줄: 이름 + 키캡 + '변경'(누른 뒤 다음 키, Esc = 취소)
// - 겹치는 키는 빨강, 매칭·방 안에서는 못 바꿈
public final class KeyPanel extends JPanel {
    private static final Action[] ORDER = {Action.UP, Action.LEFT, Action.DOWN, Action.RIGHT,
            Action.CARD_1, Action.CARD_2, Action.CARD_3, Action.ULTIMATE};
    private static final String[] LABELS = {"위", "왼쪽", "아래", "오른쪽", "스킬 1", "스킬 2", "스킬 3", "궁극기"};

    private final App app;
    private final Keys keys;
    private final Map<Action, JLabel> caps = new EnumMap<>(Action.class);
    private final List<JButton> buttons = new ArrayList<>(); // 잠글 때 함께 끔
    private final JLabel status = label(" ", false, 12, Assets.color("muted"));
    private final JLabel lockNote = label(" ", false, 12, Assets.color("warn"));
    private Action waiting;
    private JDialog dialog;

    public KeyPanel(App app) {
        this.app = app;
        this.keys = app.keys();
        setBackground(Assets.color("bg"));
        setLayout(new GridBagLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        GridBagConstraints k = new GridBagConstraints(); // 줄마다 gridy 를 하나씩 늘려 위에서 아래로 쌓음
        k.anchor = GridBagConstraints.WEST;
        k.fill = GridBagConstraints.HORIZONTAL;
        k.gridy = 0;
        for (int i = 0; i < ORDER.length; i++) {
            if (i == 0) addWide(heading("이동"), k, new Insets(0, 0, 4, 4));
            if (i == 4) addWide(heading("기술"), k, new Insets(12, 0, 4, 4));
            addKeyRow(i, k);
        }
        JButton reset = button("기본값 복원", 14);
        reset.addActionListener(e -> {
            cancelCapture();
            keys.reset();
            refresh();
        });
        Insets below = new Insets(10, 4, 3, 4);
        addWide(reset, k, below);
        addWide(label("기본 공격은 쿨타임마다 자동으로 발사됩니다.", false, 12, Assets.color("muted")), k, below);
        addWide(status, k, below);
        addWide(lockNote, k, below);
        refresh();
    }

    // 세 칸을 다 쓰는 한 줄(제목·버튼·안내)
    private void addWide(JComponent c, GridBagConstraints k, Insets margin) {
        k.gridx = 0;
        k.gridwidth = 3;
        k.weightx = 0;
        k.insets = margin;
        add(c, k);
        k.gridy++;
    }

    // 키 한 줄: 행동 이름 | 키캡 | 변경
    private void addKeyRow(int i, GridBagConstraints k) {
        Action a = ORDER[i];
        k.gridwidth = 1;
        k.insets = new Insets(3, 4, 3, 4);
        JLabel name = label(LABELS[i], true, 14, Assets.TEXT);
        name.setPreferredSize(new Dimension(64, 30));
        k.gridx = 0;
        k.weightx = 0;
        add(name, k);
        JLabel cap = keyCap();
        caps.put(a, cap);
        k.gridx = 1;
        k.weightx = 1;
        add(cap, k);
        JButton change = button("변경", 13);
        change.addActionListener(e -> beginCapture(a));
        k.gridx = 2;
        k.weightx = 0;
        add(change, k);
        k.gridy++;
    }

    public void open(JComponent near) {
        if (dialog == null) {
            dialog = new JDialog(SwingUtilities.getWindowAncestor(near), "키 설정", Dialog.ModalityType.MODELESS);
            dialog.setContentPane(this);
            dialog.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    cancelCapture();
                }
            });
            dialog.pack();
            dialog.setResizable(false);
        }
        refresh();
        dialog.setLocationRelativeTo(near.getTopLevelAncestor());
        dialog.setVisible(true);
        dialog.toFront();
    }

    // 키 이름·충돌·잠금 다시 표시
    public void refresh() {
        boolean locked = app.busy();
        if (locked && waiting != null) cancelCapture();
        buttons.forEach(b -> b.setEnabled(!locked));
        lockNote.setText(locked ? "매칭 대기 또는 방에 있는 동안에는 바꿀 수 없습니다." : " ");
        for (Action a : ORDER) {
            if (a == waiting) continue; // "키를 누르세요" 그대로
            JLabel cap = caps.get(a);
            cap.setText(keys.keyName(a));
            cap.setForeground(keys.duplicated(a) ? Assets.color("warn") : Assets.TEXT);
        }
        boolean clash = keys.anyDuplicated();
        status.setForeground(clash ? Assets.color("warn") : Assets.color("muted"));
        status.setText(clash ? "같은 키를 쓰는 행동이 있습니다 (빨간색)." : "키 충돌 없음");
        repaint();
    }

    private void beginCapture(Action a) {
        cancelCapture();
        waiting = a;
        caps.get(a).setText("키를 누르세요 (Esc: 취소)");
        caps.get(a).setForeground(Assets.color("accent"));
        keys.captureNextKey(key -> SwingUtilities.invokeLater(() -> {
            if (waiting != a) return;
            if (key != Keys.ESC) keys.bind(a, key);
            waiting = null;
            refresh();
        }));
    }

    private void cancelCapture() {
        keys.captureNextKey(null);
        waiting = null;
        refresh();
    }

    // ===== 위젯 =====

    private static JLabel label(String s, boolean bold, int size, Color color) {
        JLabel l = new JLabel(s);
        l.setFont(Assets.font(size, bold));
        l.setForeground(color);
        return l;
    }

    // 금색 글자 + 마름모
    private static JLabel heading(String s) {
        JLabel l = new JLabel(s) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = smooth(g0);
                int cy = getHeight() / 2;
                g.setColor(Assets.GOLD);
                g.fill(new Polygon(new int[]{0, 4, 8, 4}, new int[]{cy, cy - 4, cy, cy + 4}, 4));
                g.dispose();
                super.paintComponent(g0);
            }
        };
        l.setFont(Assets.font(15, true));
        l.setForeground(Assets.GOLD);
        l.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 0));
        return l;
    }

    // 키캡: 그림자 + 바탕 + 글자색 테두리 + 위쪽 반사광
    private static JLabel keyCap() {
        JLabel l = new JLabel(" ") {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = smooth(g0);
                g.setFont(getFont());
                FontMetrics fm = g.getFontMetrics();
                String t = getText();
                int w = Math.min(getWidth() - 2, Math.max(44, fm.stringWidth(t) + 22));
                int h = getHeight() - 4;
                Color fg = getForeground();
                g.setColor(Assets.color("black", 120 / 255.0));
                g.fill(Screen.chamfer(0, 4, w, h - 1, 4));
                g.setColor(Assets.color("key_row"));
                g.fill(Screen.chamfer(0, 1, w, h - 2, 4));
                g.setColor(Screen.mix(fg, Assets.color("bg"), 0.35));
                g.draw(Screen.chamfer(0, 1, w - 1, h - 3, 4));
                g.setColor(Assets.color("white", 30 / 255.0));
                g.drawLine(5, 3, w - 6, 3);
                g.setColor(fg);
                g.drawString(t, (w - fm.stringWidth(t)) / 2, 1 + (h - 2 - fm.getHeight()) / 2 + fm.getAscent());
                g.dispose();
            }
        };
        l.setFont(Assets.font(14, true));
        l.setPreferredSize(new Dimension(190, 32));
        return l;
    }

    // 게임 버튼: 아래 턱(3px) + 깎은 모서리, 누르면 2px 내려감, 올리면 밝게, 꺼지면 흐리게
    private JButton button(String s, int size) {
        JButton b = new JButton(s) {
            @Override
            public Dimension getPreferredSize() {
                FontMetrics fm = getFontMetrics(getFont());
                return new Dimension(fm.stringWidth(getText()) + 36, Math.max(fm.getHeight() + 18, 34));
            }

            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = smooth(g0);
                var m = getModel();
                int w = getWidth();
                int h = getHeight();
                int sink = m.isArmed() && m.isPressed() ? 2 : 0;
                Color face = Assets.color(sink > 0 ? "button_on" : "button");
                Color text = Assets.TEXT;
                if (m.isRollover() && isEnabled() && sink == 0) face = Screen.mix(face, Color.WHITE, 0.12);
                if (!isEnabled()) {
                    face = Screen.mix(face, Assets.color("panel"), 0.6);
                    text = Screen.mix(text, Assets.color("panel"), 0.55);
                }
                g.setColor(Assets.color("button_edge"));
                g.fill(Screen.chamfer(0, sink + 3, w, h - sink - 3, 5));
                g.fill(Screen.chamfer(0, sink, w, h - sink - 3, 5));
                g.setColor(face);
                g.fill(Screen.chamfer(1, sink + 1, w - 2, h - sink - 5, 4));
                g.setColor(Assets.color("white", 34 / 255.0));
                g.fillRect(5, sink + 2, w - 10, 1);
                g.setFont(getFont());
                g.setColor(text);
                FontMetrics fm = g.getFontMetrics();
                g.drawString(getText(), (w - fm.stringWidth(getText())) / 2, sink + (h - 3 - fm.getHeight()) / 2 + fm.getAscent());
                g.dispose();
            }
        };
        b.setFont(Assets.font(size, true));
        b.setFocusable(false);
        b.setRolloverEnabled(true);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setOpaque(false);
        b.addActionListener(e -> Assets.play("click"));
        buttons.add(b);
        return b;
    }

    private static Graphics2D smooth(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setStroke(new BasicStroke(1f));
        return g;
    }
}
