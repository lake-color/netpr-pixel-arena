package pixelarena.client.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingConstants;

/** 화면 공통 스타일 도우미. */
final class Ui {
    static final Color BG = new Color(28, 30, 38);
    static final Color PANEL = new Color(40, 43, 54);
    static final Color TEXT = new Color(230, 232, 238);
    static final Color MUTED = new Color(150, 155, 170);
    static final Color ACCENT = new Color(90, 160, 255);
    static final Color WARN = new Color(255, 120, 100);

    private Ui() {
    }

    static JLabel title(String text, int size) {
        JLabel label = new JLabel(text, SwingConstants.CENTER);
        label.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        label.setForeground(TEXT);
        label.setAlignmentX(Component.CENTER_ALIGNMENT);
        return label;
    }

    static JLabel text(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(TEXT);
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        return label;
    }

    static JLabel muted(String text) {
        JLabel label = text(text);
        label.setForeground(MUTED);
        label.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        return label;
    }

    static JButton button(String text) {
        JButton button = new JButton(text);
        button.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        button.setFocusable(false);
        return button;
    }

    static JButton bigButton(String text) {
        JButton button = button(text);
        button.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        Dimension size = new Dimension(280, 52);
        button.setPreferredSize(size);
        button.setMaximumSize(size);
        button.setAlignmentX(Component.CENTER_ALIGNMENT);
        return button;
    }

    static <T extends JComponent> T pad(T component, int pad) {
        component.setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        return component;
    }

    /** HTML 특수문자 이스케이프(라벨에 사용자 입력/데이터를 넣을 때). */
    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
