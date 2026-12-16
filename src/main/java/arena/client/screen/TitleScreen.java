package arena.client.screen;

import arena.client.App;
import arena.client.ui.Assets;
import arena.client.ui.Screen;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.swing.JTextField;

// 타이틀: 배경 그림 + 판 그림 + 닉네임 입력 칸 하나 + 시작·종료, 오른쪽 위 소리
public final class TitleScreen extends Screen {
    private final JTextField field = textField();
    private final Button sound;
    private String error = "";

    public TitleScreen(App app) {
        field.setText(app.settings().nickname());
        field.addActionListener(e -> app.start(field.getText()));
        add(field);
        button(new Rectangle(124, 684, 280, 50), "title_start", () -> app.start(field.getText()));
        button(new Rectangle(124, 744, 280, 50), "title_exit", () -> System.exit(0));
        sound = button(new Rectangle(422, 8, 98, 43), "sound_on", app.settings()::toggleMuted);
    }

    public void showError(String text) {
        error = text;
    }

    @Override
    public void frame() {
        sound.name = soundButton();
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
        imageCentered(g, "ui/title_bg.png", W / 2.0, H / 2.0, 1672.0 / H); // 원본 높이 1672 → 화면 높이
        image(g, "ui/title_panel.png", 99, 614, 330, 241);
        if (!error.isEmpty()) text(g, error, W / 2.0, 822, Assets.font(12, false), Assets.GOLD, CENTER);
    }
}
