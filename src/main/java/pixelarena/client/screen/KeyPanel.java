package pixelarena.client.screen;

import java.awt.Color;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import pixelarena.client.ClientMain;
import pixelarena.client.Keys;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game.Action;

// 키 설정 창(메인 화면 위쪽 바의 '키 설정' 버튼으로 연다)
final class KeyPanel extends JPanel {
    private final ClientMain app;
    private final Runnable onChange;
    private final Map<Action, JLabel> keyLabels = new EnumMap<>(Action.class);
    private final List<JComponent> editors = new ArrayList<>();
    private final JLabel status = Ui.muted(" ");
    private final JLabel lockNote = Ui.muted(" ");
    private KeyEventDispatcher capture;
    private JDialog dialog;

    KeyPanel(ClientMain app, Runnable onChange) {
        this.app = app;
        this.onChange = onChange;
        setBackground(Ui.BG);
        setLayout(new GridBagLayout());
        Ui.pad(this, 16);
        GridBagConstraints k = new GridBagConstraints();
        k.insets = new Insets(3, 4, 3, 4);
        k.anchor = GridBagConstraints.WEST;
        k.fill = GridBagConstraints.HORIZONTAL;
        k.gridy = 0;
        for (Action a : Action.values()) {
            if (a == Action.MOVE_UP || a == Action.SKILL_1) { // 묶음 제목
                k.gridx = 0;
                k.gridwidth = 3;
                k.insets = new Insets(a == Action.MOVE_UP ? 0 : 12, 0, 4, 4);
                add(Ui.heading(a == Action.MOVE_UP ? "이동" : "기술"), k);
                k.insets = new Insets(3, 4, 3, 4);
                k.gridy++;
            }
            JLabel key = keyCap();
            keyLabels.put(a, key);
            JButton change = Ui.button("변경");
            change.setFont(Ui.font(Font.BOLD, 13));
            change.addActionListener(e -> beginCapture(a));
            editors.add(change);
            k.gridx = 0;
            k.gridwidth = 1;
            k.weightx = 0;
            JLabel name = Ui.text(a.label);
            name.setFont(Ui.font(Font.BOLD, 14));
            name.setPreferredSize(new Dimension(64, 30));
            add(name, k);
            k.gridx = 1;
            k.weightx = 1;
            add(key, k);
            k.gridx = 2;
            k.weightx = 0;
            add(change, k);
            k.gridy++;
        }
        k.insets = new Insets(10, 4, 3, 4);
        JButton reset = Ui.button("기본값 복원");
        reset.addActionListener(e -> {
            cancelCapture();
            app.keys.reset();
            app.saveKeys();
            refresh();
        });
        editors.add(reset);
        k.gridx = 0;
        k.gridwidth = 3;
        add(reset, k);
        k.gridy++;
        add(Ui.muted("기본 공격은 쿨타임마다 자동으로 발사됩니다."), k);
        k.gridy++;
        add(status, k);
        k.gridy++;
        add(lockNote, k);
        refresh();
    }

    // 키 이름을 키캡 모양으로(글자색 = 테두리색: 충돌은 빨강, 입력 대기는 파랑).
    private static JLabel keyCap() {
        JLabel l = new JLabel(" ") {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                g.setFont(getFont());
                FontMetrics fm = g.getFontMetrics();
                String t = getText();
                int w = Math.min(getWidth() - 2, Math.max(44, fm.stringWidth(t) + 22));
                int h = getHeight() - 4;
                g.setColor(Ui.black(120));
                g.fill(Ui.chamfer(0, 4, w, h - 1, 4));
                g.setColor(new Color(36, 40, 58));
                g.fill(Ui.chamfer(0, 1, w, h - 2, 4));
                g.setColor(Ui.mix(getForeground(), Ui.BG, 0.35));
                g.draw(Ui.chamfer(0, 1, w - 1, h - 3, 4));
                g.setColor(Ui.white(30));
                g.drawLine(5, 3, w - 6, 3);
                g.setColor(getForeground());
                g.drawString(t, (w - fm.stringWidth(t)) / 2, 1 + (h - 2 - fm.getHeight()) / 2 + fm.getAscent());
                g.dispose();
            }
        };
        l.setFont(Ui.font(Font.BOLD, 14));
        l.setPreferredSize(new Dimension(190, 32));
        return l;
    }

    void open(JComponent near) {
        if (dialog == null) {
            Window owner = SwingUtilities.getWindowAncestor(near);
            dialog = new JDialog(owner, "키 설정", Dialog.ModalityType.MODELESS);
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

    // 매칭 대기·방에 있는 동안은 바꿀 수 없다.
    void setLocked(boolean locked) {
        cancelCapture();
        editors.forEach(e -> e.setEnabled(!locked));
        lockNote.setForeground(Ui.WARN);
        lockNote.setText(locked ? "매칭 대기 또는 방에 있는 동안에는 바꿀 수 없습니다." : " ");
    }

    private void refresh() {
        Set<Action> conflicts = app.keys.conflicts();
        for (Action a : Action.values()) {
            JLabel l = keyLabels.get(a);
            l.setText(app.keys.label(a));
            l.setForeground(conflicts.contains(a) ? Ui.WARN : Ui.TEXT);
        }
        status.setForeground(conflicts.isEmpty() ? Ui.MUTED : Ui.WARN);
        status.setText(conflicts.isEmpty() ? "키 충돌 없음" : "같은 키를 쓰는 행동이 있습니다 (빨간색).");
        onChange.run();
    }

    private void beginCapture(Action a) {
        cancelCapture();
        keyLabels.get(a).setText("키를 누르세요 (Esc: 취소)");
        keyLabels.get(a).setForeground(Ui.ACCENT);
        capture = e -> {
            if (e.getID() == KeyEvent.KEY_PRESSED) {
                if (e.getKeyCode() != KeyEvent.VK_ESCAPE) {
                    app.keys.set(a, Keys.Key.from(e));
                    app.saveKeys();
                }
                cancelCapture();
            }
            return true; // 지정 중에는 다른 컴포넌트로 키를 넘기지 않는다
        };
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(capture);
    }

    void cancelCapture() {
        if (capture != null) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(capture);
            capture = null;
        }
        refresh();
    }
}
