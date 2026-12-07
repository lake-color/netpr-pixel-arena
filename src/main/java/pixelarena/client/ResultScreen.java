package pixelarena.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.util.List;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import pixelarena.common.Net;

// 결과 화면: 승패, 이유, 양쪽의 남은 체력과 준 피해량. '메인으로'를 누르면 매칭 탭으로 돌아간다.
final class ResultScreen extends JPanel {
    private final JLabel outcome = Ui.title(" ", 56);
    private final JLabel reason = Ui.title(" ", 16);
    private final JLabel mine = Ui.title(" ", 16);
    private final JLabel theirs = Ui.title(" ", 16);
    private Color glow = Ui.GOLD; // 결과 색(승리 금색, 패배 붉은색, 무승부 회색) — 배경 빛

    ResultScreen(ClientMain app) {
        setBackground(Ui.BG);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        mine.setForeground(Ui.MINE);
        theirs.setForeground(Ui.ENEMY);
        reason.setForeground(Ui.MUTED);

        JButton back = Ui.bigButton("메인으로");
        back.addActionListener(e -> app.backToMain());

        add(Box.createVerticalGlue());
        add(outcome);
        add(Box.createVerticalStrut(10));
        add(reason);
        add(Box.createVerticalStrut(36));
        add(row(mine));
        add(Box.createVerticalStrut(6));
        add(row(theirs));
        add(Box.createVerticalStrut(40));
        add(back);
        add(Box.createVerticalGlue());
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.smooth(g0);
        Ui.paintBackdrop(g, getWidth(), getHeight());
        float cy = outcome.getY() + outcome.getHeight() / 2f;
        g.setPaint(new RadialGradientPaint(getWidth() / 2f, cy, getWidth() * 0.6f, new float[]{0f, 1f},
                new Color[]{Ui.alpha(glow, 70), Ui.alpha(glow, 0)}));
        g.fillRect(0, 0, getWidth(), getHeight());
        g.dispose();
    }

    // 한 줄 판(나 / 상대).
    private static JPanel row(JLabel l) {
        JPanel p = Ui.boxed(l, 10);
        p.setAlignmentX(CENTER_ALIGNMENT);
        p.setMaximumSize(new Dimension(400, 50));
        return p;
    }

    void showResult(Net.Result r, int mySlot, List<String> names) {
        if (r.winnerSlot() < 0) {
            outcome.setText("무승부");
            glow = new Color(190, 190, 200);
        } else if (r.winnerSlot() == mySlot) {
            outcome.setText("승리!");
            glow = Ui.GOLD;
        } else {
            outcome.setText("패배");
            glow = Ui.ENEMY;
        }
        outcome.setForeground(glow);
        repaint();
        reason.setText(r.reason());
        int other = 1 - mySlot;
        mine.setText(line("나", names.get(mySlot), r, mySlot));
        theirs.setText(line("상대", names.get(other), r, other));
    }

    private static String line(String who, String name, Net.Result r, int slot) {
        return who + " · " + name + "   남은 체력 " + r.hpLeft().get(slot) + "   준 피해 " + r.damageDealt().get(slot);
    }
}
