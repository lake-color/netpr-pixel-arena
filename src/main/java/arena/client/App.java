package arena.client;

import arena.client.battle.BattleScreen;
import arena.client.screen.CardScreen;
import arena.client.screen.KeyPanel;
import arena.client.screen.MatchScreen;
import arena.client.screen.ResultScreen;
import arena.client.screen.RoomScreen;
import arena.client.screen.Screen;
import arena.client.screen.TitleScreen;
import arena.client.ui.Assets;
import arena.common.Connection;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

// 클라이언트 시작점이자 연결 고리
// - 화면 바꾸기
// - 서버 연결 하나: 화면 → 서버 요청은 send, 서버 메시지 → 화면은 receive
public final class App {
    private static ServerSocket firstWindowPort; // 1P 창이 꺼질 때까지 쥐고 있음 (놓으면 GC 가 닫아 다음 창도 1P 가 됨)

    private final GameData data = GameData.load();
    private final Settings settings = new Settings(data);
    private Connection conn; // 접속 전·끊긴 뒤엔 null

    private final Keys keys;
    private final JFrame frame = new JFrame("Pixel Arena");
    private final CardLayout layout = new CardLayout();
    private final JPanel root = new JPanel(layout);

    private final TitleScreen title;
    private final CardScreen cardScreen;
    private final MatchScreen matchScreen;
    private final RoomScreen roomScreen;
    private final KeyPanel keyPanel;
    private Screen current;
    private BattleScreen battle;
    private ResultScreen result;

    private String toast = "";
    private long toastUntil;

    // 화면들 만들고 창 열기, 매 프레임 tick·repaint
    private App(int player) {
        keys = new Keys(player);
        title = new TitleScreen(this);
        cardScreen = new CardScreen(this);
        matchScreen = new MatchScreen(this);
        roomScreen = new RoomScreen(this);
        keyPanel = new KeyPanel(this);
        root.add(title, "title");
        root.add(cardScreen, "cards");
        root.add(matchScreen, "match");
        root.add(roomScreen, "rooms");
        show("title", title);
        openWindow();
        new Timer(16, e -> { // 약 60fps
            current.tick();
            current.repaint();
            keyPanel.tick();
        }).start();
    }

    public static void main(String[] args) {
        System.setProperty("sun.java2d.d3d", "false"); // 윈도우 Direct3D 로 그리면 로비 판 색이 프레임마다 번쩍임
        int player = isFirstWindow() ? 0 : 1; // 첫번째 창 1P, 두번째 창 2P
        SwingUtilities.invokeLater(() -> new App(player)); // 게임 클라이언트 생성
    }

    // 한 PC 에서 창 두 개로 시험할 때: 먼저 뜬 창이 포트 7778 을 잡고 1P 가 됨 (1P,2P 키 배치가 다름)
    private static boolean isFirstWindow() {
        try {
            firstWindowPort = new ServerSocket(7778, 1, InetAddress.getLoopbackAddress());
            return true;
        } catch (IOException taken) {
            return false;
        }
    }

    // 작업표시줄을 뺀 화면 높이에 맞춘 세로 창(1P·2P 창은 조금 비켜 놓음)
    private void openWindow() {
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int h = screen.height - 40;
        frame.setContentPane(root);
        frame.getContentPane().setPreferredSize(new Dimension(h * Screen.W / Screen.H, h));
        frame.pack();
        frame.setLocation(screen.x + (screen.width - frame.getWidth()) / 2 + keys.player * 40, screen.y);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setIconImage(Assets.image("ui/app_icon.png"));
        frame.setVisible(true);
    }

    // 화면전환 및 포커스 요청
    private void show(String name, Screen s) {
        current = s;
        layout.show(root, name);
        s.requestFocusInWindow();
    }

    public GameData data() {
        return data;
    }

    public Keys keys() {
        return keys;
    }

    public Settings settings() {
        return settings;
    }

    // 매칭 대기 중, 방 안, 경기 중(키 설정 잠김)
    public boolean busy() {
        return matchScreen.queued() || roomScreen.inRoom() || battle != null;
    }

    // 잠깐 뜨는 안내 글자(3초)
    public String toast() {
        return System.currentTimeMillis() < toastUntil ? toast : "";
    }

    private void showToast(String text) {
        toast = text;
        toastUntil = System.currentTimeMillis() + 3000;
    }

    // 서버에 접속(끊겨 있으면 새로)하고 닉네임 보내기
    public void start(String name) {
        if (conn == null && !connect()) return;
        send(new Net.Hello(name));
    }

