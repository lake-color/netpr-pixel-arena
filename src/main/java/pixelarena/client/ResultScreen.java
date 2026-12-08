package pixelarena.client;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JPanel;
import pixelarena.common.Net;

// 결과 화면: 결과 그림(승리·패배·무승부) 위에 양쪽 남은 체력만 표시하고, 아래 '메인으로'.
// 그림 = assets/ui/result_win.png · result_lose.png · result_draw.png (화면을 꽉 채워 그림, 넘치는 부분은 잘림).
// 그림이 없으면 어두운 배경에 승패 글자를 대신 쓴다.
final class ResultScreen extends JPanel {
    static final String WIN = "ui/result_win.png";
    static final String LOSE = "ui/result_lose.png";
    static final String DRAW = "ui/result_draw.png";

    private final ClientMain app;
    private final JButton back = Ui.bigButton("메인으로");
    private String image = WIN;
    private String outcome = "";
    private Color tint = Ui.GOLD;
    // [0] = 나, [1] = 상대
    private final String[] names = {"", ""};
    private final int[] hp = new int[2];
    private final int[] maxHp = new int[2];

    ResultScreen(ClientMain app) {
        this.app = app;
        setBackground(Ui.BG);
        setLayout(null);
        back.addActionListener(e -> app.backToMain());
        add(back);
    }

    @Override
    public void doLayout() {
        Dimension d = back.getPreferredSize();
        int w = Math.min(d.width, getWidth() - 40);
        back.setBounds((getWidth() - w) / 2, getHeight() - d.height - Math.max(24, getHeight() / 14), w, d.height);
    }

    // maxHp: 경기 마지막 상태의 최대 체력(모르면 0 → 막대 없이 숫자만).
    void showResult(Net.Result r, int mySlot, List<String> nicknames, List<Integer> maxHps) {
        if (r.winnerSlot() < 0) {
            image = DRAW;
            outcome = "무승부";
            tint = new Color(190, 190, 200);
        } else if (r.winnerSlot() == mySlot) {
            image = WIN;
            outcome = "승리";
            tint = Ui.GOLD;
        } else {
            image = LOSE;
            outcome = "패배";
            tint = Ui.ENEMY;
        }
        for (int i = 0; i < 2; i++) {
            int slot = i == 0 ? mySlot : 1 - mySlot;
            names[i] = nicknames.get(slot);
            hp[i] = Math.max(0, r.hpLeft().get(slot));
            maxHp[i] = maxHps == null ? 0 : maxHps.get(slot);
        }
        repaint();
    }

    void showResult(Net.Result r, int mySlot, List<String> nicknames) {
        showResult(r, mySlot, nicknames, null);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.smooth(g0);
        int w = getWidth();
        int h = getHeight();
        BufferedImage bg = app.image(image);
        if (bg != null) {
            Ui.drawImage(g, bg, 0, 0, w, h, true);
        } else {
            Ui.paintBackdrop(g, w, h);
            g.setFont(Ui.font(Font.BOLD, 56));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(tint);
            g.drawString(outcome, (w - fm.stringWidth(outcome)) / 2, (int) (h * 0.32));
        }
        // 체력 판: 화면 아래쪽, 버튼 위. 그림이 비치도록 반투명
        int pw = Math.min(380, w - 32);
        int ph = 118;
        int px = (w - pw) / 2;
        int py = back.getY() - ph - 18;
        g.setPaint(new GradientPaint(0, py, new Color(10, 12, 20, 200), 0, py + ph, new Color(10, 12, 20, 230)));
        g.fill(Ui.chamfer(px, py, pw, ph, 6));
        g.setColor(Ui.alpha(tint, 160));
        g.draw(Ui.chamfer(px, py, pw - 1, ph - 1, 6));
        hpRow(g, 0, px + 16, py + 16, pw - 32, Ui.MINE);
        hpRow(g, 1, px + 16, py + 66, pw - 32, Ui.ENEMY);
        g.dispose();
    }

    // 한 줄: 닉네임(왼쪽) · 남은 체력 숫자(오른쪽), 아래 체력 막대.
    private void hpRow(Graphics2D g, int i, int x, int y, int w, Color color) {
        g.setFont(Ui.font(Font.BOLD, 15));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(color);
        String who = (i == 0 ? "나  " : "상대  ");
        g.drawString(who, x, y + fm.getAscent());
        g.setColor(Ui.TEXT);
        g.drawString(names[i], x + fm.stringWidth(who), y + fm.getAscent());
        String value = "HP " + hp[i] + (maxHp[i] > 0 ? " / " + maxHp[i] : "");
        g.setColor(hp[i] > 0 ? Ui.TEXT : Ui.WARN);
        g.drawString(value, x + w - fm.stringWidth(value), y + fm.getAscent());
        int by = y + fm.getHeight() + 6;
        g.setColor(new Color(50, 20, 24));
        g.fillRect(x, by, w, 10);
        double ratio = maxHp[i] > 0 ? Math.min(1, hp[i] / (double) maxHp[i]) : hp[i] > 0 ? 1 : 0;
        g.setColor(i == 0 ? Ui.GOOD : Ui.ENEMY);
        g.fillRect(x, by, (int) (w * ratio), 10);
        g.setColor(new Color(255, 255, 255, 60));
        g.drawLine(x, by, x + (int) (w * ratio) - 1, by);
        g.setColor(new Color(0, 0, 0, 160));
        g.drawRect(x, by, w - 1, 9);
    }
}
