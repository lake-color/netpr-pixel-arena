package pixelarena.client.ui;

import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import pixelarena.shared.rules.GameRules;

/** 멀티 모드: 서버 주소 입력 화면. 접속은 사용자가 '접속'을 누를 때만 한다. */
final class ConnectPanel extends JPanel {

    interface ConnectAction {
        void connect(String host, int port, String playerName);
    }

    private final JTextField host = new JTextField("localhost", 18);
    private final JTextField port = new JTextField(String.valueOf(GameRules.DEFAULT_PORT), 6);
    private final JTextField name = new JTextField("플레이어", 12);
    private final JLabel status = Ui.muted(" ");
    private final JButton connect = Ui.button("접속");

    ConnectPanel(ConnectAction onConnect, Runnable onBack) {
        setBackground(Ui.BG);
        setLayout(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 6, 6, 6);
        c.anchor = GridBagConstraints.WEST;

        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.CENTER;
        add(Ui.title("멀티 모드 — 서버 접속", 24), c);

        c.gridwidth = 1;
        c.anchor = GridBagConstraints.EAST;
        addRow(c, 1, "서버 주소", host);
        addRow(c, 2, "포트", port);
        addRow(c, 3, "이름", name);

        JButton back = Ui.button("뒤로");
        JPanel buttons = new JPanel();
        buttons.setOpaque(false);
        buttons.add(back);
        buttons.add(connect);
        c.gridx = 0;
        c.gridy = 4;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.CENTER;
        add(buttons, c);
        c.gridy = 5;
        add(status, c);
        c.gridy = 6;
        add(Ui.muted("서버 실행: ./gradlew :server:run (기본 포트 " + GameRules.DEFAULT_PORT + ")"), c);

        back.addActionListener(e -> onBack.run());
        connect.addActionListener(e -> {
            int portNumber;
            try {
                portNumber = Integer.parseInt(port.getText().trim());
                if (portNumber < 1 || portNumber > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException ex) {
                setStatus("포트 번호가 올바르지 않습니다.", true);
                return;
            }
            String playerName = name.getText().isBlank() ? "플레이어" : name.getText().trim();
            onConnect.connect(host.getText().trim(), portNumber, playerName);
        });
    }

    private void addRow(GridBagConstraints c, int row, String label, JTextField field) {
        c.gridx = 0;
        c.gridy = row;
        c.anchor = GridBagConstraints.EAST;
        add(Ui.text(label), c);
        c.gridx = 1;
        c.anchor = GridBagConstraints.WEST;
        add(field, c);
    }

    void setBusy(boolean busy) {
        connect.setEnabled(!busy);
        if (busy) {
            setStatus("접속 중...", false);
        }
    }

    void setStatus(String text, boolean error) {
        status.setText(text);
        status.setForeground(error ? Ui.WARN : Ui.MUTED);
    }
}
