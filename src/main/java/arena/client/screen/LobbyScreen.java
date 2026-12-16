package arena.client.screen;

import arena.client.App;
import arena.client.ui.Assets;
import arena.client.ui.Screen;
import java.awt.Graphics2D;
import java.awt.Rectangle;

// 로비 뼈대: 위 = 얼굴 + 닉네임 + 버튼 2개, 가운데 = 탭마다 다른 판(자식), 아래 = 탭 3개(고른 탭은 _on 그림)
public abstract class LobbyScreen extends Screen {
    private static final String[] TABS = {"tab_cards", "tab_match", "tab_rooms"};

    protected final App app;
    private final Button keys;
    private final Button sound;

    protected LobbyScreen(App app, int tab) {
        this.app = app;
        keys = button(new Rectangle(312, 18, 88, 44), "keys", app::openKeys);
        sound = button(new Rectangle(406, 18, 98, 43), "sound_on", app.settings()::toggleMuted);
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            Button tabButton = button(new Rectangle(11 + i * 170, 938, 166, 42), TABS[i], () -> app.showTab(index));
            tabButton.on = i == tab;
        }
    }

    // 판 그림(가운데)
    protected abstract String panel();

    // 판 위에 바뀌는 것
    protected abstract void drawPanel(Graphics2D g);

    @Override
    public void frame() {
        sound.name = soundButton();
        keys.enabled = !app.busy(); // 대기열·방에서는 키 설정 못 바꿈
    }

    @Override
    protected final void draw(Graphics2D g) {
        image(g, "ui/main/bg.png", 0, 0, W, H);
        image(g, "ui/main/face/" + app.settings().character() + ".png", 22, 21, 40, 40);
        text(g, app.settings().nickname(), 72, 47, Assets.font(16, true), Assets.GOLD, LEFT);
        image(g, panel(), 10, 80, 508, 850);
        drawPanel(g);
        text(g, app.toast(), W / 2.0, 72, Assets.font(12, false), Assets.GOLD, CENTER);
    }
}
