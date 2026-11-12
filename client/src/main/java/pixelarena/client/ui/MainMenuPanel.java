package pixelarena.client.ui;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * 첫 화면. '게임 시작'을 누르면 내장 서버를 띄우고 P1·P2가 접속한 대기실로 넘어간다.
 * 이 화면에 있는 동안에는 서버를 띄우지 않는다.
 */
final class MainMenuPanel extends JPanel {

    MainMenuPanel(Runnable onStart, Runnable onSettings, Runnable onExit) {
        setBackground(Ui.BG);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));

        JButton start = Ui.bigButton("게임 시작");
        JButton settings = Ui.bigButton("키 설정");
        JButton exit = Ui.bigButton("종료");
        start.addActionListener(e -> onStart.run());
        settings.addActionListener(e -> onSettings.run());
        exit.addActionListener(e -> onExit.run());

        JLabel startHint = Ui.muted("한 PC · 키보드 하나로 두 사람이 대전 (화면 좌우 분할)");
        startHint.setAlignmentX(CENTER_ALIGNMENT);

        add(Box.createVerticalGlue());
        add(Ui.title("PIXEL ARENA", 44));
        add(Box.createVerticalStrut(6));
        add(Ui.title("1:1 탑다운 실시간 대전", 16));
        add(Box.createVerticalStrut(48));
        add(start);
        add(Box.createVerticalStrut(4));
        add(startHint);
        add(Box.createVerticalStrut(18));
        add(settings);
        add(Box.createVerticalStrut(18));
        add(exit);
        add(Box.createVerticalGlue());
    }
}
