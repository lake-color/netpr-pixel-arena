package arena.client;

import arena.common.Connection;
import arena.common.Game;
import arena.common.Net;
import java.io.IOException;
import java.net.Socket;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

// 클라이언트 송수신: 접속, 보내기, 받은 메시지는 화면 스레드(EDT)로 넘김
public final class ClientNet {
    private Connection conn;

    // 실패하면 오류 글자, 성공하면 null
    public String connect(Consumer<Net.Msg> onMessage, Runnable onClose) {
        try {
            Socket socket = new Socket(System.getProperty("arena.host", Game.HOST), Game.PORT);
            socket.setTcpNoDelay(true);
            conn = new Connection(socket);
            conn.start(msg -> SwingUtilities.invokeLater(() -> onMessage.accept(msg)),
                    () -> SwingUtilities.invokeLater(onClose));
            return null;
        } catch (IOException e) {
            return "서버에 연결할 수 없습니다.";
        }
    }

    public boolean connected() {
        return conn != null;
    }

    // 보내기 (접속 전·끊긴 뒤엔 무시)
    public void send(Net.Msg msg) {
        if (conn != null) conn.send(msg);
    }

    // 끊긴 뒤: 소켓은 Connection 이 이미 닫았으니 잊기만 (다음 start 에서 새로 접속)
    public void forget() {
        conn = null;
    }
}
