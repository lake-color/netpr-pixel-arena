package pixelarena.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import pixelarena.client.asset.Sprites;

// 화면 공통 색 · 위젯 · 그리기 도구
// - 판: 모서리 깎은 어두운 판 + 위쪽 밝은 선
// - 버튼: 아래쪽 두께(누르면 내려감), Swing 기본 모양 안 씀
// - 캐릭터·카드 색은 데이터 → Assets.characterColor / cutinColor / cardColor
public final class Ui {
    // ----- 팔레트 -----
    public static final Color BG = new Color(17, 19, 29);
    static final Color BG_TOP = new Color(30, 27, 48); // 배경 위쪽(아래로 BG)
    public static final Color PANEL = new Color(30, 33, 48);
    public static final Color PANEL_DEEP = new Color(22, 24, 36); // 판 안 오목한 칸
    public static final Color LINE = new Color(66, 72, 102);
    static final Color HILITE = white(28); // 판 위쪽 밝은 선
    public static final Color TEXT = new Color(236, 232, 222);
    public static final Color MUTED = new Color(146, 148, 168);
    public static final Color ACCENT = new Color(120, 190, 255);
    public static final Color GOLD = new Color(244, 190, 82);
    public static final Color WARN = new Color(255, 120, 100);
    public static final Color GOOD = new Color(110, 210, 130);
    public static final Color MINE = new Color(70, 150, 255);
    public static final Color ENEMY = new Color(240, 90, 80);
    public static final Color INK = new Color(12, 14, 22); // 글자 뒤 어두운 띠
    public static final Color PALE = new Color(240, 240, 255); // 밝은 글자·막대
    public static final Color KO_RED = new Color(255, 70, 60); // K.O. 도장, 경고

    static final String FONT = Font.SANS_SERIF;
    private static final int CUT = 6; // 모서리 깎는 길이

    private Ui() {
    }

    public static Font font(int style, float size) {
        return new Font(FONT, style, Math.round(size));
    }

