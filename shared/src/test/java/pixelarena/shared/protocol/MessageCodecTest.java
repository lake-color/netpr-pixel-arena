package pixelarena.shared.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import pixelarena.shared.model.GameEventType;
import pixelarena.shared.model.GameSnapshot;
import pixelarena.shared.model.LobbySlot;
import pixelarena.shared.model.PlayerSnapshot;
import pixelarena.shared.model.ProjectileSnapshot;

class MessageCodecTest {

    private static final List<Message> SAMPLES = List.of(
            new Message.Join("플레이어 1"),
            new Message.SelectCharacter("striker"),
            new Message.SelectCards(List.of("fireball", "lance", "spark")),
            new Message.Ready(true),
            new Message.Input(3, 1, 42, 0b1010_0101),
            new Message.Welcome(3, 1),
            new Message.LobbyState(3, List.of(
                    new LobbySlot(0, true, "A", "striker", List.of("fireball", "lance", "spark"), true),
                    new LobbySlot(1, false, "", "", List.of(), false))),
            new Message.GameStart(3),
            new Message.GameState(new GameSnapshot(3, 99L,
                    List.of(new PlayerSnapshot(0, "striker", 300f, 880f, 0f, -1f, 90, 100,
                            List.of("a", "b", "c", "d", "e"), List.of(0, 1, 2, 3, 4), List.of(5, 6, 7, 8, 9))),
                    List.of(new ProjectileSnapshot(7, 0, "fireball", 1f, 2f, 3f, 4f, 5f)))),
            new Message.GameEvent(3, GameEventType.HIT, 1, "fireball", 10f, 20f),
            new Message.GameResult(3, -1, "무승부"),
            new Message.Error("오류"));

    @Test
    void everyMessageRoundTripsThroughFrames() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        for (Message m : SAMPLES) {
            MessageCodec.writeFrame(out, m);
        }
        // 여러 프레임이 한 스트림에 이어져 있어도 경계대로 정확히 나뉘어야 한다.
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        for (Message expected : SAMPLES) {
            assertEquals(expected, MessageCodec.readFrame(in));
        }
        assertEquals(0, in.available());
    }

    @Test
    void rejectsOversizedFrame() {
        byte[] header = {0x7f, 0x7f, 0x7f, 0x7f};
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(header));
        assertThrows(IOException.class, () -> MessageCodec.readFrame(in));
    }

    @Test
    void rejectsUnknownType() {
        assertThrows(IOException.class, () -> MessageCodec.decode(new byte[]{(byte) 200}));
    }
}
