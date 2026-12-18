package arena.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;

// 그리기 도구: 그림 놓기, 글자 쓰기, 투명도·색 섞기 (모든 화면이 같이 씀)
public final class Draw {
    public static final double LEFT = 0;
    public static final double CENTER = 0.5;
    public static final double RIGHT = 1;

    private Draw() {
    }

    public static void image(Graphics2D g, String path, int x, int y, int w, int h) {
        BufferedImage img = Assets.image(path);
        if (img != null) g.drawImage(img, x, y, w, h, null);
    }

    public static void image(Graphics2D g, String path, Rectangle r) {
        image(g, path, r.x, r.y, r.width, r.height);
    }

    // 원래 크기의 1/density 로 (2배·3배로 구운 그림), 가운데가 (cx, cy)
    public static void imageCentered(Graphics2D g, String path, double cx, double cy, double density) {
        BufferedImage img = Assets.image(path);
        if (img == null) return;
        int w = (int) Math.round(img.getWidth() / density);
        int h = (int) Math.round(img.getHeight() / density);
        g.drawImage(img, (int) Math.round(cx - w / 2.0), (int) Math.round(cy - h / 2.0), w, h, null);
    }

    // 칸 안에 비율을 지켜 가운데로
    public static void fit(Graphics2D g, BufferedImage img, double x, double y, double w, double h) {
        if (img == null) return;
        double scale = Math.min(w / img.getWidth(), h / img.getHeight());
        double dw = img.getWidth() * scale;
        double dh = img.getHeight() * scale;
        g.drawImage(img, (int) Math.round(x + (w - dw) / 2), (int) Math.round(y + (h - dh) / 2), (int) Math.round(dw), (int) Math.round(dh), null);
    }

    public static void fit(Graphics2D g, String path, double x, double y, double w, double h) {
        fit(g, Assets.image(path), x, y, w, h);
    }

    // align: LEFT·CENTER·RIGHT, y = 글자 바닥선
    public static void text(Graphics2D g, String s, double x, int y, Font f, Color c, double align) {
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, (float) (x - g.getFontMetrics().stringWidth(s) * align), y);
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

    // 테두리 두른 굵은 글자 (피해 숫자·남은 체력), 글자 가운데가 (cx, cy)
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

    // 둥근 칩 위 글자 (키 이름, 준비 상태), 글자 가운데가 (cx, cy)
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

    // 모서리를 cut 만큼 비스듬히 깎은 사각형 (HUD 칸, 결과 얼굴 테두리, 키 설정 칸)
    public static Polygon chamfer(int x, int y, int w, int h, int cut) {
        return new Polygon(new int[]{x + cut, x + w - cut, x + w, x + w, x + w - cut, x + cut, x, x},
                new int[]{y, y, y + cut, y + h - cut, y + h, y + h, y + h - cut, y + cut}, 8);
    }

    // 투명도(0~1)를 건 복사본, 다 쓰면 dispose
    public static Graphics2D withAlpha(Graphics2D g, double alpha) {
        Graphics2D c = (Graphics2D) g.create();
        c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, Math.min(1, alpha))));
        return c;
    }

    // a 에서 b 쪽으로 t(0~1)만큼 섞은 색
    public static Color mix(Color a, Color b, double t) {
        int red = (int) (a.getRed() + (b.getRed() - a.getRed()) * t);
        int green = (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int blue = (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return new Color(red, green, blue);
    }

    // 애니메이션 진행도 0 → 1: 처음엔 빠르고 끝에서 천천히 멈춤, 시작 전 0
    public static double easeOut(long elapsedMs, double durationMs) {
        double t = Math.min(1, Math.max(0, elapsedMs / durationMs));
        return 1 - Math.pow(1 - t, 3);
    }
}
