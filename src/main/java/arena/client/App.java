package arena.client;

import arena.client.battle.BattleScreen;
import arena.client.screen.CardScreen;
import arena.client.screen.KeyPanel;
import arena.client.screen.MatchScreen;
import arena.client.screen.ResultScreen;
import arena.client.screen.RoomScreen;
import arena.client.screen.TitleScreen;
import arena.client.ui.Assets;
import arena.client.ui.Screen;
import arena.common.Game;
import arena.common.GameData;
import arena.common.Net;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

// 클라이언트 시작점이자 연결 고리
// - 내 설정(닉네임·캐릭터·덱) 저장
// - 화면 바꾸기
// - 화면 → 서버 요청, 서버 메시지 → 화면
public final class App {
    private final GameData data = GameData.load();
    private final Preferences prefs = Preferences.userNodeForPackage(App.class);
    private final ClientNet net = new ClientNet();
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

    private String nickname;
    private String character;
    private List<String> deck;
    private String toast = "";
    private long toastUntil;

    private App(int player) {
        keys = new Keys(player);
        loadSettings();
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
            current.frame();
            current.repaint();
        }).start();
    }

    public static void main(String[] args) {
        int player = isFirstWindow() ? 0 : 1;
        SwingUtilities.invokeLater(() -> new App(player));
    }

    // 한 PC 에서 창 두 개로 시험할 때: 먼저 뜬 창이 포트 7778 을 잡고 1P 가 됨(키 배치가 다름)
    private static boolean isFirstWindow() {
        try {
            new ServerSocket(7778, 1, InetAddress.getLoopbackAddress());
            return true;
        } catch (IOException taken) {
            return false;
        }
    }

    // 저장된 값이 없거나 잘못됐으면 기본값(첫 캐릭터, 카드 앞 3장)
    private void loadSettings() {
        nickname = prefs.get("nickname", "");
        character = prefs.get("character", "");
        if (data.character(character) == null) character = data.characterIds().get(0);
        deck = new ArrayList<>(Arrays.asList(prefs.get("deck", "").split(",")));
        if (data.validate(new Net.Loadout(character, deck)) != null) deck = new ArrayList<>(data.cardIds().subList(0, Game.CARD_SLOTS));
        Assets.setMuted(prefs.getBoolean("muted", false));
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
        try {
            frame.setIconImage(ImageIO.read(new File("assets/ui/app_icon.png")));
        } catch (IOException noIcon) {
            // 기본 아이콘
        }
        frame.setVisible(true);
    }

    private void show(String name, Screen s) {
        current = s;
        layout.show(root, name);
        s.requestFocusInWindow();
    }

    // ===== 화면이 읽는 값 =====

    public GameData data() {
        return data;
    }

    public Keys keys() {
        return keys;
    }

    public String nickname() {
        return nickname;
    }

    public String character() {
        return character;
    }

    public List<String> deck() {
        return deck;
    }

    // 매칭 대기 중이거나 방 안(키 설정 잠김)
    public boolean busy() {
        return matchScreen.queued() || roomScreen.inRoom();
    }

    // 잠깐 뜨는 안내 글자(3초)
    public String toast() {
        return System.currentTimeMillis() < toastUntil ? toast : "";
    }

    private void showToast(String text) {
        toast = text;
        toastUntil = System.currentTimeMillis() + 3000;
    }

    // ===== 화면 → 설정·요청 =====

    // 제목 화면 '시작': 처음이면 접속부터
    public void start(String name) {
        if (!net.connected()) {
            String error = net.connect(this::receive, this::disconnected);
            if (error != null) {
                title.showError(error);
                return;
            }
        }
        net.send(new Net.Hello(name));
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

    public void openKeys() {
        keyPanel.open(current);
    }

    public void toggleMuted() {
        Assets.setMuted(!Assets.muted());
        prefs.putBoolean("muted", Assets.muted());
    }

    public void selectCharacter(String id) {
        character = id;
        prefs.put("character", character);
    }

    // 화살표: step = -1 이전, +1 다음
    public void nextCharacter(int step) {
        List<String> ids = data.characterIds();
        selectCharacter(ids.get(Math.floorMod(ids.indexOf(character) + step, ids.size())));
    }

    public void saveDeck() {
        prefs.put("deck", String.join(",", deck));
    }

    public void joinQueue() {
        if (keysOk()) net.send(new Net.QueueJoin(loadout()));
    }

    public void leaveQueue() {
        net.send(new Net.QueueLeave());
    }

    public void refreshRooms() {
        net.send(new Net.RoomListRequest());
    }

    public void createRoom(String name) {
        if (keysOk()) net.send(new Net.RoomCreate(name, loadout()));
    }

    public void joinRoom(int id) {
        if (keysOk()) net.send(new Net.RoomJoin(id, loadout()));
    }

    public void toggleReady() {
        net.send(new Net.RoomReady(!roomScreen.ready()));
    }

    public void leaveRoom() {
        net.send(new Net.RoomLeave());
    }

    // 대전 화면이 보내는 것(키 입력, 기권)
    public void send(Net.Msg msg) {
        net.send(msg);
    }

    private Net.Loadout loadout() {
        return new Net.Loadout(character, List.copyOf(deck));
    }

    // 같은 키를 두 행동에 쓰면 매칭·입장 막음
    private boolean keysOk() {
        if (!keys.anyDuplicated()) return true;
        showToast("같은 키를 두 행동에 쓰고 있습니다. 키 설정을 고쳐 주세요.");
        return false;
    }

    // 대전 끝 연출이 끝나면 대전 화면이 부름
    public void showResult(Net.MatchStart start, Net.Result r) {
        if (battle == null) return;
        root.remove(battle);
        battle = null;
        result = new ResultScreen(this, start, r);
        root.add(result, "result");
        show("result", result);
    }

    public void backToLobby() {
        if (result != null) root.remove(result);
        result = null;
        showTab(1);
    }

    // ===== 서버 → 화면 =====

    private void receive(Net.Msg msg) {
        switch (msg) {
            case Net.Welcome w -> {
                nickname = w.nickname();
                prefs.put("nickname", nickname);
                showTab(1);
            }
            case Net.Error e -> {
                if (current == title) title.showError(e.text());
                else showToast(e.text());
            }
            case Net.Queued q -> {
                matchScreen.onQueue(q.waiting());
                keyPanel.refresh();
            }
            case Net.RoomList r -> roomScreen.onRoomList(r.rooms());
            case Net.Room r -> {
                roomScreen.onRoomState(r.room());
                keyPanel.refresh();
                if (r.room() == null) refreshRooms();
            }
            case Net.MatchStart m -> {
                matchScreen.onQueue(false);
                battle = new BattleScreen(this, m);
                root.add(battle, "battle");
                show("battle", battle);
                Assets.play("match_start");
            }
            case Net.State s -> {
                if (battle != null) battle.onState(s.snapshot());
            }
            case Net.Event e -> {
                if (battle != null) battle.onEvent(e);
            }
            case Net.Result r -> {
                if (battle != null) battle.onResult(r);
            }
            default -> {
                // 나머지는 클라이언트가 보내는 메시지
            }
        }
    }

    private void disconnected() {
        net.close();
        matchScreen.onQueue(false);
        roomScreen.onRoomState(null);
        if (battle != null) root.remove(battle);
        battle = null;
        title.showError("서버와 연결이 끊겼습니다.");
        show("title", title);
    }
}
