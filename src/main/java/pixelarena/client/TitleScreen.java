package pixelarena.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;

// 타이틀 화면: 배경 그림(로고 포함) 위에 닉네임, 시작, 종료. 우측 상단 음소거.
final class TitleScreen extends JPanel {
    static final String BACKGROUND = "ui/title_bg.png"; // 원본: assets/raw/title/title.webp (940×1672)

    private static final int PANEL_W = 330;

    private final ClientMain app;
    private final JTextField nickname = new JTextField(14);
    private final JButton start = Ui.bigButton("시작");
    private final JLabel status = Ui.muted(" ");
    private final JToggleButton mute;
    private final JPanel controls;

    TitleScreen(ClientMain app) {
        this.app = app;
        setBackground(Ui.BG);
        setLayout(null); // 위치는 doLayout 에서 창 크기 비율로 정한다

        mute = Ui.muteButton(app);
        add(mute);

        // 반투명 어두운 판 위에 기존 버튼들
        controls = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(15, 17, 26, 190));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
                g2.dispose();
            }
        };
        controls.setOpaque(false);
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        Ui.pad(controls, 16);

        JPanel nickRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        nickRow.setOpaque(false);
        nickRow.add(Ui.text("닉네임"));
        nickname.setFont(nickname.getFont().deriveFont(16f));
        nickRow.add(nickname);
        nickRow.setMaximumSize(nickRow.getPreferredSize());
        controls.add(nickRow);
        controls.add(Box.createVerticalStrut(12));

        JButton exit = Ui.bigButton("종료");
        controls.add(start);
        controls.add(Box.createVerticalStrut(10));
        controls.add(exit);
        controls.add(Box.createVerticalStrut(10));
        status.setAlignmentX(CENTER_ALIGNMENT);
        status.setHorizontalAlignment(JLabel.CENTER);
        status.setPreferredSize(new Dimension(PANEL_W - 32, 48)); // 두 줄까지
        status.setVerticalAlignment(JLabel.TOP);
        status.setMaximumSize(status.getPreferredSize());
        controls.add(status);
        add(controls);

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

    // 로고가 그림 위쪽 약 35%에 있으니 조작판은 그 아래(높이 약 62% 지점부터)에 둔다.
    @Override
    public void doLayout() {
        int w = getWidth();
        int h = getHeight();
        Dimension m = mute.getPreferredSize();
        mute.setBounds(w - m.width - 8, 8, m.width, m.height);
        int cw = Math.min(PANEL_W, w - 24);
        int ch = controls.getPreferredSize().height;
        int cy = Math.max(m.height + 16, Math.min((int) (h * 0.62), h - ch - 16));
        controls.setBounds((w - cw) / 2, cy, cw, ch);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        BufferedImage bg = app.image(BACKGROUND);
        if (bg != null) {
            Ui.drawImage((Graphics2D) g, bg, 0, 0, getWidth(), getHeight(), true);
        }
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
        // 긴 문구(접속 실패 안내)는 판 너비에서 줄바꿈
        status.setText("<html><div style='text-align:center'>" + Ui.escape(text) + "</div></html>");
    }
}
