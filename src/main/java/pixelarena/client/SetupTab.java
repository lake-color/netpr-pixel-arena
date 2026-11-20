package pixelarena.client;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Vector;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;

// 1번 탭: 캐릭터·스킬 카드·키 설정. 여기서 고른 설정으로 매칭/방에 들어가고, 서버가 검증한다.
final class SetupTab extends JPanel {
    private final ClientMain app;
    private final JComboBox<GameData.Character> character;
    private final List<JComboBox<GameData.Card>> cards = new ArrayList<>();
    private final JLabel characterInfo = Ui.muted(" ");
    private final JLabel cardInfo = Ui.muted(" ");
    private final Map<Action, JLabel> keyLabels = new EnumMap<>(Action.class);
    private final List<JComponent> editors = new ArrayList<>();
    private final JLabel keyStatus = Ui.muted(" ");
    private final JLabel lockNote = Ui.muted(" ");
    private KeyEventDispatcher capture;

    SetupTab(ClientMain app) {
        this.app = app;
        GameData data = app.data;
        setOpaque(false);
        setLayout(new GridLayout(1, 2, 16, 0));

        // ----- 왼쪽: 캐릭터 + 카드 -----
        JPanel left = section("캐릭터 · 스킬 카드");
        GridBagConstraints c = grid();
        character = combo(data.characters(), GameData.Character::name);
        row(left, c, "캐릭터", character);
        c.gridy++;
        c.gridx = 0;
        c.gridwidth = 2;
        left.add(characterInfo, c);
        c.gridwidth = 1;
        for (int i = 0; i < 3; i++) {
            JComboBox<GameData.Card> box = combo(data.cards(), GameData.Card::name);
            box.setSelectedIndex(Math.min(i, data.cards().size() - 1)); // 기본으로 앞의 3장
            cards.add(box);
            c.gridy++;
            row(left, c, "스킬 " + (i + 1), box);
            box.addActionListener(e -> refreshInfo());
        }
        c.gridy++;
        c.gridx = 0;
        c.gridwidth = 2;
        left.add(cardInfo, c);
        c.gridy++;
        c.weighty = 1;
        left.add(lockNote, c);
        character.addActionListener(e -> refreshInfo());

        // ----- 오른쪽: 키 설정 -----
        JPanel right = section("키 설정");
        GridBagConstraints k = grid();
        for (Action a : Action.values()) {
            JLabel key = Ui.text("");
            key.setPreferredSize(new Dimension(150, 22));
            keyLabels.put(a, key);
            JButton change = Ui.button("변경");
            change.addActionListener(e -> beginCapture(a));
            editors.add(change);
            k.gridx = 0;
            k.gridwidth = 1;
            right.add(Ui.text(a.label), k);
            k.gridx = 1;
            right.add(key, k);
            k.gridx = 2;
            right.add(change, k);
            k.gridy++;
        }
        JButton reset = Ui.button("기본값 복원");
        reset.addActionListener(e -> {
            cancelCapture();
            app.keys.reset();
            refreshKeys();
        });
        editors.add(reset);
        k.gridx = 0;
        k.gridwidth = 3;
        right.add(reset, k);
        k.gridy++;
        right.add(Ui.muted("기본 공격은 쿨타임마다 자동으로 발사됩니다."), k);
        k.gridy++;
        k.weighty = 1;
        right.add(keyStatus, k);

        add(left);
        add(right);
        refreshInfo();
        refreshKeys();
    }

    // 현재 선택. 검증은 서버가 최종으로 하고, 여기서는 빈 칸이면 null.
    Loadout loadout() {
        GameData.Character ch = (GameData.Character) character.getSelectedItem();
        List<String> ids = new ArrayList<>();
        for (JComboBox<GameData.Card> box : cards) {
            GameData.Card card = (GameData.Card) box.getSelectedItem();
            if (card != null) {
                ids.add(card.id());
            }
        }
        return ch == null ? null : new Loadout(ch.id(), ids);
    }

    Set<Action> keyConflicts() {
        return app.keys.conflicts();
    }

