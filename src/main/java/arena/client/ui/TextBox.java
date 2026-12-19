package arena.client.ui;

import java.awt.Rectangle;
import javax.swing.BorderFactory;
import javax.swing.JTextField;

// 캔버스 위에 얹는 글자 입력 칸 (어두운 바탕, 테두리 한 줄): 캔버스 자리를 기억했다가 창 크기에 맞춰 놓임
public final class TextBox extends JTextField {
    private final Rectangle canvas; // 캔버스 좌표 자리

    public TextBox(Rectangle canvas) {
        this.canvas = canvas;
        setOpaque(true);
        setBackground(Assets.color("field_bg"));
        setForeground(Assets.color("text"));
        setCaretColor(Assets.color("text"));
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Assets.color("field_edge")),
                BorderFactory.createEmptyBorder(0, 8, 0, 8)));
    }

    // 캔버스 배율·여백에 맞춰 자리와 글꼴(칸 높이의 2/5)
    public void place(double scale, double offsetX, double offsetY) {
        Rectangle r = new Rectangle((int) (offsetX + canvas.x * scale), (int) (offsetY + canvas.y * scale),
                (int) (canvas.width * scale), (int) (canvas.height * scale));
        setBounds(r);
        setFont(Assets.font(Math.max(8, r.height * 2 / 5), false));
    }
}
