package pixelarena.client;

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

// 화면 공통 색(팔레트)과 위젯, 그림 그리기 도구.
// 모양: 모서리를 깎은 어두운 판(chamfer) + 위쪽 밝은 선, 버튼은 아래쪽 두께(눌리면 내려감). Swing 기본 모양은 쓰지 않는다.
// 캐릭터·카드 색은 데이터(common data/*.properties)에 있다 → ClientMain.characterColor / cardColor.
final class Ui {
    // ----- 팔레트: 여러 화면에서 같이 쓰는 색 -----
    static final Color BG = new Color(17, 19, 29);
    static final Color BG_TOP = new Color(30, 27, 48);    // 화면 배경 위쪽(아래로 갈수록 BG)
    static final Color PANEL = new Color(30, 33, 48);
    static final Color PANEL_DEEP = new Color(22, 24, 36); // 판 안의 오목한 칸(목록, 미리보기)
    static final Color LINE = new Color(66, 72, 102);
    static final Color HILITE = white(28); // 판 위쪽 밝은 선
    static final Color TEXT = new Color(236, 232, 222);
    static final Color MUTED = new Color(146, 148, 168);
    static final Color ACCENT = new Color(120, 190, 255);
    static final Color GOLD = new Color(244, 190, 82);
    static final Color WARN = new Color(255, 120, 100);
    static final Color GOOD = new Color(110, 210, 130);
    static final Color MINE = new Color(70, 150, 255);
    static final Color ENEMY = new Color(240, 90, 80);
    static final Color INK = new Color(12, 14, 22);       // 글자 뒤 어두운 띠
    static final Color PALE = new Color(240, 240, 255);   // 밝은 글자·막대
    static final Color KO_RED = new Color(255, 70, 60);   // K.O. 도장, 경고 점선

    static final String FONT = Font.SANS_SERIF;
    private static final int CUT = 6; // 판 모서리를 깎는 길이

    private Ui() {
    }

    static Font font(int style, float size) {
        return new Font(FONT, style, Math.round(size));
    }