    // 매칭 대기·방에 있는 동안은 들고 들어간 설정이 바뀌지 않게 잠근다.
    void setLocked(boolean locked) {
        cancelCapture();
        character.setEnabled(!locked);
        cards.forEach(b -> b.setEnabled(!locked));
        editors.forEach(e -> e.setEnabled(!locked));
        lockNote.setText(locked ? "매칭 대기 또는 방에 있는 동안에는 바꿀 수 없습니다." : " ");
    }

    private void refreshInfo() {
        GameData data = app.data;
        GameData.Character ch = (GameData.Character) character.getSelectedItem();
        if (ch == null) {
            characterInfo.setText("캐릭터를 선택하세요.");
        } else {
            GameData.Skill basic = data.skill(ch.basicAttackId());
            GameData.Skill ult = data.skill(ch.ultimateId());
            characterInfo.setText("<html>" + Ui.escape(ch.description()) + " · 체력 " + ch.maxHp()
                    + "<br>기본 공격: " + Ui.escape(basic.name()) + " (" + basic.cooldownMs() / 1000.0 + "초마다 자동)"
                    + "<br>궁극기: " + Ui.escape(ult.name()) + " - " + Ui.escape(ult.description()) + "</html>");
        }
        StringBuilder info = new StringBuilder("<html>");
        for (JComboBox<GameData.Card> box : cards) {
            GameData.Card card = (GameData.Card) box.getSelectedItem();
            if (card != null) {
                GameData.Skill s = data.skill(card.skillId());
                info.append(Ui.escape(card.name())).append(": 피해 ").append(s.damage())
                        .append(s.count() > 1 ? " × " + s.count() : "")
                        .append(" · 쿨타임 ").append(s.cooldownMs() / 1000.0).append("초<br>");
            }
        }
        String error = data.validate(loadout());
        if (error != null) {
            info.append("<font color='#ff7864'>").append(Ui.escape(error)).append("</font>");
        }
        cardInfo.setText(info.append("</html>").toString());
    }

    private void refreshKeys() {
        Set<Action> conflicts = app.keys.conflicts();
        for (Action a : Action.values()) {
            JLabel l = keyLabels.get(a);
            l.setText(app.keys.label(a));
            l.setForeground(conflicts.contains(a) ? Ui.WARN : Ui.TEXT);
        }
        keyStatus.setForeground(conflicts.isEmpty() ? Ui.MUTED : Ui.WARN);
        keyStatus.setText(conflicts.isEmpty() ? "키 충돌 없음" : "같은 키를 쓰는 행동이 있습니다 (빨간색).");
    }

    private void beginCapture(Action a) {
        cancelCapture();
        keyLabels.get(a).setText("키를 누르세요 (Esc: 취소)");
        keyLabels.get(a).setForeground(Ui.ACCENT);
        capture = e -> {
            if (e.getID() == KeyEvent.KEY_PRESSED) {
                if (e.getKeyCode() != KeyEvent.VK_ESCAPE) {
                    app.keys.set(a, Keys.Key.from(e));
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
        refreshKeys();
    }

    // ----- 배치 도우미 -----

    private static JPanel section(String title) {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(Ui.PANEL);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Ui.ACCENT.darker()),
                BorderFactory.createEmptyBorder(12, 12, 12, 12)));
        GridBagConstraints c = grid();
        c.gridx = 0;
        c.gridy = 0; // 내용은 1행부터 채우므로 제목은 0행
        c.gridwidth = 3;
        p.add(Ui.title(title, 18), c);
        return p;
    }

    private static GridBagConstraints grid() {
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.NORTHWEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.gridy = 1;
        return c;
    }

    private static void row(JPanel p, GridBagConstraints c, String label, JComponent field) {
        c.gridx = 0;
        c.weightx = 0;
        p.add(Ui.text(label), c);
        c.gridx = 1;
        c.weightx = 1;
        p.add(field, c);
    }

    private <T> JComboBox<T> combo(List<T> items, Function<T, String> name) {
        JComboBox<T> box = new JComboBox<>(new Vector<>(items));
        box.setFocusable(false);
        box.setRenderer(new DefaultListCellRenderer() {
            @Override
            @SuppressWarnings("unchecked")
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                String text = value == null ? "-" : name.apply((T) value);
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        return box;
    }
}
