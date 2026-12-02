package pixelarena.client;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;

// 화면 공통 색과 위젯.
public final class Ui {
    static final Color BG = new Color(28, 30, 38);
    static final Color PANEL = new Color(40, 43, 54);
    static final Color TEXT = new Color(230, 232, 238);
    static final Color MUTED = new Color(150, 155, 170);
    static final Color ACCENT = new Color(90, 160, 255);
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

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
