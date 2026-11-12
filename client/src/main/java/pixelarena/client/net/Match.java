package pixelarena.client.net;

import java.io.IOException;
import java.util.List;
import pixelarena.client.input.InputProfile;
import pixelarena.server.GameServer;
import pixelarena.shared.data.GameData;

/**
 * 진행 중인 한 경기(대기실 + 전투)에 대한 연결 묶음.
 *
 * <p>경기를 시작할 때 같은 프로세스에 루프백(127.0.0.1) 전용 내장 서버를 자동으로 띄우고,
 * P1·P2 좌석이 각각 TCP 소켓으로 접속한다. 판정은 서버가 하고 클라이언트는 입력 전송과 렌더링만 한다.
 */
public final class Match implements AutoCloseable {
    private final List<ClientSeat> seats;
    private final GameServer server;

    private Match(List<ClientSeat> seats, GameServer server) {
        this.seats = seats;
        this.server = server;
    }

    /** 블로킹 호출. EDT가 아닌 스레드에서 호출한다. */
    public static Match start(GameData data, ClientSeat.Listener listener) throws IOException {
        GameServer server = new GameServer(data);
        server.start();
        ClientSeat p1 = new ClientSeat(InputProfile.LOCAL_P1, "플레이어 1");
        ClientSeat p2 = new ClientSeat(InputProfile.LOCAL_P2, "플레이어 2");
        Match match = new Match(List.of(p1, p2), server);
        try {
            // P1이 슬롯 0을 받은 뒤 P2를 접속시켜 슬롯 배정 순서를 고정한다.
            p1.connect(server.port(), listener);
            p1.awaitWelcome();
            p2.connect(server.port(), listener);
            p2.awaitWelcome();
        } catch (IOException e) {
            match.close();
            throw e;
        }
        return match;
    }

    public List<ClientSeat> seats() {
        return seats;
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
        server.close();
    }
}
