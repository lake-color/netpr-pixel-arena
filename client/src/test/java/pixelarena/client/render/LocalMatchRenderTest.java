package pixelarena.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pixelarena.client.input.KeyMappings;
import pixelarena.client.net.ClientSeat;
import pixelarena.client.net.Match;
import pixelarena.shared.data.GameData;
import pixelarena.shared.protocol.Message;

/**
 * 종단 간 확인: 한 프로세스(루프백 내장 서버 + 좌석 2개)로 경기를 시작하고,
 * 두 시점을 실제로 그려 각자 자기 캐릭터가 화면 아래쪽에 보이는지 픽셀로 검사한다.
 */
class LocalMatchRenderTest {
    private static final Color MY_COLOR = new Color(70, 150, 255);
    private static final Color ENEMY_COLOR = new Color(240, 90, 80);

    @Test
    void bothLocalViewsShowOwnCharacterAtBottom(@TempDir Path emptyAssets) throws Exception {
        GameData data = GameData.loadDefault();
        ClientSeat.Listener ignore = new ClientSeat.Listener() {
            @Override
            public void onSeatMessage(ClientSeat seat, Message message) {
            }

            @Override
            public void onSeatClosed(ClientSeat seat, Exception cause) {
            }
        };
        try (Match match = Match.start(data, ignore)) {
            assertEquals(2, match.seats().size());
            assertEquals(0, match.seats().get(0).slot(), "P1은 슬롯 0");
            assertEquals(1, match.seats().get(1).slot(), "P2는 슬롯 1");
            for (ClientSeat seat : match.seats()) {
                seat.send(new Message.SelectCharacter("striker"));
                seat.send(new Message.SelectCards(List.of("fireball", "lance", "spark")));
                seat.send(new Message.Ready(true));
            }
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (match.seats().stream().anyMatch(s -> s.snapshot() == null) && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            ClientSeat p1 = match.seats().get(0);
            ClientSeat p2 = match.seats().get(1);
            assertNotEquals(p1.slot(), p2.slot());

            Assets assets = new Assets(Files.createDirectories(emptyAssets));
            KeyMappings mappings = new KeyMappings();
            for (ClientSeat seat : match.seats()) {
                BufferedImage img = render(new GameView(seat, data, assets, mappings), 480, 900);
                // 눈으로 확인하고 싶을 때: PIXELARENA_RENDER_DUMP=<폴더> 로 테스트 실행
                String dump = System.getenv("PIXELARENA_RENDER_DUMP");
                if (dump != null) {
                    javax.imageio.ImageIO.write(img, "png", Path.of(dump, "view-slot" + seat.slot() + ".png").toFile());
                }
                int fieldBottom = 900 - 128;
                int[] mine = countColor(img, MY_COLOR, fieldBottom);
                int[] enemy = countColor(img, ENEMY_COLOR, fieldBottom);
                assertTrue(mine[1] > 50 && mine[0] == 0, seat.label() + ": 내 캐릭터는 아래쪽 " + mine[0] + "/" + mine[1]);
                assertTrue(enemy[0] > 50, seat.label() + ": 상대 캐릭터는 위쪽 " + enemy[0] + "/" + enemy[1]);
            }
        }
    }

    private static BufferedImage render(GameView view, int w, int h) {
        view.setSize(w, h);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        view.paint(g);
        g.dispose();
        return img;
    }

    /** 전장 영역에서 정확히 그 색인 픽셀 수를 [위쪽 절반, 아래쪽 절반]으로 센다. */
    private static int[] countColor(BufferedImage img, Color color, int fieldBottom) {
        int[] counts = new int[2];
        int rgb = color.getRGB() & 0xFFFFFF;
        for (int y = 0; y < fieldBottom; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) == rgb) {
                    counts[y < fieldBottom / 2 ? 0 : 1]++;
                }
            }
        }
        return counts;
    }
}
