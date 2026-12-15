package pixelarena.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import pixelarena.client.asset.Sprites;

// 그리기 도구(화면 어디서나)
// - 글자: 맞춤(text), 테두리·그림자 글자, 표
// - 모양·색: 깎은 모서리, 섞기·투명도
// - 그림: 선명하게 줄여 그리기
// - 시간·움직임: millis, easeOut
public final class Draw {
    public static final double LEFT = 0;
    public static final double CENTER = 0.5;
    public static final double RIGHT = 1;

    private Draw() {
    }

    public static Font font(int style, float size) {
        return new Font(Font.SANS_SERIF, style, Math.round(size));
    }

    // 지금 글꼴·색으로 글자, align = LEFT / CENTER / RIGHT(x 기준)
    public static void text(Graphics2D g, String s, int x, int baseline, double align) {
        g.drawString(s, x - (int) (g.getFontMetrics().stringWidth(s) * align), baseline);
    }

    // 칸 (x ~ x+w) 가운데에 글자
    public static void centered(Graphics2D g, String s, int x, int w, int baseline) {
        g.drawString(s, x + (w - g.getFontMetrics().stringWidth(s)) / 2, baseline);
    }

    // 칸 (top ~ top+h) 세로 가운데 기준선
    public static int middle(Graphics2D g, int top, int h) {
        FontMetrics fm = g.getFontMetrics();
        return top + (h - fm.getHeight()) / 2 + fm.getAscent();
    }

    public static Polygon chamfer(int x, int y, int w, int h, int cut) {
        return new Polygon(new int[]{x + cut, x + w - cut, x + w, x + w, x + w - cut, x + cut, x, x},
                new int[]{y, y, y + cut, y + h - cut, y + h, y + h, y + h - cut, y + cut}, 8);
    }

