package pixelarena.client.screen;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.List;
import javax.swing.Timer;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Button;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 2번 탭: 캐릭터 선택 + 빠른 매칭
// - 캐릭터마다 구운 화면 한 장(assets/ui/main/match_<id>.png: 일러스트·얼굴 줄·능력치)
// - 코드: ◀ ▶ · 매칭 버튼, 대기 시간 글자, 누를 자리
final class MatchTab extends Tab {
    private static final Rectangle ILLUST = new Rectangle(66, 124, 396, 512); // 눌러도 이전·다음
    // 얼굴 줄: 지름 34, 사이 10, 줄 높이 44
    private static final int FACE_X = 159;
    private static final int FACE_Y = 644;
    private static final int FACE_D = 34;
    private static final int FACE_STEP = 44;
    private static final int FACE_ROW_H = 44;

    private final List<GameData.Character> characters;
    private int characterIndex;
    private final Button prev = new Button("prev", 24, 352, 36, 56, () -> showCharacter(characterIndex - 1));
    private final Button next = new Button("next", 468, 352, 36, 56, () -> showCharacter(characterIndex + 1));
    private final Button queueButton = new Button("queue_start", 124, 840, 280, 50, this::toggleQueue);
    private final Timer queueTimer;
    private long queuedAt;
    private boolean queued;
    boolean locked; // 매칭·방 안: 변경 불가

    MatchTab(ClientMain app, MainScreen screen) {
        super(app, screen);
        this.characters = app.data.characters();
        queueTimer = new Timer(500, e -> screen.repaint());
        int saved = 0;
        for (int i = 0; i < characters.size(); i++) {
            if (characters.get(i).id().equals(app.settings.get("character", ""))) saved = i;
        }
        showCharacter(saved);
    }

    @Override
    List<Button> buttons() {
        prev.enabled = !locked;
        next.enabled = !locked;
        return List.of(prev, next, queueButton);
    }

    private void toggleQueue() {
        if (queued) {
            app.send(new Net.QueueLeave());
            return;
        }
        Loadout l = screen.readyLoadout();
        if (l != null) app.send(new Net.QueueJoin(l));
    }

    // 얼굴 줄에서 누른 칸, 없으면 -1
    private int faceAt(int x, int y) {
        int rel = x - FACE_X;
        if (y < FACE_Y || y >= FACE_Y + FACE_ROW_H || rel < 0) return -1;
        int i = rel / FACE_STEP;
        return i < characters.size() && rel % FACE_STEP < FACE_D ? i : -1;
    }

    @Override
    boolean move(int x, int y) {
        return faceAt(x, y) >= 0;
    }

    @Override
    void press(int x, int y, int clicks) {
        if (locked) return;
        int face = faceAt(x, y);
        if (face >= 0) {
            showCharacter(face);
        } else if (ILLUST.contains(x, y)) {
            showCharacter(characterIndex + (x < ILLUST.getCenterX() ? -1 : 1));
        }
    }

    @Override
    void draw(Graphics2D g) {
        background(g, "match_" + character().id());
        if (!queued) return;
        long sec = (System.currentTimeMillis() - queuedAt) / 1000;
        String dots = ".".repeat((int) (System.currentTimeMillis() / 500 % 3) + 1);
        String s = String.format("상대를 찾는 중%-3s  %02d:%02d", dots, sec / 60, sec % 60);
        g.setFont(Ui.font(Font.BOLD, 14));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Colors.GOLD);
        g.drawString(s, 264 - fm.stringWidth(s) / 2, 896 + (20 - fm.getHeight()) / 2 + fm.getAscent());
    }

    private void showCharacter(int index) {
        int n = characters.size();
        characterIndex = (index % n + n) % n;
        app.settings.put("character", characters.get(characterIndex).id());
        screen.repaint();
    }

    void onQueue(boolean queued) {
        this.queued = queued;
        queueButton.name = queued ? "queue_cancel" : "queue_start";
        if (queued) {
            queuedAt = System.currentTimeMillis();
            queueTimer.start();
        } else {
            queueTimer.stop();
        }
        screen.repaint();
    }

    boolean queued() {
        return queued;
    }

    GameData.Character character() {
        return characters.get(characterIndex);
    }
}
