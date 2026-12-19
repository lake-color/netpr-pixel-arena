package arena.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;

// 글자 그리기 도구: 모든 화면이 글자는 여기서 씀
// - plain·shadowed: y = 글자 바닥선, align = LEFT·CENTER·RIGHT
// - outlined·chip: 글자 가운데가 (cx, cy)
public final class DrawText {
    public static final double LEFT = 0;
    public static final double CENTER = 0.5;
    public static final double RIGHT = 1;

    private DrawText() {
    }

    // 글자
    public static void plain(Graphics2D g, String s, double x, int y, Font f, Color c, double align) {
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, (float) (x - g.getFontMetrics().stringWidth(s) * align), y);
    }

    // 1px 그림자 깐 굵은 글자
    public static void shadowed(Graphics2D g, String s, int x, int y, Color color, int size, double align) {
        g.setFont(Assets.font(size, true));
        int left = x - (int) (g.getFontMetrics().stringWidth(s) * align);
        g.setColor(Assets.color("black", 160 / 255.0));
        g.drawString(s, left + 1, y + 1);
        g.setColor(color);
        g.drawString(s, left, y);
    }

    // 테두리 두른 굵은 글자 (피해 숫자·남은 체력)
    public static void outlined(Graphics2D g, String s, double cx, double cy, int size, Color fill, Color edge, float edgeWidth) {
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

    // 둥근 칩 위 글자 (키 이름, 준비 상태)
    public static void chip(Graphics2D g, String s, double cx, int cy, Font f, Color fg, Color bg, Color edge) {
        FontMetrics m = g.getFontMetrics(f);
        int w = m.stringWidth(s) + 10;
        int h = m.getAscent() + 4;
        int x = (int) Math.round(cx - w / 2.0);
        g.setColor(bg);
        g.fillRoundRect(x, cy - h / 2, w, h, 6, 6);
        g.setColor(edge);
        g.drawRoundRect(x, cy - h / 2, w, h, 6, 6);
        plain(g, s, cx, cy + m.getAscent() / 2 - 2, f, fg, CENTER);
    }
}
