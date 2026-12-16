package arena.server;

import arena.common.Connection;
import arena.common.Game;
import arena.common.GameData;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

// 서버 시작: 접속을 받아 Lobby 에 넘김, 로그 한 곳
public final class Server {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private Server() {
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : Game.PORT; // 포트 없으면 기본값
        Lobby lobby = new Lobby(GameData.load()); // 게임데이터 로드

        try (ServerSocket server = new ServerSocket(port)) {
            log("서버 시작 :" + port);
            while (true) {
                Socket socket = server.accept();
                socket.setTcpNoDelay(true);
                lobby.connect(new Connection(socket));
            }
        }
    }

    public static void log(String text) {
        System.out.println("[" + LocalTime.now().format(TIME) + "] " + text);
    }
}