    // 알약 표: 색 바탕 + 글자
    public static void paintChip(Graphics2D g, String text, int x, int y, Color color, int size) {
        g.setFont(font(Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        int w = fm.stringWidth(text) + 12;
        int h = fm.getHeight() + 2;
        g.setColor(alpha(color, 50));
        g.fill(chamfer(x, y, w, h, 3));
        g.setColor(color);
        g.draw(chamfer(x, y, w - 1, h - 1, 3));
        g.drawString(text, x + 6, y + 1 + fm.getAscent());
    }

    public static int chipWidth(Graphics2D g, String text, int size) {
        return textWidth(g, text, size) + 12;
    }

    public static int textWidth(Graphics2D g, String text, int size) {
        return g.getFontMetrics(font(Font.BOLD, size)).stringWidth(text);
    }

    // maxW 넘으면 뒤를 '…'
    public static String ellipsize(FontMetrics fm, String text, int maxW) {
        if (fm.stringWidth(text) <= maxW) return text;
        String s = text;
        while (s.length() > 1 && fm.stringWidth(s + "…") > maxW) {
            s = s.substring(0, s.length() - 1);
        }
        return s.strip() + "…";
    }

    // alpha 건 복사본(호출자가 dispose)
    public static Graphics2D layer(Graphics2D g, double alpha) {
        Graphics2D c = (Graphics2D) g.create();
        c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) clamp01(alpha)));
        return c;
    }

    // 원 안 얼굴: 바탕 → 얼굴 → 테두리, (x, y) = 왼쪽 위
    public static void portrait(Graphics2D g, Sprites sprites, double x, double y, double d, Color fill, Color ring,
                         float stroke) {
        Ellipse2D circle = new Ellipse2D.Double(x, y, d, d);
        g.setColor(fill);
        g.fill(circle);
        sprites.drawFace(g, x, y, d);
        Stroke saved = g.getStroke();
        g.setStroke(new BasicStroke(stroke));
        g.setColor(ring);
        g.draw(circle);
        g.setStroke(saved);
    }

    // 안티앨리어싱 복사본(호출자가 dispose)
    public static Graphics2D smooth(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    public static Color mix(Color a, Color b, double t) {
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t), a.getAlpha());
    }

    public static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    public static Color black(int a) {
        return new Color(0, 0, 0, a);
    }

    public static Color white(int a) {
        return new Color(255, 255, 255, a);
    }

    // ===== 그림 =====

    // (x, y, w, h)에 그림: cover = 꽉 채우고 자름, 아니면 다 보이게
    // - 배율(125%, 150%)에서도 안 흐리게 실제 픽셀 크기로 줄인 그림 사용
    public static void drawImage(Graphics2D g, BufferedImage img, double x, double y, double w, double h, boolean cover) {
        if (img == null) return;
        double s = cover ? Math.max(w / img.getWidth(), h / img.getHeight())
                : Math.min(w / img.getWidth(), h / img.getHeight());
        double dw = img.getWidth() * s;
        double dh = img.getHeight() * s;
        double dx = x + (w - dw) / 2;
        double dy = y + (h - dh) / 2;
        AffineTransform t = g.getTransform();
        double dev = t.getScaleX();
        int pw = Math.max(1, (int) Math.round(dw * dev));
        int ph = Math.max(1, (int) Math.round(dh * dev));
        Graphics2D c = (Graphics2D) g.create();
        c.clip(new Rectangle2D.Double(x, y, w, h));
        c.setTransform(AffineTransform.getTranslateInstance(
                Math.round(t.getTranslateX() + dx * dev), Math.round(t.getTranslateY() + dy * dev)));
        if (pw >= img.getWidth()) {
            // 키울 때는 최근접(픽셀 유지)
            c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            c.drawImage(img, 0, 0, pw, ph, null);
        } else {
            c.drawImage(scaledCopy(img, pw, ph), 0, 0, null);
        }
        c.dispose();
    }

    // 크기별 줄인 그림 캐시(창 크기 바뀔 때만 다시)
    private static final Map<BufferedImage, Map<Long, BufferedImage>> SCALED = new WeakHashMap<>();

    private static BufferedImage scaledCopy(BufferedImage img, int w, int h) {
        Map<Long, BufferedImage> sizes = SCALED.computeIfAbsent(img, k -> new HashMap<>());
        if (sizes.size() > 8) sizes.clear();
        return sizes.computeIfAbsent((long) w << 32 | h, k -> downscaled(img, w, h));
    }

    // 반씩 여러 번 줄여 (w, h)로
    private static BufferedImage downscaled(BufferedImage src, int w, int h) {
        BufferedImage cur = src;
        while (cur.getWidth() / 2 >= w && cur.getHeight() / 2 >= h) {
            cur = resize(cur, cur.getWidth() / 2, cur.getHeight() / 2);
        }
        return resize(cur, Math.max(1, w), Math.max(1, h));
    }

    private static BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    // ----- 계산·글자 도구 -----
    public static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    // 빨리 시작해 천천히 멈춤(0~1)
    public static double easeOut(double t) {
        return 1 - Math.pow(1 - t, 3);
    }

    // 굵은 테두리 글자(가운데, 세로 중심 = cy)
    public static void outlined(Graphics2D g, String s, double cx, double cy, int size, Color fill, Color edge, float stroke) {
        if (size <= 0 || s.isEmpty()) return;
        TextLayout tl = new TextLayout(s, font(Font.BOLD, size), g.getFontRenderContext());
        double asc = tl.getAscent() - tl.getDescent();
        Shape shape = tl.getOutline(AffineTransform.getTranslateInstance(cx - tl.getAdvance() / 2, cy + asc / 2));
        Graphics2D o = (Graphics2D) g.create();
        o.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        o.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        o.setColor(edge);
        o.draw(shape);
        o.setColor(fill);
        o.fill(shape);
        o.dispose();
    }

    // 단조 시계(ms)
    public static long millis() {
        return System.nanoTime() / 1_000_000L;
    }

    // 그림자 깐 굵은 글자(가운데)
    public static void shadowText(Graphics2D g, String s, int cx, int baseline, Color color, int size) {
        shadowText(g, s, cx, baseline, color, size, CENTER);
    }

    // 그림자 깐 굵은 글자, align = LEFT / CENTER / RIGHT(x 기준)
    public static void shadowText(Graphics2D g, String s, int x, int baseline, Color color, int size, double align) {
        g.setFont(font(Font.BOLD, size));
        int dx = (int) (g.getFontMetrics().stringWidth(s) * align);
        g.setColor(black(160));
        g.drawString(s, x - dx + 1, baseline + 1);
        g.setColor(color);
        g.drawString(s, x - dx, baseline);
    }
}
