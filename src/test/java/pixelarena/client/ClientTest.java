package pixelarena.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Canvas;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import org.junit.jupiter.api.Test;
import pixelarena.client.battle.BattleScreen;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.GameData;

// 클라이언트 핵심 확인
// - 키 입력: 동시 입력·짧은 탭이 빠지지 않는다
// - 시점: 1P든 2P든 내 캐릭터는 화면 아래에 그려진다
class ClientTest {
    private static final Canvas SOURCE = new Canvas();

    private static KeyEvent key(int id, int code, int location) {
        return new KeyEvent(SOURCE, id, 0, 0, code, KeyEvent.CHAR_UNDEFINED, location);
    }

    // 키 입력: 넘버패드 Enter 는 따로 구분(Num Lock 꺼진 넘버패드도), 동시 입력과 틱 사이 짧은 탭도 다 전달.
    @Test
    void 키_입력() {
        Keys.Key main = Keys.Key.from(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ENTER, KeyEvent.KEY_LOCATION_STANDARD));
        Keys.Key pad = Keys.Key.from(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_ENTER, KeyEvent.KEY_LOCATION_NUMPAD));
        assertNotEquals(main, pad);
        assertEquals("넘버패드 Enter", pad.label());
        assertEquals(Keys.Key.numpad(KeyEvent.VK_NUMPAD0),
                Keys.Key.from(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_INSERT, KeyEvent.KEY_LOCATION_NUMPAD)));

        Keys keys = new Keys();
        keys.dispatchKeyEvent(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_W, KeyEvent.KEY_LOCATION_STANDARD));
        keys.dispatchKeyEvent(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_D, KeyEvent.KEY_LOCATION_STANDARD));
        keys.dispatchKeyEvent(key(KeyEvent.KEY_PRESSED, KeyEvent.VK_J, KeyEvent.KEY_LOCATION_STANDARD));
        keys.dispatchKeyEvent(key(KeyEvent.KEY_RELEASED, KeyEvent.VK_J, KeyEvent.KEY_LOCATION_STANDARD)); // 짧은 탭
        assertEquals(Action.MOVE_UP.bit() | Action.MOVE_RIGHT.bit() | Action.SKILL_1.bit(), keys.poll());
        assertEquals(Action.MOVE_UP.bit() | Action.MOVE_RIGHT.bit(), keys.poll(), "탭은 한 번만");
        keys.clearHeld();
        assertEquals(0, keys.poll());
    }

    // 1P든 2P든 내 캐릭터는 화면 아래, 상대는 위에 그려진다.
    @Test
    void 내_캐릭터는_항상_아래에_보인다() {
        ClientMain app = new ClientMain(GameData.load(), new File("no-assets"));
        app.names = List.of("alice", "bob");
        List<String> ids = List.of("nova_basic", "fireball", "lance", "spark", "nova_ult");
        List<Integer> zero = List.of(0, 0, 0, 0, 0);
        List<Integer> total = List.of(1000, 3000, 7000, 3500, 20000);
        float cx = Game.FIELD_WIDTH / 2f;
        app.snapshot = new Game.Snapshot(1, List.of(
                new Game.PlayerView(0, "nova", cx, Game.FIELD_HEIGHT - Game.SPAWN_MARGIN, 100, 100, 0, ids, zero,
                        total, false, false),
                new Game.PlayerView(1, "nova", cx, Game.SPAWN_MARGIN, 100, 100, 0, ids, zero, total, false, false)),
                List.of(), List.of(), Game.MATCH_TIME_MS, 0, List.of());
        // 캔버스와 같은 크기 → 1배. 중앙선(캔버스 y) 위가 상대 진영, 아래가 내 진영.
        app.battle.setSize(BattleScreen.VIEW_W, BattleScreen.VIEW_H);
        int mid = BattleScreen.WALL_Y + Game.FIELD_HEIGHT / 2;
        for (int slot = 0; slot < 2; slot++) {
            app.mySlot = slot;
            BufferedImage img = new BufferedImage(BattleScreen.VIEW_W, BattleScreen.VIEW_H, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            app.battle.paint(g);
            g.dispose();
            assertTrue(count(img, Ui.MINE.getRGB(), mid, BattleScreen.ARENA_H) > 50, "슬롯 " + slot + ": 내 캐릭터는 아래쪽");
            assertEquals(0, count(img, Ui.MINE.getRGB(), 0, mid), "슬롯 " + slot + ": 위쪽에는 내 색이 없다");
            assertTrue(count(img, Ui.ENEMY.getRGB(), 0, mid) > 50, "슬롯 " + slot + ": 상대는 위쪽");
        }
        assertEquals(Game.FIELD_WIDTH - 100, BattleScreen.viewX(1, 100), 0.001);
        assertEquals(100, BattleScreen.viewX(0, 100), 0.001);
    }

    private static int count(BufferedImage img, int rgb, int fromY, int toY) {
        int n = 0;
        for (int y = fromY; y < toY; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (img.getRGB(x, y) == rgb) {
                    n++;
                }
            }
        }
        return n;
    }
}
