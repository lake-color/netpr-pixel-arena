package pixelarena.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.Timer;

// 창 전체 위에 덮는 층(JFrame 의 glass pane): 화면 전환 페이드, 위쪽 알림(토스트).
// 마우스 리스너가 없어서 클릭은 아래 화면으로 그대로 간다.
final class ScreenFx extends JComponent {
    private static final long FADE_MS = 260;
    private static final long TOAST_MS = 2600;
    private static final long SLIDE_MS = 180;

    private record Toast(String text, Color color, long at) {
    }

    private final List<Toast> toasts = new ArrayList<>();
    private long fadeAt = Long.MIN_VALUE / 2;
    private final Timer timer = new Timer(16, e -> tick());

    ScreenFx() {
        setOpaque(false);
        timer.setCoalesce(true);
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    // 새 화면이 검은색에서 밝아지며 나타난다.
    void fadeIn() {
        fadeAt = now();
        start();
    }

    void toast(String text, Color color) {
        toasts.removeIf(t -> t.text().equals(text)); // 같은 알림은 하나만(새로 띄움)
        toasts.add(new Toast(text, color, now()));
        if (toasts.size() > 3) {
            toasts.remove(0);
        }
        start();
    }

    private void start() {
        setVisible(true);
        if (!timer.isRunning()) {
            timer.start();
        }
        repaint();
    }

    private void tick() {
        long now = now();
        toasts.removeIf(t -> now - t.at() > TOAST_MS);
        if (toasts.isEmpty() && now - fadeAt > FADE_MS) {
            timer.stop();
            setVisible(false); // 할 일이 없으면 숨겨 둔다(대전 화면 그리기에 끼지 않게)
            return;
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.smooth(g0);
        long now = now();
        long f = now - fadeAt;
        if (f < FADE_MS) {
            g.setColor(new Color(0, 0, 0, (int) (255 * (1 - f / (double) FADE_MS))));
            g.fillRect(0, 0, getWidth(), getHeight());
        }
        int y = 14;
        g.setFont(Ui.font(Font.BOLD, 14));
        FontMetrics fm = g.getFontMetrics();
        for (Toast t : toasts) {
            long age = now - t.at();
            double in = Math.min(1, age / (double) SLIDE_MS);
            double out = Math.min(1, Math.max(0, (TOAST_MS - age) / (double) SLIDE_MS));
            double k = Math.min(in, out);
            int maxW = getWidth() - 40;
            String text = t.text();
            while (fm.stringWidth(text) > maxW - 40 && text.length() > 4) {
                text = text.substring(0, text.length() - 2);
            }
            if (!text.equals(t.text())) {
                text = text + "…";
            }
            int w = fm.stringWidth(text) + 44;
            int h = 38;
            int x = (getWidth() - w) / 2;
            int ty = (int) (y - (1 - k) * (h + 14));
            Polygon box = Ui.chamfer(x, ty, w, h, 6);
            g.setColor(new Color(0, 0, 0, (int) (90 * k)));
            g.fill(Ui.chamfer(x, ty + 3, w, h, 6));
            g.setColor(Ui.alpha(new Color(20, 22, 34), (int) (240 * k)));
            g.fill(box);
            g.setColor(Ui.alpha(t.color(), (int) (255 * k)));
            g.draw(Ui.chamfer(x, ty, w - 1, h - 1, 6));
            g.fillRect(x + 12, ty + h / 2 - 4, 8, 8); // 색 표시
            g.setColor(Ui.alpha(Ui.TEXT, (int) (255 * k)));
            g.drawString(text, x + 30, ty + (h - fm.getHeight()) / 2 + fm.getAscent());
            y += (int) ((h + 8) * k);
        }
        g.dispose();
    }
}