    public static JLabel title(String text, int size) {
        JLabel l = new JLabel(text, SwingConstants.CENTER);
        l.setFont(font(Font.BOLD, size));
        l.setForeground(TEXT);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    public static JLabel text(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(TEXT);
        l.setFont(font(Font.PLAIN, 13));
        return l;
    }

    public static JLabel muted(String text) {
        JLabel l = text(text);
        l.setForeground(MUTED);
        l.setFont(font(Font.PLAIN, 12));
        return l;
    }

    // 판 머리글: 금색 글자 + 마름모
    public static JLabel heading(String text) {
        JLabel l = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = smooth(g0);
                int cy = getHeight() / 2;
                g.setColor(GOLD);
                g.fill(new Polygon(new int[]{0, 4, 8, 4}, new int[]{cy, cy - 4, cy, cy + 4}, 4));
                g.dispose();
                super.paintComponent(g0);
            }
        };
        l.setFont(font(Font.BOLD, 15));
        l.setForeground(GOLD);
        l.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 0));
        return l;
    }

    // ===== 버튼 =====

    public enum Style { NORMAL, PRIMARY, DANGER, TAB }

    public static JButton button(String text) {
        return styled(new JButton(text), Style.NORMAL, 14);
    }

    // 주 행동 버튼(금색)
    public static JButton bigButton(String text) {
        return big(styled(new JButton(text), Style.PRIMARY, 18));
    }

    public static JButton bigButton(String text, Style style) {
        return big(styled(new JButton(text), style, 18));
    }

    public static JToggleButton toggle(String text, Style style, int size) {
        return styled(new JToggleButton(text), style, size);
    }

    private static <T extends AbstractButton> T big(T b) {
        Dimension size = new Dimension(280, 50);
        b.setPreferredSize(size);
        b.setMaximumSize(size);
        b.setAlignmentX(Component.CENTER_ALIGNMENT);
        return b;
    }

    // 클릭 소리(ClientMain 이 정함)
    public static volatile Runnable clickSound = () -> { };

    public static <T extends AbstractButton> T styled(T b, Style style, int size) {
        b.setUI(new GameButtonUI(style));
        if (b.getClientProperty("pixelarena.click") == null) { // 소리는 한 번만 붙임
            b.putClientProperty("pixelarena.click", Boolean.TRUE);
            b.addActionListener(e -> clickSound.run());
        }
        b.setFont(font(Font.BOLD, size));
        b.setFocusable(false);
        b.setRolloverEnabled(true);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setOpaque(false);
        b.setMargin(new Insets(6, 14, 8, 14));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    // 깎은 모서리 버튼, 아래 3px = 두께
    private static final class GameButtonUI extends BasicButtonUI {
        private final Style style;

        GameButtonUI(Style style) {
            this.style = style;
        }

        @Override
        public Dimension getPreferredSize(JComponent c) {
            Dimension d = super.getPreferredSize(c);
            return new Dimension(d.width + 8, Math.max(d.height + 4, 34));
        }

        @Override
        public void paint(Graphics g0, JComponent c) {
            AbstractButton b = (AbstractButton) c;
            ButtonModel m = b.getModel();
            Graphics2D g = smooth(g0);
            int w = c.getWidth();
            int h = c.getHeight();
            boolean on = m.isSelected() || (m.isArmed() && m.isPressed());
            boolean hover = m.isRollover() && b.isEnabled();
            int lip = style == Style.TAB ? 0 : 3;
            int sink = on && style != Style.TAB ? 2 : 0;
            Color face;
            Color edge;
            Color text;
            switch (style) {
                case PRIMARY -> {
                    face = on ? new Color(196, 140, 52) : GOLD;
                    edge = new Color(132, 86, 30);
                    text = new Color(40, 26, 10);
                }
                case DANGER -> {
                    face = new Color(150, 58, 58);
                    edge = new Color(88, 30, 34);
                    text = TEXT;
                }
                case TAB -> {
                    face = on ? new Color(46, 50, 72) : PANEL_DEEP;
                    edge = on ? GOLD : LINE;
                    text = on ? GOLD : MUTED;
                }
                default -> {
                    face = on ? new Color(70, 78, 110) : new Color(52, 57, 82);
                    edge = new Color(24, 26, 40);
                    text = TEXT;
                }
            }
            if (hover && !on) face = mix(face, Color.WHITE, 0.12);
            if (!b.isEnabled()) {
                face = mix(face, PANEL, 0.6);
                text = mix(text, PANEL, 0.55);
            }
            if (style == Style.TAB) {
                g.setColor(face);
                g.fill(chamfer(0, 0, w, h, 4));
                g.setColor(edge);
                g.fillRect(6, h - 3, w - 12, on ? 3 : 1); // 고른 탭 금색 막대
            } else {
                g.setColor(edge);
                g.fill(chamfer(0, sink + lip, w, h - sink - lip, 5));
                g.fill(chamfer(0, sink, w, h - sink - lip, 5));
                g.setColor(face);
                g.fill(chamfer(1, sink + 1, w - 2, h - sink - lip - 2, 4));
                g.setColor(white(style == Style.PRIMARY ? 90 : 34)); // 반사광
                g.fillRect(5, sink + 2, w - 10, 1);
            }
            g.setFont(b.getFont());
            FontMetrics fm = g.getFontMetrics();
            String s = b.getText();
            int tx = (w - fm.stringWidth(s)) / 2;
            int ty = sink + (h - lip - fm.getHeight()) / 2 + fm.getAscent();
            g.setColor(text);
            g.drawString(s, tx, ty);
            g.dispose();
        }
    }

    // ===== 대화상자: 게임 판 모양, Esc = 취소, Enter = 확인 =====

    // 확인 = true
    public static boolean confirm(Component near, String title, String message, String ok, Style okStyle) {
        return dialog(near, title, message, null, ok, okStyle) != null;
    }

    // 취소 = null
    public static String prompt(Component near, String title, String message, String initial) {
        JTextField f = field(new JTextField(initial, 18));
        f.selectAll();
        return dialog(near, title, message, f, "확인", Style.PRIMARY);
    }

    private static String dialog(Component near, String title, String message, JTextField input, String ok,
                                 Style okStyle) {
        Window owner = near == null ? null : SwingUtilities.getWindowAncestor(near);
        JDialog d = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        d.setUndecorated(true);
        d.setBackground(black(0));
        JPanel p = framed(new JPanel(new BorderLayout(0, 12)), 18);
        p.setBackground(black(0));
        p.add(heading(title), BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);
        JLabel msg = text("<html><div style='width:230px'>" + escape(message) + "</div></html>");
        msg.setFont(font(Font.PLAIN, 14));
        body.add(msg, BorderLayout.NORTH);
        if (input != null) body.add(input, BorderLayout.CENTER);
        p.add(body, BorderLayout.CENTER);
        String[] result = {null};
        JButton yes = styled(new JButton(ok), okStyle, 14);
        JButton no = styled(new JButton("취소"), Style.NORMAL, 14);
        Runnable accept = () -> {
            result[0] = input == null ? "" : input.getText();
            d.dispose();
        };
        yes.addActionListener(e -> accept.run());
        no.addActionListener(e -> d.dispose());
        if (input != null) input.addActionListener(e -> accept.run());
        JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
        buttons.setOpaque(false);
        buttons.add(no);
        buttons.add(yes);
        p.add(buttons, BorderLayout.SOUTH);
        p.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "cancel");
        p.getActionMap().put("cancel", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                d.dispose();
            }
        });
        if (input == null) {
            p.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ENTER"), "ok");
            p.getActionMap().put("ok", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    accept.run();
                }
            });
        }
        d.setContentPane(p);
        p.setFocusable(true); // 입력 칸 없어도 Enter·Esc 받음
        d.addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                (input != null ? input : p).requestFocusInWindow();
            }
        });
        d.pack();
        d.setLocationRelativeTo(owner);
        d.setVisible(true); // 닫힐 때까지 대기(화면 타이머는 계속)
        return result[0];
    }

    // 어두운 오목한 칸 + 얇은 테두리
    public static <T extends JTextField> T field(T f) {
        f.setBackground(PANEL_DEEP);
        f.setForeground(TEXT);
        f.setCaretColor(GOLD);
        f.setSelectionColor(new Color(90, 110, 170));
        f.setFont(font(Font.PLAIN, 16));
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        return f;
    }

    public static JScrollPane scroll(Component view) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
        sp.getVerticalScrollBar().setOpaque(false);
        sp.getVerticalScrollBar().setUI(new BasicScrollBarUI() {
            @Override
            protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            }

            @Override
            protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
                g.setColor(LINE);
                g.fillRect(r.x + 2, r.y, r.width - 4, r.height);
            }

            @Override
            protected JButton createDecreaseButton(int o) {
                return zeroButton();
            }

            @Override
            protected JButton createIncreaseButton(int o) {
                return zeroButton();
            }
        });
        return sp;
    }

    private static JButton zeroButton() {
        JButton b = new JButton();
        b.setPreferredSize(new Dimension(0, 0));
        return b;
    }

    public static <T extends JComponent> T pad(T c, int pad) {
        c.setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        return c;
    }

    // 판: 깎은 모서리 + 테두리 + 위쪽 선(테두리가 칠함)
    // - 직접 그리는 컴포넌트는 boxed 로 감쌈
    public static <T extends JComponent> T framed(T c, int pad) {
        c.setOpaque(false);
        c.setBorder(BorderFactory.createCompoundBorder(new FrameBorder(PANEL), BorderFactory.createEmptyBorder(pad, pad, pad, pad)));
        return c;
    }

    public static JPanel boxed(JComponent c, int pad) {
        JPanel p = framed(new JPanel(new BorderLayout()), pad);
        p.add(c);
        return p;
    }

    // 오목한 칸(목록·미리보기)
    public static <T extends JComponent> T inset(T c, int pad) {
        c.setOpaque(false);
        c.setBorder(BorderFactory.createCompoundBorder(new FrameBorder(PANEL_DEEP), BorderFactory.createEmptyBorder(pad, pad, pad, pad)));
        return c;
    }

    private static final class FrameBorder extends AbstractBorder {
        private final Color fill;

        FrameBorder(Color fill) {
            this.fill = fill;
        }

        @Override
        public void paintBorder(Component c, Graphics g0, int x, int y, int w, int h) {
            Graphics2D g = smooth(g0);
            paintFrame(g, x, y, w, h, fill);
            g.dispose();
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(2, 2, 2, 2);
        }
    }

    // 깎은 모서리 판 하나
    public static void paintFrame(Graphics2D g, int x, int y, int w, int h, Color fill) {
        g.setColor(black(90)); // 그림자
        g.fill(chamfer(x, y + 2, w, h - 2, CUT));
        g.setColor(fill);
        g.fill(chamfer(x, y, w, h - 2, CUT));
        g.setColor(LINE);
        g.draw(chamfer(x, y, w - 1, h - 3, CUT));
        g.setColor(HILITE);
        g.drawLine(x + CUT + 1, y + 1, x + w - CUT - 2, y + 1);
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

    // 화면 배경: 보라 → 남색 + 대각선 무늬
    public static void paintBackdrop(Graphics2D g, int w, int h) {
        g.setPaint(new GradientPaint(0, 0, BG_TOP, 0, h, BG));
        g.fillRect(0, 0, w, h);
        g.setColor(white(6));
        for (int i = -h; i < w; i += 14) {
            g.drawLine(i, h, i + h, 0);
        }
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

    public static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ===== 그림 =====

    // (x, y, w, h)에 그림: cover = 꽉 채우고 자름, 아니면 다 보이게
    // - 배율(125%, 150%)에서도 안 흐리게 실제 픽셀 크기로 줄인 그림 사용
    public static void drawImage(Graphics2D g, BufferedImage img, double x, double y, double w, double h, boolean cover) {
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
        if (size > 0) outlinedText(g, s, cx, cy, font(Font.BOLD, size), 0, fill, null, edge, stroke, null);
    }

    // 기울어진 굵은 글자(K.O.): 그라데이션 + 두꺼운 테두리 + 안쪽 선
    // - stroke 0 = 채우기만
    public static void slanted(Graphics2D g, String s, double cx, double cy, double size, Color top, Color bottom,
                        Color edge, float stroke) {
        if (size > 0) {
            outlinedText(g, s, cx, cy, font(Font.BOLD | Font.ITALIC, (float) size), -0.12, top, bottom,
                    stroke > 0 ? edge : null, stroke, stroke > 0 ? white(150) : null);
        }
    }

    // 글자 모양: 테두리(edge) → 채우기 → 안쪽 선(inner), null 이면 생략
    // - bottom null = 단색, 아니면 위→아래 그라데이션
    private static void outlinedText(Graphics2D g, String s, double cx, double cy, Font font, double shear, Color top,
                                     Color bottom, Color edge, float stroke, Color inner) {
        if (s.isEmpty()) return;
        TextLayout tl = new TextLayout(s, font, g.getFontRenderContext());
        double asc = tl.getAscent() - tl.getDescent();
        AffineTransform at = AffineTransform.getTranslateInstance(cx - tl.getAdvance() / 2, cy + asc / 2);
        if (shear != 0) at.shear(shear, 0);
        Shape shape = tl.getOutline(at);
        Graphics2D o = (Graphics2D) g.create();
        o.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (edge != null) {
            o.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            o.setColor(edge);
            o.draw(shape);
        }
        o.setPaint(bottom == null ? top
                : new GradientPaint(0, (float) (cy - asc / 2), top, 0, (float) (cy + asc / 2), bottom));
        o.fill(shape);
        if (inner != null) {
            o.setStroke(new BasicStroke(1.2f));
            o.setColor(inner);
            o.draw(shape);
        }
        o.dispose();
    }

    // 단조 시계(ms)
    public static long millis() {
        return System.nanoTime() / 1_000_000L;
    }

    // 그림자 깐 굵은 글자(가운데)
    public static void shadowText(Graphics2D g, String s, int cx, int baseline, Color color, int size) {
        g.setFont(font(Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(black(160));
        g.drawString(s, cx - fm.stringWidth(s) / 2 + 1, baseline + 1);
        g.setColor(color);
        g.drawString(s, cx - fm.stringWidth(s) / 2, baseline);
    }
}
