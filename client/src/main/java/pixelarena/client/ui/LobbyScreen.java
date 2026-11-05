package pixelarena.client.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JPanel;
import pixelarena.client.input.KeyMappings;
import pixelarena.client.net.ClientSeat;
import pixelarena.client.net.Match;
import pixelarena.shared.data.GameData;

/**
 * 대기실: 좌석마다 선택 패널을 둔다. 로컬은 P1·P2 패널이 나란히, 멀티는 내 패널 하나.
 */
final class LobbyScreen extends JPanel {
    private final Map<ClientSeat, SelectionPanel> panels = new LinkedHashMap<>();

    LobbyScreen(Match match, GameData data, KeyMappings mappings, Runnable onLeave) {
        setBackground(Ui.BG);
        setLayout(new BorderLayout(0, 12));
        Ui.pad(this, 18);

        add(Ui.title(match.isLocal() ? "로컬 모드 — 캐릭터 · 카드 선택" : "멀티 모드 — 캐릭터 · 카드 선택", 24),
                BorderLayout.NORTH);

        JPanel center = new JPanel(new GridLayout(1, match.seats().size(), 16, 0));
        center.setOpaque(false);
        for (ClientSeat seat : match.seats()) {
            SelectionPanel panel = new SelectionPanel(seat, data, mappings, seat.label());
            panels.put(seat, panel);
            center.add(panel);
        }
        add(center, BorderLayout.CENTER);

        JButton leave = Ui.button("메인 메뉴로");
        leave.addActionListener(e -> onLeave.run());
        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.add(Ui.muted(match.isLocal()
                ? "두 플레이어가 모두 '준비'를 누르면 시작합니다. 각자 자기 진영이 화면 아래에 보입니다."
                : "상대가 접속해 둘 다 '준비'를 누르면 시작합니다."), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.setOpaque(false);
        buttons.add(leave);
        south.add(buttons, BorderLayout.EAST);
        add(south, BorderLayout.SOUTH);
    }

    void refresh() {
        panels.values().forEach(SelectionPanel::refresh);
    }

    void showError(ClientSeat seat, String text) {
        SelectionPanel panel = panels.get(seat);
        if (panel != null) {
            panel.showError(text);
        }
    }

    void clearError(ClientSeat seat) {
        SelectionPanel panel = panels.get(seat);
        if (panel != null) {
            panel.clearError();
        }
    }
}
