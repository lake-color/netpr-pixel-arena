package pixelarena.client.screen;

import java.awt.Graphics2D;
import java.util.List;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Draw;
import pixelarena.client.ui.Button;

// 메인 화면 가운데 판 하나(카드 / 캐릭터·매칭 / 방)
// - 바탕 = 구운 그림(assets/ui/main/), 그 위에 바뀌는 글자·상태만 그림
// - 좌표는 모두 메인 캔버스(528×990) 기준
abstract class Tab {
    // 가운데 판 자리(구운 판 그림 크기)
    static final int X = 10;
    static final int Y = 80;
    static final int W = 508;
    static final int H = 850;

    final ClientMain app;
    final MainScreen screen;

    Tab(ClientMain app, MainScreen screen) {
        this.app = app;
        this.screen = screen;
    }

    abstract void draw(Graphics2D g);

    // 지금 보이는 버튼
    abstract List<Button> buttons();

    // 버튼 밖 누름
    void press(int x, int y, int clicks) {
    }

    // 버튼 밖 마우스 위치, 누를 수 있는 곳이면 true(손 모양 커서)
    boolean move(int x, int y) {
        return false;
    }

    void wheel(int x, int y, int notches) {
    }

    // 판 바탕 그림
    void background(Graphics2D g, String name) {
        Draw.drawImage(g, app.assets.image("ui/main/" + name + ".png"), X, Y, W, H, false);
    }
}
