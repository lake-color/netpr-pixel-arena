package pixelarena.client.ui;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * 첫 화면: 로컬 / 멀티 모드 선택(명세 2.1).
 * 이 화면에서는 어떤 서버에도 접속하지 않는다.
 */
final class MainMenuPanel extends JPanel {

    MainMenuPanel(Runnable onLocal, Runnable onMulti, Runnable onSettings, Runnable onExit) {
        setBackground(Ui.BG);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));

        JButton local = Ui.bigButton("로컬 모드");
        JButton multi = Ui.bigButton("멀티 모드");
        JButton settings = Ui.bigButton("키 설정");
        JButton exit = Ui.bigButton("종료");
        local.addActionListener(e -> onLocal.run());
        multi.addActionListener(e -> onMulti.run());
        settings.addActionListener(e -> onSettings.run());
        exit.addActionListener(e -> onExit.run());

        JLabel localHint = Ui.muted("한 PC · 키보드 하나로 두 사람이 대전 (화면 좌우 분할)");
        JLabel multiHint = Ui.muted("서로 다른 PC 두 대가 서버에 접속해 대전");
        localHint.setAlignmentX(CENTER_ALIGNMENT);
        multiHint.setAlignmentX(CENTER_ALIGNMENT);

        add(Box.createVerticalGlue());
        add(Ui.title("PIXEL ARENA", 44));
        add(Box.createVerticalStrut(6));
        add(Ui.title("1:1 탑다운 실시간 대전", 16));
        add(Box.createVerticalStrut(48));
        add(local);
        add(Box.createVerticalStrut(4));
        add(localHint);
        add(Box.createVerticalStrut(18));
        add(multi);
        add(Box.createVerticalStrut(4));
        add(multiHint);
        add(Box.createVerticalStrut(18));
        add(settings);
        add(Box.createVerticalStrut(18));
        add(exit);
        add(Box.createVerticalGlue());
    }
}
