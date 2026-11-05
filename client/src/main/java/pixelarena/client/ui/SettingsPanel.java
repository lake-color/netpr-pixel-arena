package pixelarena.client.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import pixelarena.client.input.InputProfile;
import pixelarena.client.input.KeyBinding;
import pixelarena.client.input.KeyMappings;
import pixelarena.shared.model.InputAction;

/**
 * 키 설정 화면(명세 3.3). 로컬 P1 / 로컬 P2 / 멀티 프로필을 탭으로 분리한다.
 * '변경'을 누른 뒤 아무 키나 누르면 지정되며, 충돌은 빨간색으로 표시한다.
 */
final class SettingsPanel extends JPanel {
    private final KeyMappings mappings;
    private final Map<InputProfile, Map<InputAction, JLabel>> keyLabels = new EnumMap<>(InputProfile.class);
    private final JLabel conflictSummary = Ui.muted(" ");
    private final JTabbedPane tabs = new JTabbedPane();

    private KeyEventDispatcher captureDispatcher;
    private InputProfile captureProfile;
    private InputAction captureAction;

    SettingsPanel(KeyMappings mappings, Runnable onBack) {
        this.mappings = mappings;
        setBackground(Ui.BG);
        setLayout(new BorderLayout(0, 10));
        Ui.pad(this, 20);

        add(Ui.title("키 설정", 26), BorderLayout.NORTH);

        for (InputProfile profile : InputProfile.values()) {
            tabs.addTab(profile.label(), buildTab(profile));
        }
        add(tabs, BorderLayout.CENTER);

        JButton resetTab = Ui.button("이 탭 기본값 복원");
        JButton resetAll = Ui.button("전체 기본값 복원");
        JButton back = Ui.button("돌아가기");
        resetTab.addActionListener(e -> {
            cancelCapture();
            mappings.reset(InputProfile.values()[tabs.getSelectedIndex()]);
            refresh();
        });
        resetAll.addActionListener(e -> {
            cancelCapture();
            mappings.resetAll();
            refresh();
        });
        back.addActionListener(e -> {
            cancelCapture();
            if (!mappings.conflicts().isEmpty()) {
                int answer = JOptionPane.showConfirmDialog(this,
                        "키 충돌이 남아 있습니다. 그래도 나갈까요?", "키 충돌", JOptionPane.YES_NO_OPTION);
                if (answer != JOptionPane.YES_OPTION) {
                    return;
                }
            }
            onBack.run();
        });

        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.setOpaque(false);
        buttons.add(resetTab);
        buttons.add(resetAll);
        buttons.add(back);
        JPanel notes = new JPanel(new BorderLayout());
        notes.setOpaque(false);
        notes.add(conflictSummary, BorderLayout.NORTH);
        notes.add(Ui.muted("※ 설정은 프로그램 실행 중에만 유지됩니다 (영구 저장 여부 미결정 · 임시)."),
                BorderLayout.SOUTH);
        south.add(notes, BorderLayout.CENTER);
        south.add(buttons, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);

        refresh();
    }

    private JPanel buildTab(InputProfile profile) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(Ui.PANEL);
        Ui.pad(panel, 12);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 8, 4, 8);
        c.anchor = GridBagConstraints.WEST;
        Map<InputAction, JLabel> labels = new EnumMap<>(InputAction.class);

        int row = 0;
        for (InputAction action : InputAction.values()) {
            JLabel name = Ui.text(action.label());
            JLabel key = Ui.text("");
            key.setPreferredSize(new java.awt.Dimension(220, 22));
            JButton change = Ui.button("변경");
            JButton clear = Ui.button("해제");
            change.addActionListener(e -> beginCapture(profile, action));
            clear.addActionListener(e -> {
                cancelCapture();
                mappings.unbind(profile, action);
                refresh();
            });
            c.gridy = row++;
            c.gridx = 0;
            panel.add(name, c);
            c.gridx = 1;
            panel.add(key, c);
            c.gridx = 2;
            panel.add(change, c);
            c.gridx = 3;
            panel.add(clear, c);
            labels.put(action, key);
        }
        c.gridy = row;
        c.gridx = 0;
        c.gridwidth = 4;
        panel.add(Ui.muted(profile.isLocal()
                ? "로컬 모드는 P1·P2가 같은 키보드를 쓰므로 두 프로필 사이의 충돌도 검사합니다."
                : "멀티 모드는 이 PC에서 조작할 키입니다. 상대 PC와 같은 키를 써도 됩니다."), c);
        c.gridy = row + 1;
        panel.add(Ui.muted("기본 공격 키는 아직 정해지지 않아 기본값이 없습니다. 필요하면 직접 지정하세요."), c);
        keyLabels.put(profile, labels);
        return panel;
    }

    private void beginCapture(InputProfile profile, InputAction action) {
        cancelCapture();
        captureProfile = profile;
        captureAction = action;
        keyLabels.get(profile).get(action).setText("키를 누르세요... (Esc: 취소)");
        keyLabels.get(profile).get(action).setForeground(Ui.ACCENT);
        captureDispatcher = e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED) {
                return true;
            }
            if (e.getKeyCode() != KeyEvent.VK_ESCAPE) {
                mappings.set(captureProfile, captureAction, KeyBinding.from(e));
            }
            cancelCapture();
            refresh();
            return true;
        };
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(captureDispatcher);
    }

    private void cancelCapture() {
        if (captureDispatcher != null) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(captureDispatcher);
            captureDispatcher = null;
            refresh();
        }
    }

    void refresh() {
        Set<KeyMappings.Conflict> conflicts = mappings.conflicts();
        Map<InputProfile, Set<InputAction>> conflicted = new HashMap<>();
        for (KeyMappings.Conflict c : conflicts) {
            conflicted.computeIfAbsent(c.profile(), p -> new java.util.HashSet<>()).add(c.action());
        }
        for (InputProfile profile : InputProfile.values()) {
            for (InputAction action : InputAction.values()) {
                JLabel label = keyLabels.get(profile).get(action);
                label.setText(mappings.get(profile, action).map(KeyBinding::displayName).orElse("(지정 안 됨)"));
                boolean bad = conflicted.getOrDefault(profile, Set.of()).contains(action);
                label.setForeground(bad ? Ui.WARN : Ui.TEXT);
            }
        }
        if (conflicts.isEmpty()) {
            conflictSummary.setText("키 충돌 없음");
            conflictSummary.setForeground(Ui.MUTED);
        } else {
            String detail = conflicts.stream()
                    .map(c -> c.profile().label() + " " + c.action().label() + "(" + c.key().displayName() + ")")
                    .collect(Collectors.joining(", "));
            conflictSummary.setText("<html>키 충돌: " + Ui.escape(detail) + "</html>");
            conflictSummary.setForeground(Ui.WARN);
        }
    }

    /** 화면을 떠날 때 키 캡처가 남지 않도록 정리한다. */
    void onHide() {
        cancelCapture();
    }
}
