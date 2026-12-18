package arena.client.screen;

import arena.client.App;
import arena.client.ui.Assets;
import arena.client.ui.Draw;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.swing.JTextField;

// 타이틀: 배경 그림 + 판 그림 + 닉네임 입력 칸 하나 + 시작·종료, 오른쪽 위 소리
public final class TitleScreen extends Screen {
    private final JTextField field = textField();
    private String error = "";

    public TitleScreen(App app) {
        super(app, -1);
        field.setText(app.settings().nickname());
        field.addActionListener(e -> app.start(field.getText()));
        add(field);
        button(new Rectangle(124, 684, 280, 50), "title_start", () -> app.start(field.getText()));
        button(new Rectangle(124, 744, 280, 50), "title_exit", () -> System.exit(0));
        sound(new Rectangle(422, 8, 98, 43));
    }

    public void showError(String text) {
        error = text;
    }

    // 창 크기에 따라 화면 수정
    @Override
    public void doLayout() {
        Rectangle r = toWindow(new Rectangle(202, 632, 174, 35));
        field.setBounds(r);
        field.setFont(Assets.font(Math.max(8, r.height * 2 / 5), false));
    }

    @Override
    protected void draw(Graphics2D g) {
        Draw.image(g, "ui/title_bg.png", -14, 0, 557, H); // 원본 940×1672 비율 그대로 화면 높이에 맞춤 (양옆 조금 잘림)
        Draw.image(g, "ui/title_panel.png", 99, 614, 330, 241);
        if (!error.isEmpty()) Draw.text(g, error, W / 2.0, 822, Assets.font(12, false), Assets.color("gold"), Draw.CENTER);
    }
}
