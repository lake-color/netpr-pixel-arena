package pixelarena.client.net;

import java.io.IOException;
import java.util.List;
import pixelarena.client.input.InputProfile;
import pixelarena.server.GameServer;
import pixelarena.shared.data.GameData;

/**
 * 진행 중인 한 경기(대기실 + 전투)에 대한 클라이언트 측 연결 묶음.
 *
 * <p><b>로컬 모드:</b> 같은 프로세스에 루프백 전용 내장 서버를 띄우고, P1·P2 좌석이 각각 TCP로 접속한다.
 * 멀티 모드와 완전히 같은 서버 코드·프로토콜을 쓰므로 규칙 구현이 갈라지지 않는다.
 * (내장/별도 프로세스 여부는 미결정 → 임시로 내장 방식 채택. 프로그램은 여전히 1개.)
 *
 * <p><b>멀티 모드:</b> 사용자가 입력한 주소의 전용 서버에 좌석 1개로 접속한다.
 */
public final class Match implements AutoCloseable {
    private final List<ClientSeat> seats;
    private final GameServer embeddedServer;

    private Match(List<ClientSeat> seats, GameServer embeddedServer) {
        this.seats = seats;
        this.embeddedServer = embeddedServer;
    }

    /** 블로킹 호출. EDT가 아닌 스레드에서 호출한다. */
    public static Match startLocal(GameData data, ClientSeat.Listener listener) throws IOException {
        GameServer server = GameServer.embedded(data);
        server.start();
        ClientSeat p1 = new ClientSeat(InputProfile.LOCAL_P1, "플레이어 1");
        ClientSeat p2 = new ClientSeat(InputProfile.LOCAL_P2, "플레이어 2");
        Match match = new Match(List.of(p1, p2), server);
        try {
            String host = server.address().getHostAddress();
            p1.connect(host, server.port(), "플레이어 1", listener);
            p2.connect(host, server.port(), "플레이어 2", listener);
        } catch (IOException e) {
            match.close();
            throw e;
        }
        return match;
    }

    /** 블로킹 호출. EDT가 아닌 스레드에서 호출한다. */
    public static Match startMulti(String host, int port, String playerName, ClientSeat.Listener listener)
            throws IOException {
        ClientSeat seat = new ClientSeat(InputProfile.MULTI, playerName);
        Match match = new Match(List.of(seat), null);
        try {
            seat.connect(host, port, playerName, listener);
        } catch (IOException e) {
            match.close();
            throw e;
        }
        return match;
    }

    public List<ClientSeat> seats() {
        return seats;
    }

    public boolean isLocal() {
        return embeddedServer != null;
    }

    /** 모든 좌석이 결과를 받았는가. */
    public boolean allFinished() {
        return seats.stream().allMatch(s -> s.result() != null);
    }

    @Override
    public void close() {
        for (ClientSeat seat : seats) {
            seat.close();
        }
        if (embeddedServer != null) {
            embeddedServer.close();
        }
    }
}
