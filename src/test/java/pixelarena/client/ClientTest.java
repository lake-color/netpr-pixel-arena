package pixelarena.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Canvas;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import pixelarena.common.Game;
import pixelarena.common.Game.Action;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 클라이언트 확인: 키 설정·입력, 효과음, 그리고 창을 띄우지 않고 화면을 그려 본다.
class ClientTest {
    private static final Canvas SOURCE = new Canvas();

    private static KeyEvent key(int id, int code, int location) {
        return new KeyEvent(SOURCE, id, 0, 0, code, KeyEvent.CHAR_UNDEFINED, location);
    }

    // 키 설정: 기본은 WASD + J K L + H, 겹치면 표시·초기화, 저장했다 불러와도 같고 깨진 항목은 무시.
    @Test
    void 키_설정() {
        Keys keys = new Keys();
        Action[] order = {Action.MOVE_UP, Action.MOVE_LEFT, Action.MOVE_DOWN, Action.MOVE_RIGHT,
                Action.SKILL_1, Action.SKILL_2, Action.SKILL_3, Action.ULTIMATE};
        int[] defaults = {KeyEvent.VK_W, KeyEvent.VK_A, KeyEvent.VK_S, KeyEvent.VK_D,
                KeyEvent.VK_J, KeyEvent.VK_K, KeyEvent.VK_L, KeyEvent.VK_H};
        for (int i = 0; i < order.length; i++) {
            assertEquals(Keys.Key.of(defaults[i]), keys.get(order[i]));
        }
        keys.set(Action.SKILL_1, Keys.Key.of(KeyEvent.VK_K));
        assertEquals(Set.of(Action.SKILL_1, Action.SKILL_2), keys.conflicts(), "같은 키 두 곳");
        keys.reset();
        assertTrue(keys.conflicts().isEmpty());

        keys.set(Action.SKILL_1, Keys.Key.numpad(KeyEvent.VK_NUMPAD1));
        Keys other = new Keys();
        other.decode(keys.encode() + ",NOT_AN_ACTION=1:1,SKILL_2=x");
        assertEquals(Keys.Key.numpad(KeyEvent.VK_NUMPAD1), other.get(Action.SKILL_1));
        assertEquals(Keys.Key.of(KeyEvent.VK_K), other.get(Action.SKILL_2), "잘못된 항목은 건너뛴다");
        assertEquals("Num1", other.shortLabel(Action.SKILL_1));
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

    // 소리 파일이 없어도 모든 효과음을 코드로 만들어 낸다(너무 작거나 크지 않고, 끝이 툭 끊기지 않게).
    @Test
    void 모든_효과음이_만들어진다() {
        for (String name : SoundBank.NAMES) {
            float[] s = SoundBank.make(name);
            assertTrue(s.length > 0, name);
            float peak = 0;
            for (float v : s) {
                assertTrue(Float.isFinite(v), name);
                peak = Math.max(peak, Math.abs(v));
            }
            assertTrue(peak > 0.1f && peak <= 1f, name + " 크기 " + peak);
            assertTrue(Math.abs(s[s.length - 1]) < 0.01f, name + " 끝이 0으로 모인다");
        }
        assertEquals(null, SoundBank.make("없는 소리"));
    }

    // 메인·제목·결과 화면이 서버 메시지(방 목록, 방 상태, 결과 등)를 받아도 오류 없이 갱신된다.
    @Test
    void 화면들이_서버_메시지에_반응한다() {
        ClientMain app = new ClientMain(GameData.load(), new File("no-assets"));
        app.nickname = "alice";
        app.main.onWelcome();
        assertNotNull(app.main.loadout());
        assertEquals(null, app.data.validate(app.main.loadout()), "기본 선택으로 바로 시작할 수 있다");
        app.main.onRoomList(List.of(new Net.RoomInfo(1, "방", "bob", 1)));
        app.main.onQueue(true);
        app.main.onQueue(false);
        app.main.onRoomState(new Net.RoomState(1, "방", List.of(new Net.RoomMember("alice", "nova", false)),
                Game.RANDOM_ARENA));
        app.main.onRoomState(new Net.RoomState(1, "방", List.of(new Net.RoomMember("bob", "nova", false),
                new Net.RoomMember("alice", "nova", true)), "frost_citadel"));
        app.main.onRoomState(Net.RoomState.NONE);
        app.main.showError("오류");
        for (String tab : List.of(MainScreen.CARDS, MainScreen.MATCH, MainScreen.ROOMS)) {
            app.main.showTab(tab);
        }
        app.main.keySettings.cancelCapture();
        app.title.showError("오류");
        app.result.showResult(new Net.Result(0, "체력 0으로 쓰러짐", List.of(100, 30), List.of(70, 0)), 0, List.of("alice", "bob"), List.of("nova", "ryuheon"));
        app.result.showResult(new Net.Result(-1, "동시에 쓰러짐", List.of(100, 100), List.of(0, 0)), 1, List.of("alice", "bob"), List.of("nova", "ryuheon"));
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
                new Game.PlayerView(0, "nova", cx, Game.FIELD_HEIGHT - Game.SPAWN_MARGIN, 0, -1, 100, 100, 0, ids, zero,
                        total, false, false),
                new Game.PlayerView(1, "nova", cx, Game.SPAWN_MARGIN, 0, 1, 100, 100, 0, ids, zero, total, false, false)),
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

    // 모든 이펙트 종류를 진행도 처음·중간·끝에서 그려도 오류가 없다(그림이 있을 때와 없을 때 모두).
    @Test
    void 모든_이펙트를_그릴_수_있다() {
        for (String assets : List.of("assets", "no-assets")) {
            ClientMain app = new ClientMain(GameData.load(), new File(assets));
            float cx = Game.FIELD_WIDTH / 2f;
            List<Game.EffectView> effects = new ArrayList<>();
            for (Game.EffectKind kind : Game.EffectKind.values()) {
                float size = kind == Game.EffectKind.PERSEPHONE_NIGHT ? 0.5f : 20; // 밤은 size = 밝기 0~1
                for (int owner = 0; owner < 2; owner++) {
                    for (float t : new float[]{0f, 0.5f, 0.99f}) {
                        effects.add(new Game.EffectView(kind, owner, cx, 100, cx + 40, Game.FIELD_HEIGHT - 100, size, t));
                    }
                }
            }
            List<Integer> five = List.of(0, 0, 0, 0, 0);
            app.snapshot = new Game.Snapshot(1, List.of(
                    new Game.PlayerView(0, "nova", cx, Game.FIELD_HEIGHT - Game.SPAWN_MARGIN, 0, -1, 100, 100, 0,
                            List.of("nova_basic", "fireball", "lance", "spark", "nova_ult"), five, five, false, false),
                    new Game.PlayerView(1, "persephone", cx, Game.SPAWN_MARGIN, 0, 1, 100, 100, 0,
                            List.of("persephone_basic", "fireball", "lance", "spark", "persephone_ult"), five, five,
                            false, false)),
                    List.of(), effects, Game.MATCH_TIME_MS, 0, List.of());
            app.battle.setSize(BattleScreen.VIEW_W, BattleScreen.VIEW_H);
            for (int slot = 0; slot < 2; slot++) {
                app.mySlot = slot;
                BufferedImage img = new BufferedImage(BattleScreen.VIEW_W, BattleScreen.VIEW_H, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                app.battle.paint(g);
                g.dispose();
            }
        }
    }

    // 정수배로 화면을 충분히 채우면 정수배, 아니면 꽉 차는 소수배.
    @Test
    void 화면_배율() {
        assertEquals(2.0, BattleScreen.pixelScale(2560, 1468), 1e-9); // 2560×1600 노트북(150%) 작업표시줄 제외
        assertEquals(1000 / 720.0, BattleScreen.pixelScale(1920, 1000), 1e-9); // 1920×1080 데스크탑 → 약 1.39
        assertEquals(1.0, BattleScreen.pixelScale(BattleScreen.VIEW_W, BattleScreen.VIEW_H), 1e-9);
        assertEquals(0.5, BattleScreen.pixelScale(BattleScreen.VIEW_W / 2, BattleScreen.VIEW_H / 2), 1e-9);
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
