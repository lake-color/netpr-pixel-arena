package pixelarena.shared.protocol;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import pixelarena.shared.model.GameEventType;
import pixelarena.shared.model.GameSnapshot;
import pixelarena.shared.model.LobbySlot;
import pixelarena.shared.model.PlayerSnapshot;
import pixelarena.shared.model.ProjectileSnapshot;
import pixelarena.shared.protocol.Message.Error;
import pixelarena.shared.protocol.Message.GameEvent;
import pixelarena.shared.protocol.Message.GameResult;
import pixelarena.shared.protocol.Message.GameStart;
import pixelarena.shared.protocol.Message.GameState;
import pixelarena.shared.protocol.Message.Input;
import pixelarena.shared.protocol.Message.Join;
import pixelarena.shared.protocol.Message.LobbyState;
import pixelarena.shared.protocol.Message.Ready;
import pixelarena.shared.protocol.Message.SelectCards;
import pixelarena.shared.protocol.Message.SelectCharacter;
import pixelarena.shared.protocol.Message.Welcome;

/**
 * TCP 스트림 위의 메시지 경계 정의.
 *
 * <pre>
 * 프레임 = [int32 본문 길이][본문]
 * 본문   = [uint8 메시지 타입][타입별 필드...]
 * </pre>
 * 정수/실수는 big-endian(DataOutputStream), 문자열은 modified UTF-8(writeUTF),
 * 목록은 [int32 개수][원소...] 형식이다.
 */
public final class MessageCodec {
    /** 비정상 길이로 메모리를 소진하지 않도록 프레임 최대 크기를 제한한다. */
    public static final int MAX_FRAME_BYTES = 1 << 20;

    private static final int JOIN = 1;
    private static final int SELECT_CHARACTER = 2;
    private static final int SELECT_CARDS = 3;
    private static final int READY = 4;
    private static final int INPUT = 5;
    private static final int WELCOME = 20;
    private static final int LOBBY_STATE = 21;
    private static final int GAME_START = 22;
    private static final int GAME_STATE = 23;
    private static final int GAME_EVENT = 24;
    private static final int GAME_RESULT = 25;
    private static final int ERROR = 26;

    private MessageCodec() {
    }

    public static void writeFrame(DataOutputStream out, Message message) throws IOException {
        byte[] body = encode(message);
        out.writeInt(body.length);
        out.write(body);
        out.flush();
    }