    // 소켓 열고 송수신 시작: 받은 메시지·끊김은 화면 스레드(EDT)로 넘김
    private boolean connect() {
        try {
            Socket socket = new Socket(System.getProperty("arena.host", Game.HOST), Game.PORT);
            socket.setTcpNoDelay(true);
            conn = new Connection(socket);
            conn.start(msg -> SwingUtilities.invokeLater(() -> receive(msg)),
                    () -> SwingUtilities.invokeLater(this::disconnected));
            return true;
        } catch (IOException e) {
            title.showError("서버에 연결할 수 없습니다.");
            return false;
        }
    }

    // 서버로 보내기 (접속 전·끊긴 뒤엔 무시)
    private void send(Net.Msg msg) {
        if (conn != null) conn.send(msg);
    }

    // 아래 탭: 0 카드, 1 매칭, 2 방
    public void showTab(int tab) {
        if (tab == 0) show("cards", cardScreen);
        if (tab == 1) show("match", matchScreen);
        if (tab == 2) {
            show("rooms", roomScreen);
            refreshRooms();
        }
    }

    // 키 설정 창
    public void openKeys() {
        keyPanel.open(current);
    }

    // 화면 → 서버 요청 (매칭·방)
    public void joinQueue() {
        if (keysOk()) send(new Net.QueueJoin(settings.loadout()));
    }

    public void leaveQueue() {
        send(new Net.QueueLeave());
    }

    public void refreshRooms() {
        send(new Net.RoomListRequest());
    }

    public void createRoom(String name) {
        if (keysOk()) send(new Net.RoomCreate(name, settings.loadout()));
    }

    public void joinRoom(int id) {
        if (keysOk()) send(new Net.RoomJoin(id, settings.loadout()));
    }

    public void setReady(boolean ready) {
        send(new Net.RoomReady(ready));
    }

    public void leaveRoom() {
        send(new Net.RoomLeave());
    }

    // 대전 화면 → 서버 (키 입력, 기권)
    public void sendKeys(int pressed) {
        send(new Net.Input(pressed));
    }

    public void surrender() {
        send(new Net.Surrender());
    }

    // 같은 키를 두 행동에 쓰면 매칭·입장 막음
    private boolean keysOk() {
        if (!keys.anyDuplicated()) return true;
        showToast("같은 키를 두 행동에 쓰고 있습니다. 키 설정을 고쳐 주세요.");
        return false;
    }

    // 대전 끝 연출이 끝나면 대전 화면이 부름
    public void showResult(Net.MatchStart start, Net.Result r) {
        root.remove(battle);
        battle = null;
        result = new ResultScreen(this, start, r);
        root.add(result, "result");
        show("result", result);
    }

    // 결과 화면 → 로비 매칭 탭
    public void backToLobby() {
        root.remove(result);
        result = null;
        showTab(1);
    }

    // 서버 메시지 → 화면 (EDT 에서 불림)
    private void receive(Net.Msg msg) {
        switch (msg) {
            case Net.Welcome w -> {
                settings.saveNickname(w.nickname());
                showTab(1);
            }
            case Net.Error e -> {
                if (current == title) title.showError(e.text());
                else showToast(e.text());
            }
            case Net.Queued q -> matchScreen.onQueue(q.waiting());
            case Net.RoomList r -> roomScreen.onRoomList(r.rooms());
            case Net.Room r -> {
                roomScreen.onRoomState(r.room());
                if (r.room() == null) refreshRooms();
            }
            case Net.MatchStart m -> { // 경기 시작 = 대기열·방 끝
                matchScreen.onQueue(false);
                roomScreen.onRoomState(null);
                battle = new BattleScreen(this, m);
                root.add(battle, "battle");
                show("battle", battle);
                Assets.play("match_start");
            }
            case Net.State s -> battle.onState(s);
            case Net.Result r -> battle.onResult(r);
            default -> {
                // 나머지는 클라이언트가 보내는 메시지
            }
        }
    }

    // 끊긴 뒤: 소켓은 Connection 이 이미 닫음, 다음 start 에서 새로 접속
    private void disconnected() {
        conn = null;
        matchScreen.onQueue(false);
        roomScreen.onRoomState(null);
        if (battle != null) root.remove(battle);
        if (result != null) root.remove(result);
        battle = null;
        result = null;
        title.showError("서버와 연결이 끊겼습니다.");
        show("title", title);
    }
}