    static JLabel title(String text, int size) {
        JLabel l = new JLabel(text, SwingConstants.CENTER);
        l.setFont(font(Font.BOLD, size));
        l.setForeground(TEXT);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    static JLabel text(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(TEXT);
        l.setFont(font(Font.PLAIN, 13));
        return l;
    }

    static JLabel muted(String text) {
        JLabel l = text(text);
        l.setForeground(MUTED);
        l.setFont(font(Font.PLAIN, 12));
        return l;
    }

    // 작은 제목(판 머리글): 금색 글자 + 왼쪽 작은 마름모.
    static JLabel heading(String text) {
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

    enum Style { NORMAL, PRIMARY, DANGER, TAB }

    static JButton button(String text) {
        return styled(new JButton(text), Style.NORMAL, 14);
    }

    // 화면의 주 행동(시작, 빠른 매칭 …). 금색.
    static JButton bigButton(String text) {
        return big(styled(new JButton(text), Style.PRIMARY, 18));
    }

    static JButton bigButton(String text, Style style) {
        return big(styled(new JButton(text), style, 18));
    }

    static JToggleButton toggle(String text, Style style, int size) {
        return styled(new JToggleButton(text), style, size);
    }

    private static <T extends AbstractButton> T big(T b) {
        Dimension size = new Dimension(280, 50);
        b.setPreferredSize(size);
        b.setMaximumSize(size);
        b.setAlignmentX(Component.CENTER_ALIGNMENT);
        return b;
    }

    // 버튼을 누를 때 소리(ClientMain 이 정한다). 테스트·기본은 소리 없음.
    static volatile Runnable clickSound = () -> { };

    static <T extends AbstractButton> T styled(T b, Style style, int size) {
        b.setUI(new GameButtonUI(style));
        if (b.getClientProperty("pixelarena.click") == null) { // 다시 꾸밀 때 소리가 겹치지 않게 한 번만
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

    // 깎은 모서리 버튼. 아래쪽 3px 은 두께(눌리거나 선택되면 내려앉는다).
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
            if (hover && !on) {
                face = mix(face, Color.WHITE, 0.12);
            }
            if (!b.isEnabled()) {
                face = mix(face, PANEL, 0.6);
                text = mix(text, PANEL, 0.55);
            }
            if (style == Style.TAB) {
                g.setColor(face);
                g.fill(chamfer(0, 0, w, h, 4));
                g.setColor(edge);
                g.fillRect(6, h - 3, w - 12, on ? 3 : 1); // 고른 탭은 아래에 금색 막대
            } else {
                g.setColor(edge);
                g.fill(chamfer(0, sink + lip, w, h - sink - lip, 5)); // 두께
                g.fill(chamfer(0, sink, w, h - sink - lip, 5));
                g.setColor(face);
                g.fill(chamfer(1, sink + 1, w - 2, h - sink - lip - 2, 4));
                g.setColor(white(style == Style.PRIMARY ? 90 : 34)); // 위쪽 반사광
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

    // 우측 상단 음소거 토글. 상태는 앱 전체에서 하나.
    static JToggleButton muteButton(ClientMain app) {
        JToggleButton b = styled(new JToggleButton(), Style.NORMAL, 13);
        Runnable sync = () -> {
            b.setSelected(app.muted);
            b.setText(app.muted ? "소리 꺼짐" : "소리 켜짐");
        };
        b.addActionListener(e -> {
            app.setMuted(b.isSelected());
            sync.run();
        });
        // 다른 화면에서 바꾼 상태를 보일 때마다 맞춘다.
        b.addHierarchyListener(e -> sync.run());
        sync.run();
        return b;
    }

    // ===== 대화상자: Swing 기본 창 대신 게임 판 모양(제목줄 없음, 창 가운데). Esc = 취소, Enter = 확인 =====

    // 예/아니요. 확인을 누르면 true.
    static boolean confirm(Component near, String title, String message, String ok, Style okStyle) {
        return dialog(near, title, message, null, ok, okStyle) != null;
    }

    // 글 한 줄 입력. 취소하면 null.
    static String prompt(Component near, String title, String message, String initial) {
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
        if (input != null) {
            body.add(input, BorderLayout.CENTER);
        }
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
        if (input != null) {
            input.addActionListener(e -> accept.run());
        }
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
        p.setFocusable(true); // 입력 칸이 없어도 Enter·Esc 를 받는다
        d.addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                (input != null ? input : p).requestFocusInWindow();
            }
        });
        d.pack();
        d.setLocationRelativeTo(owner);
        d.setVisible(true); // 닫힐 때까지 기다린다(그동안 화면 타이머는 계속 돈다)
        return result[0];
    }

    // 글 입력 칸: 어두운 오목한 칸 + 얇은 테두리.
    static <T extends JTextField> T field(T f) {
        f.setBackground(PANEL_DEEP);
        f.setForeground(TEXT);
        f.setCaretColor(GOLD);
        f.setSelectionColor(new Color(90, 110, 170));
        f.setFont(font(Font.PLAIN, 16));
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        return f;
    }

    // 얇고 어두운 스크롤바.
    static JScrollPane scroll(Component view) {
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

    static <T extends JComponent> T pad(T c, int pad) {
        c.setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        return c;
    }

    // 판(방 목록 등을 감싸는 틀): 깎은 모서리 어두운 판 + 테두리 + 위쪽 밝은 선. 판은 테두리가 칠한다(투명 컴포넌트).
    // 테두리는 컴포넌트 자기 그림 위에 칠해지므로, 직접 그리는 컴포넌트(라벨 등)는 boxed 로 감싼다.
    static <T extends JComponent> T framed(T c, int pad) {
        c.setOpaque(false);
        c.setBorder(BorderFactory.createCompoundBorder(new FrameBorder(PANEL), BorderFactory.createEmptyBorder(pad, pad, pad, pad)));
        return c;
    }

    // 직접 그리는 컴포넌트를 판 패널에 넣어 돌려준다.
    static JPanel boxed(JComponent c, int pad) {
        JPanel p = framed(new JPanel(new BorderLayout()), pad);
        p.add(c);
        return p;
    }

    // 오목한 칸(판 안의 목록·미리보기 자리).
    static <T extends JComponent> T inset(T c, int pad) {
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

    // 깎은 모서리 판 하나를 그린다(판, 카드 칸 등 공용).
    static void paintFrame(Graphics2D g, int x, int y, int w, int h, Color fill) {
        g.setColor(black(90)); // 아래 그림자
        g.fill(chamfer(x, y + 2, w, h - 2, CUT));
        g.setColor(fill);
        g.fill(chamfer(x, y, w, h - 2, CUT));
        g.setColor(LINE);
        g.draw(chamfer(x, y, w - 1, h - 3, CUT));
        g.setColor(HILITE);
        g.drawLine(x + CUT + 1, y + 1, x + w - CUT - 2, y + 1);
    }

    // 네 모서리를 cut 만큼 깎은 사각형.
    static Polygon chamfer(int x, int y, int w, int h, int cut) {
        return new Polygon(new int[]{x + cut, x + w - cut, x + w, x + w, x + w - cut, x + cut, x, x},
                new int[]{y, y, y + cut, y + h - cut, y + h, y + h, y + h - cut, y + cut}, 8);
    }

    // 작은 알약 모양 표(태그·상태): 색 바탕 + 글자.
    static void paintChip(Graphics2D g, String text, int x, int y, Color color, int size) {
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

    static int chipWidth(Graphics2D g, String text, int size) {
        return textWidth(g, text, size) + 12;
    }

    // 굵은 글자(size)로 쓴 text 의 너비.
    static int textWidth(Graphics2D g, String text, int size) {
        return g.getFontMetrics(font(Font.BOLD, size)).stringWidth(text);
    }

    // maxW 안에 들어가게 뒤를 잘라 '…'를 붙인다(들어가면 그대로).
    static String ellipsize(FontMetrics fm, String text, int maxW) {
        if (fm.stringWidth(text) <= maxW) {
            return text;
        }
        String s = text;
        while (s.length() > 1 && fm.stringWidth(s + "…") > maxW) {
            s = s.substring(0, s.length() - 1);
        }
        return s.strip() + "…";
    }

    // 투명도 alpha 를 건 복사본. 쓰고 나서 dispose 한다(원래 g 는 그대로).
    static Graphics2D layer(Graphics2D g, double alpha) {
        Graphics2D c = (Graphics2D) g.create();
        c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) clamp01(alpha)));
        return c;
    }

    // 캐릭터 얼굴을 원 안에: 바탕 fill → 얼굴(그림이 있으면) → 테두리 ring(굵기 stroke). (x, y) = 원의 왼쪽 위.
    static void portrait(Graphics2D g, Sprites sprites, double x, double y, double d, Color fill, Color ring,
                         float stroke) {
        Ellipse2D circle = new Ellipse2D.Double(x, y, d, d);
        g.setColor(fill);
        g.fill(circle);
        if (sprites != null) {
            sprites.drawFace(g, x, y, d);
        }
        Stroke saved = g.getStroke();
        g.setStroke(new BasicStroke(stroke));
        g.setColor(ring);
        g.draw(circle);
        g.setStroke(saved);
    }

    // 화면 배경: 위쪽 보랏빛 → 아래 어두운 남색, 옅은 대각선 무늬.
    static void paintBackdrop(Graphics2D g, int w, int h) {
        g.setPaint(new GradientPaint(0, 0, BG_TOP, 0, h, BG));
        g.fillRect(0, 0, w, h);
        g.setColor(white(6));
        for (int i = -h; i < w; i += 14) {
            g.drawLine(i, h, i + h, 0);
        }
    }

    // 안티앨리어싱을 켠 복사본(호출자가 dispose).
    static Graphics2D smooth(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    static Color mix(Color a, Color b, double t) {
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t), a.getAlpha());
    }

    static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    static Color black(int a) {
        return new Color(0, 0, 0, a);
    }

    static Color white(int a) {
        return new Color(255, 255, 255, a);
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
        c.clip(new Rectangle2D.Double(x, y, w, h));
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
    static BufferedImage downscaled(BufferedImage src, int w, int h) {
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

    // ----- 작은 계산·글자 도구 -----
    static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    // 빨리 시작해 천천히 멈춤(0~1).
    static double easeOut(double t) {
        return 1 - Math.pow(1 - t, 3);
    }

    // 굵은 테두리 글자(가운데 정렬, 글자 세로 가운데 = cy). 연출 문구·결과 숫자.
    static void outlined(Graphics2D g, String s, double cx, double cy, int size, Color fill, Color edge, float stroke) {
        if (size > 0) {
            outlinedText(g, s, cx, cy, font(Font.BOLD, size), 0, fill, null, edge, stroke, null);
        }
    }

    // 기울어진 굵은 글자(K.O. 문구): 위→아래 그라데이션 채움, 두꺼운 어두운 테두리 + 얇은 밝은 안쪽 선.
    // stroke 0 이면 테두리·안쪽 선 없이 채우기만.
    static void slanted(Graphics2D g, String s, double cx, double cy, double size, Color top, Color bottom,
                        Color edge, float stroke) {
        if (size > 0) {
            outlinedText(g, s, cx, cy, font(Font.BOLD | Font.ITALIC, (float) size), -0.12, top, bottom,
                    stroke > 0 ? edge : null, stroke, stroke > 0 ? white(150) : null);
        }
    }

    // outlined·slanted 공통: 글자 모양을 만들어 테두리(edge, 없으면 null) → 채우기 → 안쪽 선(inner, 없으면 null).
    // 채우기: bottom 이 null 이면 top 단색, 아니면 위(top)→아래(bottom) 그라데이션.
    private static void outlinedText(Graphics2D g, String s, double cx, double cy, Font font, double shear, Color top,
                                     Color bottom, Color edge, float stroke, Color inner) {
        if (s.isEmpty()) {
            return;
        }
        TextLayout tl = new TextLayout(s, font, g.getFontRenderContext());
        double asc = tl.getAscent() - tl.getDescent();
        AffineTransform at = AffineTransform.getTranslateInstance(cx - tl.getAdvance() / 2, cy + asc / 2);
        if (shear != 0) {
            at.shear(shear, 0);
        }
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

    // 단조 시계(ms). 경과 시간 = 지금 millis() - 시작 때 millis().
    static long millis() {
        return System.nanoTime() / 1_000_000L;
    }

    // 그림자 한 칸을 깐 굵은 글자(가운데 정렬). HUD·피해 숫자.
    static void shadowText(Graphics2D g, String s, int cx, int baseline, Color color, int size) {
        g.setFont(font(Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(black(160));
        g.drawString(s, cx - fm.stringWidth(s) / 2 + 1, baseline + 1);
        g.setColor(color);
        g.drawString(s, cx - fm.stringWidth(s) / 2, baseline);
    }
}
