package pixelarena.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import pixelarena.common.Game;

// 타이틀 화면: 배경 그림(로고 포함) 위에 닉네임·서버 주소, 시작, 종료. 우측 상단 음소거, 우측 하단 버전.
// 닉네임·서버 주소는 다음 실행에도 남는다(Settings).
final class TitleScreen extends JPanel {
    static final String BACKGROUND = "ui/title_bg.png"; // 원본: assets/raw/title/title.webp (940×1672)

    private static final int PANEL_W = 330;

    private final ClientMain app;
    private final JTextField nickname = Ui.field(new JTextField(12));
    private final JTextField server = Ui.field(new JTextField(12));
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
                Graphics2D g2 = Ui.smooth(g);
                Ui.paintFrame(g2, 0, 0, getWidth(), getHeight(), new Color(18, 20, 32, 215));
                g2.dispose();
            }
        };
        controls.setOpaque(false);
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        Ui.pad(controls, 16);

        nickname.setText(app.settings.get("nickname", ""));
        server.setText(app.settings.get("server", Game.HOST));
        server.setFont(Ui.font(Font.PLAIN, 14));
        server.setToolTipText("서버 PC의 IP 주소. 포트가 기본(" + Game.PORT + ")이 아니면 주소:포트");
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints k = new GridBagConstraints();
        k.insets = new Insets(3, 4, 3, 4);
        k.fill = GridBagConstraints.HORIZONTAL;
        addRow(form, k, 0, "닉네임", nickname);
        addRow(form, k, 1, "서버", server);
        form.setMaximumSize(form.getPreferredSize());
        controls.add(form);
        controls.add(Box.createVerticalStrut(12));

        JButton exit = Ui.bigButton("종료", Ui.Style.NORMAL);
        controls.add(start);
        controls.add(Box.createVerticalStrut(10));
        controls.add(exit);
        controls.add(Box.createVerticalStrut(10));
        status.setAlignmentX(CENTER_ALIGNMENT);
        status.setHorizontalAlignment(JLabel.CENTER);
        status.setPreferredSize(new Dimension(PANEL_W - 32, 36)); // 두 줄까지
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
            app.start(nick, server.getText());
        };
        start.addActionListener(e -> go.run());
        nickname.addActionListener(e -> go.run());
        server.addActionListener(e -> go.run());
        exit.addActionListener(e -> app.exit());
    }

    private static void addRow(JPanel form, GridBagConstraints k, int row, String label, JTextField field) {
        JLabel l = Ui.text(label);
        l.setForeground(Ui.GOLD);
        l.setFont(Ui.font(Font.BOLD, 14));
        k.gridy = row;
        k.gridx = 0;
        k.weightx = 0;
        form.add(l, k);
        k.gridx = 1;
        k.weightx = 1;
        form.add(field, k);
    }

    void setServer(String address) {
        server.setText(address);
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
        Graphics2D v = Ui.smooth(g);
        v.setFont(Ui.font(Font.PLAIN, 11));
        String ver = "v" + ClientMain.VERSION;
        v.setColor(new Color(0, 0, 0, 140));
        v.drawString(ver, getWidth() - v.getFontMetrics().stringWidth(ver) - 9, getHeight() - 7);
        v.setColor(new Color(255, 255, 255, 170));
        v.drawString(ver, getWidth() - v.getFontMetrics().stringWidth(ver) - 10, getHeight() - 8);
        v.dispose();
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
