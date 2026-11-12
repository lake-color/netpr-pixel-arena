package pixelarena.client.ui;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import pixelarena.client.input.KeyBinding;
import pixelarena.client.input.KeyMappings;
import pixelarena.client.net.ClientSeat;
import pixelarena.shared.data.CharacterDefinition;
import pixelarena.shared.data.GameData;
import pixelarena.shared.data.SkillCardDefinition;
import pixelarena.shared.data.SkillDefinition;
import pixelarena.shared.model.AbilitySlot;
import pixelarena.shared.model.InputAction;
import pixelarena.shared.model.LobbySlot;
import pixelarena.shared.protocol.Message;
import pixelarena.shared.rules.GameRules;

/**
 * 한 플레이어의 선택 패널: 캐릭터 1개 + 스킬 카드 3장(슬롯 1·2·3) + 준비.
 * 선택은 서버로 보내고, 서버가 검증·확정한 대기실 상태로 준비 표시를 갱신한다.
 */
final class SelectionPanel extends JPanel {
    private final ClientSeat seat;
    private final GameData data;
    private final JComboBox<CharacterDefinition> character;
    private final List<JComboBox<SkillCardDefinition>> cards = new ArrayList<>();
    private final JLabel characterInfo = Ui.muted(" ");
    private final JLabel cardInfo = Ui.muted(" ");
    private final JLabel status = Ui.muted("서버 응답 대기 중...");
    private final JLabel error = Ui.muted(" ");
    private final JToggleButton ready = new JToggleButton("준비");

