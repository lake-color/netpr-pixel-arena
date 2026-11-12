package pixelarena.client;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

// 타이틀 화면: 닉네임 설정, 시작, 종료, 우측 상단 음소거.
final class TitleScreen extends JPanel {
    private final JTextField nickname = new JTextField(14);
    private final JButton start = Ui.bigButton("시작");
    private final JLabel status = Ui.muted(" ");

    TitleScreen(ClientMain app) {
        setBackground(Ui.BG);
        setLayout(new BorderLayout());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        top.setOpaque(false);
        top.add(Ui.muteButton(app));
        add(top, BorderLayout.NORTH);

        JPanel center = new JPanel();
        center.setOpaque(false);
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        center.add(Box.createVerticalGlue());
        center.add(Ui.title("PIXEL ARENA", 46));
        center.add(Box.createVerticalStrut(6));
        center.add(Ui.title("1:1 탑다운 실시간 대전", 16));
        center.add(Box.createVerticalStrut(44));

        JPanel nickRow = new JPanel(new FlowLayout(FlowLayout.CENTER));
        nickRow.setOpaque(false);
        nickRow.add(Ui.text("닉네임"));
        nickname.setFont(nickname.getFont().deriveFont(16f));
        nickRow.add(nickname);
        nickRow.setMaximumSize(nickRow.getPreferredSize());
        center.add(nickRow);
        center.add(Box.createVerticalStrut(12));

        JButton exit = Ui.bigButton("종료");
        center.add(start);
        center.add(Box.createVerticalStrut(12));
        center.add(exit);
        center.add(Box.createVerticalStrut(14));
        status.setAlignmentX(CENTER_ALIGNMENT);
        center.add(status);
        center.add(Box.createVerticalGlue());
        add(center, BorderLayout.CENTER);

        Runnable go = () -> {
            String nick = nickname.getText().strip();
            if (nick.isEmpty()) {
                showError("닉네임을 입력하세요.");
                return;
            }
            status.setText(" ");
            app.start(nick);
        };
        start.addActionListener(e -> go.run());
        nickname.addActionListener(e -> go.run());
        exit.addActionListener(e -> app.exit());
    }

    void setBusy(boolean busy) {
        start.setEnabled(!busy);
        if (busy) {
            status.setForeground(Ui.MUTED);
            status.setText("서버에 접속 중...");
        }
    }

    void showError(String text) {
        status.setForeground(Ui.WARN);
        status.setText(text);
    }
}
