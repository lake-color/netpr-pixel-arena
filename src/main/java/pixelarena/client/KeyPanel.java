package pixelarena.client;

import java.awt.Dimension;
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
import pixelarena.common.Game.Action;

// 키 설정 창. 메인 화면 위쪽 바의 '키 설정' 버튼으로 연다.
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
        setBackground(Ui.PANEL);
        setLayout(new GridBagLayout());
        Ui.pad(this, 14);
        GridBagConstraints k = new GridBagConstraints();
        k.insets = new Insets(4, 4, 4, 4);
        k.anchor = GridBagConstraints.WEST;
        k.fill = GridBagConstraints.HORIZONTAL;
        k.gridy = 0;
        for (Action a : Action.values()) {
            JLabel key = Ui.text("");
            key.setPreferredSize(new Dimension(170, 22));
            keyLabels.put(a, key);
            JButton change = Ui.button("변경");
            change.addActionListener(e -> beginCapture(a));
            editors.add(change);
            k.gridx = 0;
            k.gridwidth = 1;
            add(Ui.text(a.label), k);
            k.gridx = 1;
            add(key, k);
            k.gridx = 2;
            add(change, k);
            k.gridy++;
        }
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

    void open(JComponent near) {
        if (dialog == null) {
            Window owner = SwingUtilities.getWindowAncestor(near);
            dialog = new JDialog(owner, "키 설정", java.awt.Dialog.ModalityType.MODELESS);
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
