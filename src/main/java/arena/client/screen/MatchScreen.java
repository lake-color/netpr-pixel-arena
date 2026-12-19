package arena.client.screen;

import arena.client.App;
import arena.client.ui.Assets;
import arena.client.ui.Button;
import arena.client.ui.DrawImage;
import arena.client.ui.DrawText;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;

// 캐릭터 고르기 + 빠른 매칭: 판 그림(일러스트·얼굴·막대·기술 이름이 구워짐) + ◀ ▶ + 얼굴 누르기 + 매칭 버튼
public final class MatchScreen extends Screen {
    private final Button prev;
    private final Button next;
    private final Button queue;
    private long queuedAt = -1; // -1 = 대기 안 함

    public MatchScreen(App app) {
        super(app, 1);
        prev = button(new Rectangle(24, 352, 36, 56), "prev", () -> app.settings().nextCharacter(-1));
        next = button(new Rectangle(468, 352, 36, 56), "next", () -> app.settings().nextCharacter(1));
        queue = button(new Rectangle(124, 840, 280, 50), "queue_start", this::toggleQueue);
    }

    // 매칭 버튼: 대기 중이면 취소, 아니면 시작
    private void toggleQueue() {
        if (queued()) app.leaveQueue();
        else app.joinQueue();
    }

    // 서버가 알려 준 대기 상태
    public void onQueue(boolean waiting) {
        queuedAt = waiting ? System.currentTimeMillis() : -1;
    }

    // 매칭 진행 중
    public boolean queued() {
        return queuedAt >= 0;
    }

    // 얼굴 눌러 캐릭터 고르기
    @Override
    protected void clickAt(Point p) {
        if (app.busy()) return; // 대기열·방에서는 캐릭터 못 바꿈
        List<String> ids = app.data().characterIds();
        for (int i = 0; i < ids.size(); i++) {
            if (p.distance(178 + i * 44, 663) <= 19) app.settings().selectCharacter(ids.get(i)); // 얼굴 동그라미(반지름 19)
        }
    }

    // 대기 중이면 버튼을 취소로, 대기·방 안이면 화살표 끔
    @Override
    public void tick() {
        super.tick();
        queue.name = queued() ? "queue_cancel" : "queue_start";
        prev.enabled = !app.busy();
        next.enabled = !app.busy();
    }

    // 캐릭터 판 + 대기 시간
    @Override
    protected void draw(Graphics2D g) {
        DrawImage.at(g, "ui/main/match_" + app.settings().character() + ".png", PANEL);
        if (!queued()) return;
        long s = (System.currentTimeMillis() - queuedAt) / 1000;
        String text = String.format("상대를 찾는 중... %02d:%02d", s / 60, s % 60);
        DrawText.plain(g, text, W / 2.0, 912, Assets.font(13, false), Assets.color("sub"), DrawText.CENTER);
    }
}