    SelectionPanel(ClientSeat seat, GameData data, KeyMappings mappings, String title) {
        this.seat = seat;
        this.data = data;
        setBackground(Ui.PANEL);
        setLayout(new GridBagLayout());
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Ui.ACCENT.darker()),
                BorderFactory.createEmptyBorder(14, 14, 14, 14)));

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.gridx = 0;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;

        c.gridy = 0;
        add(Ui.title(title, 20), c);
        c.gridy = 1;
        add(Ui.muted("조작: " + keySummary(mappings, seat)), c);

        character = combo(data.characters(), CharacterDefinition::name);
        c.gridwidth = 1;
        c.weightx = 0;
        c.gridy = 2;
        c.gridx = 0;
        add(Ui.text("캐릭터"), c);
        c.gridx = 1;
        c.weightx = 1;
        add(character, c);
        c.gridx = 0;
        c.gridy = 3;
        c.gridwidth = 2;
        add(characterInfo, c);

        for (int i = 0; i < GameRules.CARD_SLOTS; i++) {
            JComboBox<SkillCardDefinition> box = combo(data.cards(), SkillCardDefinition::name);
            cards.add(box);
            c.gridwidth = 1;
            c.weightx = 0;
            c.gridy = 4 + i;
            c.gridx = 0;
            add(Ui.text(AbilitySlot.cardSlot(i).label()), c);
            c.gridx = 1;
            c.weightx = 1;
            add(box, c);
            box.addActionListener(e -> onCardsChanged());
        }
        c.gridx = 0;
        c.gridwidth = 2;
        c.gridy = 4 + GameRules.CARD_SLOTS;
        add(cardInfo, c);

        ready.setFont(ready.getFont().deriveFont(16f));
        ready.setFocusable(false);
        ready.setPreferredSize(new Dimension(160, 40));
        c.gridy++;
        c.fill = GridBagConstraints.NONE;
        add(ready, c);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy++;
        add(status, c);
        c.gridy++;
        add(error, c);

        character.addActionListener(e -> onCharacterChanged());
        ready.addActionListener(e -> seat.send(new Message.Ready(ready.isSelected())));
        onCharacterChanged();
        onCardsChanged();
    }

    private static String keySummary(KeyMappings mappings, ClientSeat seat) {
        Function<InputAction, String> key = a -> mappings.get(seat.profile(), a)
                .map(KeyBinding::displayName).orElse("없음");
        return "이동 " + key.apply(InputAction.MOVE_UP) + key.apply(InputAction.MOVE_LEFT)
                + key.apply(InputAction.MOVE_DOWN) + key.apply(InputAction.MOVE_RIGHT)
                + " · 스킬 " + key.apply(InputAction.SKILL_1) + " / " + key.apply(InputAction.SKILL_2)
                + " / " + key.apply(InputAction.SKILL_3) + " · 궁극기 " + key.apply(InputAction.ULTIMATE);
    }

    private <T> JComboBox<T> combo(List<T> items, Function<T, String> label) {
        DefaultComboBoxModel<T> model = new DefaultComboBoxModel<>();
        model.addElement(null);
        items.forEach(model::addElement);
        JComboBox<T> box = new JComboBox<>(model);
        box.setFocusable(false);
        box.setRenderer(new DefaultListCellRenderer() {
            @Override
            @SuppressWarnings("unchecked")
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                String text = value == null ? "— 선택 —" : label.apply((T) value);
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        return box;
    }

    private void onCharacterChanged() {
        CharacterDefinition def = (CharacterDefinition) character.getSelectedItem();
        if (def == null) {
            characterInfo.setText("캐릭터를 선택하세요.");
            return;
        }
        SkillDefinition basic = data.skill(def.basicAttackId());
        SkillDefinition ult = data.skill(def.ultimateId());
        characterInfo.setText("<html>" + Ui.escape(def.description()) + " · 체력 " + def.maxHp()
                + "<br>기본 공격: " + Ui.escape(basic.name()) + " · 궁극기: " + Ui.escape(ult.name())
                + " (" + Ui.escape(ult.description()) + ")</html>");
        seat.send(new Message.SelectCharacter(def.id()));
    }

    private void onCardsChanged() {
        List<String> ids = new ArrayList<>();
        StringBuilder info = new StringBuilder("<html>");
        for (JComboBox<SkillCardDefinition> box : cards) {
            SkillCardDefinition card = (SkillCardDefinition) box.getSelectedItem();
            if (card != null) {
                ids.add(card.id());
                SkillDefinition s = data.skill(card.skillId());
                info.append(Ui.escape(card.name())).append(": 피해 ").append(s.damage())
                        .append(s.count() > 1 ? " × " + s.count() : "")
                        .append(" · 쿨타임 ").append(String.format("%.1f", s.cooldownMs() / 1000.0)).append("초<br>");
            }
        }
        boolean complete = ids.size() == GameRules.CARD_SLOTS;
        boolean duplicated = new HashSet<>(ids).size() != ids.size();
        if (!complete) {
            info.append("스킬 카드 ").append(GameRules.CARD_SLOTS).append("장을 모두 선택하세요.");
        } else if (duplicated && !GameRules.ALLOW_DUPLICATE_CARDS) {
            info.append("같은 카드를 중복 장착할 수 없습니다.");
        }
        cardInfo.setText(info.append("</html>").toString());
        if (complete) {
            seat.send(new Message.SelectCards(ids));
        }
    }

    /** 서버 대기실 상태 반영. EDT에서 호출. */
    void refresh() {
        Message.LobbyState lobby = seat.lobby();
        int mySlot = seat.slot();
        if (lobby == null || mySlot < 0) {
            return;
        }
        LobbySlot me = null;
        LobbySlot other = null;
        for (LobbySlot s : lobby.slots()) {
            if (s.slot() == mySlot) {
                me = s;
            } else {
                other = s;
            }
        }
        if (me != null) {
            ready.setSelected(me.ready());
            ready.setText(me.ready() ? "준비 완료 (취소)" : "준비");
        }
        String otherText;
        if (other == null || !other.connected()) {
            otherText = "상대 접속 대기 중...";
        } else {
            otherText = "상대: 플레이어 " + (other.slot() + 1) + " · "
                    + (other.characterId().isEmpty() ? "캐릭터 선택 중" : characterName(other.characterId()))
                    + " · " + (other.ready() ? "준비 완료" : "준비 중");
        }
        status.setText("세션 " + lobby.sessionId() + " · " + otherText);
    }

    private String characterName(String id) {
        return data.findCharacter(id).map(CharacterDefinition::name).orElse(id);
    }

    void showError(String text) {
        error.setText(text);
        error.setForeground(Ui.WARN);
        ready.setSelected(false);
    }

    void clearError() {
        if (!Objects.equals(error.getText(), " ")) {
            error.setText(" ");
        }
    }
}
