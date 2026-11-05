package pixelarena.server;

import java.net.InetAddress;
import pixelarena.shared.data.GameData;
import pixelarena.shared.rules.GameRules;

/**
 * 멀티 모드 전용 서버 실행 진입점.
 *
 * <pre>./gradlew :server:run --args="7777"</pre>
 */
public final class ServerMain {
    private ServerMain() {
    }

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : GameRules.DEFAULT_PORT;
        GameServer server = new GameServer(GameData.loadDefault(), InetAddress.getByName("0.0.0.0"), port);
        server.start();
        System.out.println("Pixel Arena 서버가 포트 " + server.port() + "에서 실행 중입니다. 종료: Ctrl+C");
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        Thread.currentThread().join();
    }
}
