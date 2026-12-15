package pixelarena.client.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Polygon;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.basic.BasicButtonUI;

// Swing 위젯(키 설정 창·대화상자·입력 칸), 그리기는 Draw, 색은 Colors
// - 판: 모서리 깎은 어두운 판 + 위쪽 밝은 선
// - 버튼: 아래쪽 두께(누르면 내려감), Swing 기본 모양 안 씀
public final class Ui {
    private static final Color HILITE = Draw.white(28); // 판 위쪽 밝은 선
    private static final int CUT = 6; // 모서리 깎는 길이

    private Ui() {
    }

    public static JLabel text(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(Colors.TEXT);
        l.setFont(Draw.font(Font.PLAIN, 13));
        return l;
    }

    public static JLabel muted(String text) {
        JLabel l = text(text);
        l.setForeground(Colors.MUTED);
        l.setFont(Draw.font(Font.PLAIN, 12));
        return l;
    }

    // 판 머리글: 금색 글자 + 마름모
    public static JLabel heading(String text) {
        JLabel l = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Draw.smooth(g0);
                int cy = getHeight() / 2;
                g.setColor(Colors.GOLD);
                g.fill(new Polygon(new int[]{0, 4, 8, 4}, new int[]{cy, cy - 4, cy, cy + 4}, 4));
                g.dispose();
                super.paintComponent(g0);
            }
        };
        l.setFont(Draw.font(Font.BOLD, 15));
        l.setForeground(Colors.GOLD);
        l.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 0));
        return l;
    }

    // ===== 버튼 =====

    public enum Style { NORMAL, PRIMARY, DANGER }

    public static JButton button(String text) {
        return styled(new JButton(text), Style.NORMAL, 14);
    }

    // 클릭 소리(ClientMain 이 정함)
    public static volatile Runnable clickSound = () -> { };

    static <T extends AbstractButton> T styled(T b, Style style, int size) {
        b.setUI(new GameButtonUI(style));
        if (b.getClientProperty("pixelarena.click") == null) { // 소리는 한 번만 붙임
            b.putClientProperty("pixelarena.click", Boolean.TRUE);
            b.addActionListener(e -> clickSound.run());
        }
        b.setFont(Draw.font(Font.BOLD, size));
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
            Graphics2D g = Draw.smooth(g0);
            int w = c.getWidth();
            int h = c.getHeight();
            boolean on = m.isSelected() || (m.isArmed() && m.isPressed());
            boolean hover = m.isRollover() && b.isEnabled();
            int lip = 3;
            int sink = on ? 2 : 0;
            Color face;
            Color edge;
            Color text;
            switch (style) {
                case PRIMARY -> {
                    face = on ? Colors.PRIMARY_ON : Colors.GOLD;
                    edge = Colors.PRIMARY_EDGE;
                    text = Colors.PRIMARY_TEXT;
                }
                case DANGER -> {
                    face = Colors.DANGER;
                    edge = Colors.DANGER_EDGE;
                    text = Colors.TEXT;
                }
                default -> {
                    face = on ? Colors.BUTTON_ON : Colors.BUTTON;
                    edge = Colors.BUTTON_EDGE;
                    text = Colors.TEXT;
                }
            }
            if (hover && !on) face = Draw.mix(face, Color.WHITE, 0.12);
            if (!b.isEnabled()) {
                face = Draw.mix(face, Colors.PANEL, 0.6);
                text = Draw.mix(text, Colors.PANEL, 0.55);
            }
            g.setColor(edge);
            g.fill(Draw.chamfer(0, sink + lip, w, h - sink - lip, 5));
            g.fill(Draw.chamfer(0, sink, w, h - sink - lip, 5));
            g.setColor(face);
            g.fill(Draw.chamfer(1, sink + 1, w - 2, h - sink - lip - 2, 4));
            g.setColor(Draw.white(style == Style.PRIMARY ? 90 : 34)); // 반사광
            g.fillRect(5, sink + 2, w - 10, 1);
            g.setFont(b.getFont());
            g.setColor(text);
            Draw.centered(g, b.getText(), 0, w, Draw.middle(g, sink, h - lip));
            g.dispose();
        }
    }

    // ===== 대화상자: 게임 판 모양, Esc = 취소, Enter = 확인 =====

    private static JDialog open; // 지금 떠 있는 대화상자

    // 떠 있는 대화상자를 취소로 닫음(예: 기권 확인 중 경기가 끝남)
    public static void closeDialog() {
        if (open != null) open.dispose();
    }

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
        d.setBackground(Draw.black(0));
        JPanel p = framed(new JPanel(new BorderLayout(0, 12)), 18);
        p.setBackground(Draw.black(0));
        p.add(heading(title), BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);
        JLabel msg = text("<html><div style='width:230px'>" + escape(message) + "</div></html>");
        msg.setFont(Draw.font(Font.PLAIN, 14));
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
        open = d;
        d.setVisible(true); // 닫힐 때까지 대기(화면 타이머는 계속)
        open = null;
        return result[0];
    }

    // 어두운 오목한 칸 + 얇은 테두리
    public static <T extends JTextField> T field(T f) {
        f.setBackground(Colors.PANEL_DEEP);
        f.setForeground(Colors.TEXT);
        f.setCaretColor(Colors.GOLD);
        f.setSelectionColor(Colors.SELECTION);
        f.setFont(Draw.font(Font.PLAIN, 16));
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Colors.LINE),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        return f;
    }

    public static <T extends JComponent> T pad(T c, int pad) {
        c.setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        return c;
    }

    // 판: 깎은 모서리 + 테두리 + 위쪽 선(테두리가 칠함)
    private static <T extends JComponent> T framed(T c, int pad) {
        c.setOpaque(false);
        c.setBorder(BorderFactory.createCompoundBorder(new FrameBorder(Colors.PANEL), BorderFactory.createEmptyBorder(pad, pad, pad, pad)));
        return c;
    }

    private static final class FrameBorder extends AbstractBorder {
        private final Color fill;

        FrameBorder(Color fill) {
            this.fill = fill;
        }

        @Override
        public void paintBorder(Component c, Graphics g0, int x, int y, int w, int h) {
            Graphics2D g = Draw.smooth(g0);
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
        g.setColor(Draw.black(90)); // 그림자
        g.fill(Draw.chamfer(x, y + 2, w, h - 2, CUT));
        g.setColor(fill);
        g.fill(Draw.chamfer(x, y, w, h - 2, CUT));
        g.setColor(Colors.LINE);
        g.draw(Draw.chamfer(x, y, w - 1, h - 3, CUT));
        g.setColor(HILITE);
        g.drawLine(x + CUT + 1, y + 1, x + w - CUT - 2, y + 1);
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
