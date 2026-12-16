package arena.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JTextField;

// 화면 하나의 바탕: 고정 크기 캔버스를 창에 맞게 키워 그림 + 구운 그림 버튼 + 글자 도구
// - frame(): 매 프레임 상태 바꾸기(입력·소리·애니메이션), draw(): 그리기만
public abstract class Screen extends JComponent {
    public static final int W = 528;
    public static final int H = 990;
    public static final double LEFT = 0;
    public static final double CENTER = 0.5;
    public static final double RIGHT = 1;
    private static final String BUTTON_DIR = "ui/main/button/";

    // 버튼: 그림 ui/main/button/<name>[_hover|_down|_disabled|_on].png
    public static final class Button {
        public final Rectangle bounds;
        public String name;
        public boolean visible = true;
        public boolean enabled = true;
        public boolean on;
        private final Runnable action;
        private boolean hover;
        private boolean down;

        private Button(Rectangle bounds, String name, Runnable action) {
            this.bounds = bounds;
            this.name = name;
            this.action = action;
        }

        private String image() {
            String path = BUTTON_DIR + name + state() + ".png";
            return Assets.image(path) != null ? path : BUTTON_DIR + name + ".png"; // 그 상태 그림이 없으면 기본 그림
        }

        private String state() {
            if (!enabled) return "_disabled";
            if (on) return "_on";
            if (down && hover) return "_down";
            if (hover) return "_hover";
            return "";
        }
    }

    private final int canvasW;
    private final int canvasH;
    protected boolean pixelArt; // 도트 그림은 nearest 로 키움
    private final List<Button> buttons = new ArrayList<>();

    protected Screen() {
        this(W, H);
    }

    protected Screen(int canvasW, int canvasH) {
        this.canvasW = canvasW;
        this.canvasH = canvasH;
        setLayout(null);
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                hover(toCanvas(e));
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                hover(toCanvas(e));
            }

            @Override
            public void mousePressed(MouseEvent e) {
                for (Button b : buttons) b.down = b.hover;
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                release(toCanvas(e));
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    // ===== 자식이 채움 =====

    protected abstract void draw(Graphics2D g);

    public void frame() {
    }

    protected void mouseMoved(Point p) {
    }

    // 버튼이 아닌 곳을 누름
    protected void mouseClicked(Point p) {
    }

    // ===== 버튼 =====

    // 소리 버튼 그림 이름(타이틀·로비 공통)
    protected static String soundButton() {
        return Assets.muted() ? "sound_off" : "sound_on";
    }

    protected Button button(Rectangle bounds, String name, Runnable action) {
        Button b = new Button(bounds, name, action);
        buttons.add(b);
        return b;
    }

    private void hover(Point p) {
        for (Button b : buttons) b.hover = b.visible && b.bounds.contains(p);
        mouseMoved(p);
    }

    private void release(Point p) {
        for (Button b : buttons) {
            boolean clicked = b.down && b.hover && b.visible && b.enabled && !b.on;
            b.down = false;
            if (!clicked) continue;
            Assets.play("click");
            b.action.run();
            return;
        }
        mouseClicked(p);
    }

    // ===== 확대 =====

    private double scale() {
        return Math.min(getWidth() / (double) canvasW, getHeight() / (double) canvasH);
    }

    // 캔버스 사각형 → 창 좌표(위에 얹는 Swing 입력 칸 자리)
    protected Rectangle toWindow(Rectangle r) {
        double s = scale();
        double ox = (getWidth() - canvasW * s) / 2;
        double oy = (getHeight() - canvasH * s) / 2;
        return new Rectangle((int) (ox + r.x * s), (int) (oy + r.y * s), (int) (r.width * s), (int) (r.height * s));
    }

    private Point toCanvas(MouseEvent e) {
        double s = scale();
        int x = (int) ((e.getX() - (getWidth() - canvasW * s) / 2) / s);
        int y = (int) ((e.getY() - (getHeight() - canvasH * s) / 2) / s);
        return new Point(x, y);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, getWidth(), getHeight());
        double s = scale();
        g.translate((getWidth() - canvasW * s) / 2, (getHeight() - canvasH * s) / 2);
        g.scale(s, s);
        g.clipRect(0, 0, canvasW, canvasH);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, pixelArt ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        draw(g);
        for (Button b : buttons) {
            if (b.visible) image(g, b.image(), b.bounds);
        }
        g.dispose();
    }

