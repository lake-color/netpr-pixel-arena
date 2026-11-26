package pixelarena.client;

import java.awt.Color;
import java.util.List;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import pixelarena.common.Net;

// 결과 화면: 승패, 이유, 양쪽의 남은 체력과 준 피해량. '메인으로'를 누르면 매칭 탭으로 돌아간다.
final class ResultScreen extends JPanel {
    private final JLabel outcome = Ui.title(" ", 54);
    private final JLabel reason = Ui.title(" ", 16);
    private final JLabel mine = Ui.title(" ", 18);
    private final JLabel theirs = Ui.title(" ", 18);

    ResultScreen(ClientMain app) {
        setBackground(Ui.BG);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        mine.setForeground(Ui.MINE);
        theirs.setForeground(Ui.ENEMY);
        JButton back = Ui.bigButton("메인으로");
        back.addActionListener(e -> app.backToMain());

        add(Box.createVerticalGlue());
        add(outcome);
        add(Box.createVerticalStrut(10));
        add(reason);
        add(Box.createVerticalStrut(36));
        add(mine);
        add(Box.createVerticalStrut(8));
        add(theirs);
        add(Box.createVerticalStrut(40));
        add(back);
        add(Box.createVerticalGlue());
    }

    void showResult(Net.Result r, int mySlot, List<String> names) {
        if (r.winnerSlot() < 0) {
            outcome.setText("무승부");
            outcome.setForeground(Color.LIGHT_GRAY);
        } else if (r.winnerSlot() == mySlot) {
            outcome.setText("승리!");
            outcome.setForeground(new Color(255, 220, 90));
        } else {
            outcome.setText("패배");
            outcome.setForeground(Ui.ENEMY);
        }
        reason.setText(r.reason());
        int other = 1 - mySlot;
        mine.setText(line("나", names.get(mySlot), r, mySlot));
        theirs.setText(line("상대", names.get(other), r, other));
    }

    private static String line(String who, String name, Net.Result r, int slot) {
        return who + " · " + name + "   남은 체력 " + r.hpLeft().get(slot) + "   준 피해 " + r.damageDealt().get(slot);
    }
}
