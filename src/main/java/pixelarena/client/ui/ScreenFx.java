package pixelarena.client.ui;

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

// 창 전체를 덮는 층(glass pane)
// - 화면 전환 페이드, 위쪽 알림
// - 마우스 리스너 없음 → 클릭은 아래 화면으로
public final class ScreenFx extends JComponent {
    private static final long FADE_MS = 260;
    private static final long TOAST_MS = 2600;
    private static final long SLIDE_MS = 180;

    private record Toast(String text, Color color, long at) {
    }

    private final List<Toast> toasts = new ArrayList<>();
    private long fadeAt = Long.MIN_VALUE / 2;
    private final Timer timer = new Timer(16, e -> tick());

    public ScreenFx() {
        setOpaque(false);
        timer.setCoalesce(true);
    }

    // 검은색에서 밝아짐
    public void fadeIn() {
        fadeAt = Draw.millis();
        start();
    }

    public void toast(String text, Color color) {
        toasts.removeIf(t -> t.text().equals(text)); // 같은 알림은 하나만
        toasts.add(new Toast(text, color, Draw.millis()));
        if (toasts.size() > 3) toasts.remove(0);
        start();
    }

    private void start() {
        setVisible(true);
        if (!timer.isRunning()) timer.start();
        repaint();
    }

    private void tick() {
        long now = Draw.millis();
        toasts.removeIf(t -> now - t.at() > TOAST_MS);
        if (toasts.isEmpty() && now - fadeAt > FADE_MS) {
            timer.stop();
            setVisible(false); // 할 일 없으면 숨김(대전 화면 그리기 방해 X)
            return;
        }
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Draw.smooth(g0);
        long now = Draw.millis();
        long f = now - fadeAt;
        if (f < FADE_MS) {
            g.setColor(Draw.black((int) (255 * (1 - f / (double) FADE_MS))));
            g.fillRect(0, 0, getWidth(), getHeight());
        }
        int y = 14;
        g.setFont(Draw.font(Font.BOLD, 14));
        FontMetrics fm = g.getFontMetrics();
        for (Toast t : toasts) {
            long age = now - t.at();
            double in = Math.min(1, age / (double) SLIDE_MS);
            double out = Math.min(1, Math.max(0, (TOAST_MS - age) / (double) SLIDE_MS));
            double k = Math.min(in, out);
            String text = Draw.ellipsize(fm, t.text(), getWidth() - 80); // 길면 '…'
            int w = fm.stringWidth(text) + 44;
            int h = 38;
            int x = (getWidth() - w) / 2;
            int ty = (int) (y - (1 - k) * (h + 14));
            Polygon box = Draw.chamfer(x, ty, w, h, 6);
            g.setColor(Draw.black((int) (90 * k)));
            g.fill(Draw.chamfer(x, ty + 3, w, h, 6));
            g.setColor(Draw.alpha(Colors.TOAST, (int) (240 * k)));
            g.fill(box);
            g.setColor(Draw.alpha(t.color(), (int) (255 * k)));
            g.draw(Draw.chamfer(x, ty, w - 1, h - 1, 6));
            g.fillRect(x + 12, ty + h / 2 - 4, 8, 8);
            g.setColor(Draw.alpha(Colors.TEXT, (int) (255 * k)));
            g.drawString(text, x + 30, ty + (h - fm.getHeight()) / 2 + fm.getAscent());
            y += (int) ((h + 8) * k);
        }
        g.dispose();
    }
}
