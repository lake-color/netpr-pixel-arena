package pixelarena.client.ui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pixelarena.client.input.KeyMappings;
import pixelarena.client.input.KeyboardState;
import pixelarena.client.net.ClientSeat;
import pixelarena.client.net.Match;
import pixelarena.client.render.Assets;
import pixelarena.shared.data.GameData;
import pixelarena.shared.protocol.Message;

/** 헤드리스에서 만들 수 있는 화면 패널이 예외 없이 구성되는지 확인한다(JFrame 제외). */
class UiSmokeTest {

    @Test
    void panelsConstructWithoutErrors(@TempDir Path assetsDir) throws Exception {
        GameData data = GameData.loadDefault();
        KeyMappings mappings = new KeyMappings();
        ClientSeat.Listener ignore = new ClientSeat.Listener() {
            @Override
            public void onSeatMessage(ClientSeat seat, Message message) {
            }

            @Override
            public void onSeatClosed(ClientSeat seat, Exception cause) {
            }
        };
        assertDoesNotThrow(() -> new MainMenuPanel(() -> { }, () -> { }, () -> { }, () -> { }));
        assertDoesNotThrow(() -> new ConnectPanel((h, p, n) -> { }, () -> { }));
        assertDoesNotThrow(() -> new SettingsPanel(mappings, () -> { }).refresh());
        try (Match match = Match.startLocal(data, ignore)) {
            assertDoesNotThrow(() -> new LobbyScreen(match, data, mappings, () -> { }).refresh());
            assertDoesNotThrow(() -> new GameScreen(match, data, new Assets(assetsDir), mappings,
                    new KeyboardState(), () -> { }));
        }
    }
}
