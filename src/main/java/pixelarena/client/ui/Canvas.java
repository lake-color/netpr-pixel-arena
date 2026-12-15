package pixelarena.client.ui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.util.List;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

// 고정 크기 캔버스(w×h)를 창에 맞춰 키워 그리는 화면
// - 남는 곳은 검은 띠
// - 마우스 좌표도 캔버스 좌표로 바꿔 넘김
// - buttons() 의 버튼은 여기서 마우스 처리(올림·누름·뗌), 손 모양 커서
// - 입력 칸 같은 Swing 부품은 toWindow 로 자리 잡음
public abstract class Canvas extends JPanel {
    private final int w;
    private final int h;
    private double scale = 1; // 캔버스 1px = 화면 논리 scale px
    private double offX;
    private double offY;
    private double physScale = 1; // 캔버스 1px = 물리 픽셀
    private int px; // 왼쪽 위 여백(물리 픽셀)
    private int py;

    protected Canvas(int w, int h) {
        this.w = w;
        this.h = h;
        setBackground(Color.BLACK);
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                if (!Button.press(buttons(), x(e), y(e))) press(x(e), y(e), e.getClickCount());
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                Button.release(buttons(), x(e), y(e));
                repaint();
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                moved(x(e), y(e));
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                moved(x(e), y(e));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                moved(-1, -1);
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                wheel(x(e), y(e), e.getWheelRotation());
                repaint();
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
    }

    // 캔버스 좌표로 그림
    protected abstract void draw(Graphics2D g);

    // 지금 보이는 버튼
    protected List<Button> buttons() {
        return List.of();
    }

    // 버튼 밖을 누름
    protected void press(int x, int y, int clicks) {
    }

    // 마우스 움직임(밖 = -1), 손 모양 커서면 true
    protected boolean hover(int x, int y) {
        return false;
    }

    protected void wheel(int x, int y, int notches) {
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = Draw.smooth(g0);
        AffineTransform t = g.getTransform();
        double dpi = t.getScaleX();
        fit(dpi);
        g.setTransform(AffineTransform.getTranslateInstance(t.getTranslateX() + px, t.getTranslateY() + py));
        g.scale(physScale, physScale);
        g.clipRect(0, 0, w, h);
        draw(g);
        g.dispose();
    }

    private void moved(int x, int y) {
        boolean hand = Button.hover(buttons(), x, y) | hover(x, y);
        setCursor(Cursor.getPredefinedCursor(hand ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        repaint();
    }

    // 캔버스 칸 → 창 좌표(Swing 부품 자리), 글자 크기는 scale() 배
    protected Rectangle toWindow(int x, int y, int cw, int ch) {
        GraphicsConfiguration gc = getGraphicsConfiguration();
        fit(gc == null ? 1 : gc.getDefaultTransform().getScaleX());
        return new Rectangle((int) Math.round(offX + x * scale), (int) Math.round(offY + y * scale),
                (int) Math.round(cw * scale), (int) Math.round(ch * scale));
    }

    protected double scale() {
        return scale;
    }

    private int x(MouseEvent e) {
        return (int) Math.floor((e.getX() - offX) / scale);
    }

    private int y(MouseEvent e) {
        return (int) Math.floor((e.getY() - offY) / scale);
    }

    // 창 크기·화면 배율(dpi) → 배율·여백
    private void fit(double dpi) {
        int physW = (int) Math.floor(getWidth() * dpi);
        int physH = (int) Math.floor(getHeight() * dpi);
        double s = physScale = pixelScale(physW, physH, w, h);
        px = (physW - (int) Math.round(w * s)) / 2;
        py = (physH - (int) Math.round(h * s)) / 2;
        scale = s / dpi;
        offX = px / dpi;
        offY = py / dpi;
    }

    // 캔버스를 물리 픽셀에 맞추는 배율
    // - 정수배로 90% 이상 채우면 정수배, 아니면 소수배
    public static double pixelScale(int physW, int physH, int w, int h) {
        double fit = Math.min(physW / (double) w, physH / (double) h);
        int k = (int) Math.floor(fit);
        return k >= 1 && k / fit >= 0.9 ? k : fit;
    }

    // 창 크기: 작업표시줄 제외 화면에 맞춘 배율
    public static Dimension preferredWindowContent(GraphicsConfiguration gc, int w, int h) {
        double dpi = gc.getDefaultTransform().getScaleX();
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        double s = pixelScale((int) (usable.width * dpi), (int) ((usable.height - 40) * dpi), w, h); // 40 = 제목 표시줄
        return new Dimension((int) Math.ceil(w * s / dpi), (int) Math.ceil(h * s / dpi));
    }
}