    // 캔버스 위에 얹는 글자 입력 칸(어두운 바탕, 테두리 한 줄). 자리는 doLayout 에서 toWindow 로
    protected static JTextField textField() {
        JTextField f = new JTextField();
        f.setOpaque(true);
        f.setBackground(Assets.FIELD_BG);
        f.setForeground(Assets.TEXT);
        f.setCaretColor(Assets.TEXT);
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Assets.FIELD_EDGE),
                BorderFactory.createEmptyBorder(0, 8, 0, 8)));
        return f;
    }

    // ===== 그리기 도구 =====

    protected static void image(Graphics2D g, String path, int x, int y, int w, int h) {
        BufferedImage img = Assets.image(path);
        if (img != null) g.drawImage(img, x, y, w, h, null);
    }

    protected static void image(Graphics2D g, String path, Rectangle r) {
        image(g, path, r.x, r.y, r.width, r.height);
    }

    // 원래 크기의 1/density 로(2배·3배로 구운 그림), (cx, cy) 가운데
    protected static void imageCentered(Graphics2D g, String path, double cx, double cy, double density) {
        BufferedImage img = Assets.image(path);
        if (img == null) return;
        int w = (int) Math.round(img.getWidth() / density);
        int h = (int) Math.round(img.getHeight() / density);
        g.drawImage(img, (int) Math.round(cx - w / 2.0), (int) Math.round(cy - h / 2.0), w, h, null);
    }

    // align: LEFT·CENTER·RIGHT, y = 글자 바닥선
    public static void text(Graphics2D g, String s, double x, int y, Font f, Color c, double align) {
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, (float) (x - g.getFontMetrics().stringWidth(s) * align), y);
    }

    public static int width(Graphics2D g, String s, Font f) {
        return g.getFontMetrics(f).stringWidth(s);
    }

    // 둥근 칩: 글자 가운데가 (cx, cy)
    public static void chip(Graphics2D g, String s, double cx, int cy, Font f, Color fg, Color bg, Color edge) {
        FontMetrics m = g.getFontMetrics(f);
        int w = m.stringWidth(s) + 10;
        int h = m.getAscent() + 4;
        int x = (int) Math.round(cx - w / 2.0);
        g.setColor(bg);
        g.fillRoundRect(x, cy - h / 2, w, h, 6, 6);
        g.setColor(edge);
        g.drawRoundRect(x, cy - h / 2, w, h, 6, 6);
        text(g, s, cx, cy + m.getAscent() / 2 - 2, f, fg, CENTER);
    }

    // 칸 안에 비율을 지켜 가운데로
    public static void fit(Graphics2D g, BufferedImage img, double x, double y, double w, double h) {
        if (img == null) return;
        double scale = Math.min(w / img.getWidth(), h / img.getHeight());
        double dw = img.getWidth() * scale;
        double dh = img.getHeight() * scale;
        int left = (int) Math.round(x + (w - dw) / 2);
        int top = (int) Math.round(y + (h - dh) / 2);
        g.drawImage(img, left, top, (int) Math.round(dw), (int) Math.round(dh), null);
    }

    public static void fit(Graphics2D g, String path, double x, double y, double w, double h) {
        fit(g, Assets.image(path), x, y, w, h);
    }

    // 모서리를 cut 만큼 비스듬히 깎은 사각형(HUD 칸, 결과 얼굴 테두리, 키 설정 칸)
    public static Polygon chamfer(int x, int y, int w, int h, int cut) {
        return new Polygon(new int[]{x + cut, x + w - cut, x + w, x + w, x + w - cut, x + cut, x, x},
                new int[]{y, y, y + cut, y + h - cut, y + h, y + h, y + h - cut, y + cut}, 8);
    }

    // 1px 그림자 깐 굵은 글자, y = 글자 바닥선
    public static void shadowText(Graphics2D g, String s, int x, int y, Color color, int size, double align) {
        g.setFont(Assets.font(size, true));
        int left = x - (int) (g.getFontMetrics().stringWidth(s) * align);
        g.setColor(Assets.color("black", 160 / 255.0));
        g.drawString(s, left + 1, y + 1);
        g.setColor(color);
        g.drawString(s, left, y);
    }

    // 테두리 두른 굵은 글자, (cx, cy) = 글자 가운데
    public static void outlinedText(Graphics2D g, String s, double cx, double cy, int size, Color fill, Color edge, float edgeWidth) {
        if (size <= 0 || s.isEmpty()) return;
        TextLayout layout = new TextLayout(s, Assets.font(size, true), g.getFontRenderContext());
        double height = layout.getAscent() - layout.getDescent();
        Shape outline = layout.getOutline(AffineTransform.getTranslateInstance(cx - layout.getAdvance() / 2, cy + height / 2));
        Graphics2D c = (Graphics2D) g.create();
        c.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        c.setStroke(new BasicStroke(edgeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        c.setColor(edge);
        c.draw(outline);
        c.setColor(fill);
        c.fill(outline);
        c.dispose();
    }

    // a 에서 b 쪽으로 t(0~1)만큼 섞은 색
    public static Color mix(Color a, Color b, double t) {
        int red = (int) (a.getRed() + (b.getRed() - a.getRed()) * t);
        int green = (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int blue = (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return new Color(red, green, blue);
    }

    // 투명도(0~1)를 건 복사본, 다 쓰면 dispose
    public static Graphics2D withAlpha(Graphics2D g, double alpha) {
        Graphics2D c = (Graphics2D) g.create();
        c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, Math.min(1, alpha))));
        return c;
    }

    // 애니메이션 진행도 0 → 1: 처음엔 빠르고 끝에서 천천히 멈춤, 시작 전 0
    public static double easeOut(long elapsedMs, double durationMs) {
        double t = Math.min(1, Math.max(0, elapsedMs / durationMs));
        return 1 - Math.pow(1 - t, 3);
    }
}