    public static Message readFrame(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length <= 0 || length > MAX_FRAME_BYTES) {
            throw new IOException("잘못된 프레임 길이: " + length);
        }
        byte[] body = new byte[length];
        in.readFully(body);
        return decode(body);
    }

    public static byte[] encode(Message message) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(64);
        DataOutputStream out = new DataOutputStream(bytes);
        switch (message) {
            case Join m -> {
                out.writeByte(JOIN);
                out.writeUTF(m.playerName());
            }
            case SelectCharacter m -> {
                out.writeByte(SELECT_CHARACTER);
                out.writeUTF(m.characterId());
            }
            case SelectCards m -> {
                out.writeByte(SELECT_CARDS);
                writeStrings(out, m.cardIds());
            }
            case Ready m -> {
                out.writeByte(READY);
                out.writeBoolean(m.ready());
            }
            case Input m -> {
                out.writeByte(INPUT);
                out.writeInt(m.sessionId());
                out.writeInt(m.slot());
                out.writeInt(m.seq());
                out.writeInt(m.heldMask());
            }
            case Welcome m -> {
                out.writeByte(WELCOME);
                out.writeInt(m.sessionId());
                out.writeInt(m.slot());
            }
            case LobbyState m -> {
                out.writeByte(LOBBY_STATE);
                out.writeInt(m.sessionId());
                out.writeInt(m.slots().size());
                for (LobbySlot s : m.slots()) {
                    out.writeInt(s.slot());
                    out.writeBoolean(s.connected());
                    out.writeUTF(s.playerName());
                    out.writeUTF(s.characterId());
                    writeStrings(out, s.cardIds());
                    out.writeBoolean(s.ready());
                }
            }
            case GameStart m -> {
                out.writeByte(GAME_START);
                out.writeInt(m.sessionId());
            }
            case GameState m -> {
                out.writeByte(GAME_STATE);
                writeSnapshot(out, m.snapshot());
            }
            case GameEvent m -> {
                out.writeByte(GAME_EVENT);
                out.writeInt(m.sessionId());
                out.writeByte(m.type().ordinal());
                out.writeInt(m.slot());
                out.writeUTF(m.abilityId());
                out.writeFloat(m.x());
                out.writeFloat(m.y());
            }
            case GameResult m -> {
                out.writeByte(GAME_RESULT);
                out.writeInt(m.sessionId());
                out.writeInt(m.winnerSlot());
                out.writeUTF(m.reason());
            }
            case Error m -> {
                out.writeByte(ERROR);
                out.writeUTF(m.text());
            }
        }
        out.flush();
        return bytes.toByteArray();
    }

    public static Message decode(byte[] body) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(body));
        int type = in.readUnsignedByte();
        Message message = switch (type) {
            case JOIN -> new Join(in.readUTF());
            case SELECT_CHARACTER -> new SelectCharacter(in.readUTF());
            case SELECT_CARDS -> new SelectCards(readStrings(in));
            case READY -> new Ready(in.readBoolean());
            case INPUT -> new Input(in.readInt(), in.readInt(), in.readInt(), in.readInt());
            case WELCOME -> new Welcome(in.readInt(), in.readInt());
            case LOBBY_STATE -> {
                int sessionId = in.readInt();
                int n = readCount(in);
                List<LobbySlot> slots = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    slots.add(new LobbySlot(in.readInt(), in.readBoolean(), in.readUTF(), in.readUTF(),
                            readStrings(in), in.readBoolean()));
                }
                yield new LobbyState(sessionId, slots);
            }
            case GAME_START -> new GameStart(in.readInt());
            case GAME_STATE -> new GameState(readSnapshot(in));
            case GAME_EVENT -> {
                int sessionId = in.readInt();
                int typeIndex = in.readUnsignedByte();
                GameEventType[] types = GameEventType.values();
                if (typeIndex >= types.length) {
                    throw new IOException("알 수 없는 이벤트 타입: " + typeIndex);
                }
                yield new GameEvent(sessionId, types[typeIndex], in.readInt(), in.readUTF(),
                        in.readFloat(), in.readFloat());
            }
            case GAME_RESULT -> new GameResult(in.readInt(), in.readInt(), in.readUTF());
            case ERROR -> new Error(in.readUTF());
            default -> throw new IOException("알 수 없는 메시지 타입: " + type);
        };
        if (in.available() > 0) {
            throw new IOException("메시지 뒤에 남은 바이트: " + in.available());
        }
        return message;
    }

    private static void writeSnapshot(DataOutputStream out, GameSnapshot s) throws IOException {
        out.writeInt(s.sessionId());
        out.writeLong(s.tick());
        out.writeInt(s.players().size());
        for (PlayerSnapshot p : s.players()) {
            out.writeInt(p.slot());
            out.writeUTF(p.characterId());
            out.writeFloat(p.x());
            out.writeFloat(p.y());
            out.writeFloat(p.facingX());
            out.writeFloat(p.facingY());
            out.writeInt(p.hp());
            out.writeInt(p.maxHp());
            writeStrings(out, p.abilityIds());
            writeInts(out, p.cooldownRemainingMs());
            writeInts(out, p.cooldownTotalMs());
        }
        out.writeInt(s.projectiles().size());
        for (ProjectileSnapshot p : s.projectiles()) {
            out.writeInt(p.id());
            out.writeInt(p.ownerSlot());
            out.writeUTF(p.skillId());
            out.writeFloat(p.x());
            out.writeFloat(p.y());
            out.writeFloat(p.vx());
            out.writeFloat(p.vy());
            out.writeFloat(p.radius());
        }
    }

    private static GameSnapshot readSnapshot(DataInputStream in) throws IOException {
        int sessionId = in.readInt();
        long tick = in.readLong();
        int playerCount = readCount(in);
        List<PlayerSnapshot> players = new ArrayList<>(playerCount);
        for (int i = 0; i < playerCount; i++) {
            players.add(new PlayerSnapshot(in.readInt(), in.readUTF(),
                    in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(),
                    in.readInt(), in.readInt(),
                    readStrings(in), readInts(in), readInts(in)));
        }
        int projectileCount = readCount(in);
        List<ProjectileSnapshot> projectiles = new ArrayList<>(projectileCount);
        for (int i = 0; i < projectileCount; i++) {
            projectiles.add(new ProjectileSnapshot(in.readInt(), in.readInt(), in.readUTF(),
                    in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()));
        }
        return new GameSnapshot(sessionId, tick, players, projectiles);
    }

    private static void writeStrings(DataOutputStream out, List<String> values) throws IOException {
        out.writeInt(values.size());
        for (String v : values) {
            out.writeUTF(v);
        }
    }

    private static List<String> readStrings(DataInputStream in) throws IOException {
        int n = readCount(in);
        List<String> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(in.readUTF());
        }
        return List.copyOf(list);
    }

    private static void writeInts(DataOutputStream out, List<Integer> values) throws IOException {
        out.writeInt(values.size());
        for (int v : values) {
            out.writeInt(v);
        }
    }

    private static List<Integer> readInts(DataInputStream in) throws IOException {
        int n = readCount(in);
        List<Integer> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(in.readInt());
        }
        return List.copyOf(list);
    }

    private static int readCount(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 10_000) {
            throw new EOFException("잘못된 목록 길이: " + n);
        }
        return n;
    }
}
