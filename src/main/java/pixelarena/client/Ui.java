package pixelarena.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;

// 화면 공통 색과 위젯, 그림 그리기.
public final class Ui {
    static final Color BG = new Color(28, 30, 38);
    static final Color PANEL = new Color(40, 43, 54);
    static final Color LINE = new Color(70, 110, 170);
    static final Color TEXT = new Color(230, 232, 238);
    static final Color MUTED = new Color(150, 155, 170);
    static final Color ACCENT = new Color(90, 160, 255);
    static final Color GOLD = new Color(255, 210, 90);
    static final Color WARN = new Color(255, 120, 100);
    public static final Color MINE = new Color(70, 150, 255);
    public static final Color ENEMY = new Color(240, 90, 80);

    private Ui() {
    }

    static JLabel title(String text, int size) {
        JLabel l = new JLabel(text, SwingConstants.CENTER);
        l.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        l.setForeground(TEXT);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    static JLabel text(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(TEXT);
        l.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        return l;
    }

    static JLabel muted(String text) {
        JLabel l = text(text);
        l.setForeground(MUTED);
        l.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        return l;
    }

    static JButton button(String text) {
        JButton b = new JButton(text);
        b.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        b.setFocusable(false);
        return b;
    }

    static JButton bigButton(String text) {
        JButton b = button(text);
        b.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        Dimension size = new Dimension(280, 50);
        b.setPreferredSize(size);
        b.setMaximumSize(size);
        b.setAlignmentX(Component.CENTER_ALIGNMENT);
        return b;
    }

    // 우측 상단 음소거 토글. 상태는 앱 전체에서 하나.
    static JToggleButton muteButton(ClientMain app) {
        JToggleButton b = new JToggleButton();
        b.setFocusable(false);
        b.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        Runnable sync = () -> {
            b.setSelected(app.muted);
            b.setText(app.muted ? "음소거 켜짐" : "소리 켜짐");
        };
        b.addActionListener(e -> {
            app.muted = b.isSelected();
            sync.run();
        });
        // 다른 화면에서 바꾼 상태를 보일 때마다 맞춘다.
        b.addHierarchyListener(e -> sync.run());
        sync.run();
        return b;
    }

    static <T extends JComponent> T pad(T c, int pad) {
        c.setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        return c;
    }

    // 테두리 있는 상자(방 목록 등을 감싸는 틀).
    static <T extends JComponent> T framed(T c, int pad) {
        c.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE, 2),
                BorderFactory.createEmptyBorder(pad, pad, pad, pad)));
        return c;
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ===== 그림 =====

    // 그림을 (x, y, w, h) 칸에 그린다. cover = 칸을 꽉 채우고 넘치는 부분은 자름, 아니면 칸 안에 다 보이게.
    // Windows 배율(125%, 150% …)에서도 흐려지지 않게 실제 화면 픽셀 크기로 줄여 둔 그림을 그대로 찍는다.
    static void drawImage(Graphics2D g, BufferedImage img, double x, double y, double w, double h, boolean cover) {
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
        c.clip(new java.awt.geom.Rectangle2D.Double(x, y, w, h));
        c.setTransform(AffineTransform.getTranslateInstance(
                Math.round(t.getTranslateX() + dx * dev), Math.round(t.getTranslateY() + dy * dev)));
        if (pw >= img.getWidth()) {
            // 키울 때는 픽셀 그림이 뭉개지지 않게 최근접
            c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            c.drawImage(img, 0, 0, pw, ph, null);
        } else {
            c.drawImage(scaledCopy(img, pw, ph), 0, 0, null);
        }
        c.dispose();
    }

    // 원본 그림마다 크기별로 줄인 그림을 기억한다(창 크기가 바뀔 때만 다시 만든다).
    private static final Map<BufferedImage, Map<Long, BufferedImage>> SCALED = new WeakHashMap<>();

    private static BufferedImage scaledCopy(BufferedImage img, int w, int h) {
        Map<Long, BufferedImage> sizes = SCALED.computeIfAbsent(img, k -> new HashMap<>());
        if (sizes.size() > 8) {
            sizes.clear();
        }
        return sizes.computeIfAbsent((long) w << 32 | h, k -> downscaled(img, w, h));
    }

    // 큰 그림을 (w, h)로 곱게 줄인 것(반씩 여러 번 줄인 뒤 마지막에 맞춤).
    public static BufferedImage downscaled(BufferedImage src, int w, int h) {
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

    // 그림이 아직 없을 때의 자리 표시: 어두운 상자 + 점선 + 가운데 글자.
    static void drawPlaceholder(Graphics2D g, int x, int y, int w, int h, Color tint, String text) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(tint.getRed() / 3, tint.getGreen() / 3, tint.getBlue() / 3));
        g.fillRoundRect(x, y, w, h, 10, 10);
        g.setColor(tint);
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[]{5, 4}, 0));
        g.drawRoundRect(x + 2, y + 2, w - 5, h - 5, 8, 8);
        g.setColor(TEXT);
        int size = Math.max(10, Math.min(16, w / 7));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        String[] lines = text.split("\n");
        int ty = y + h / 2 - fm.getHeight() * lines.length / 2 + fm.getAscent();
        for (String line : lines) {
            g.drawString(line, x + (w - fm.stringWidth(line)) / 2, ty);
            ty += fm.getHeight();
        }
    }
}
