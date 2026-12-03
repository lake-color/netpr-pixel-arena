package pixelarena.client;

import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.KeyboardFocusManager;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import pixelarena.client.battle.BattleScreen;
import pixelarena.common.Game;
import pixelarena.common.GameData;
import pixelarena.common.Net;
import pixelarena.common.Net.Connection;
import pixelarena.common.Net.Msg;

// 클라이언트 진입점. 화면 전환(타이틀 → 메인 3탭 → 대전 → 결과)과 서버 연결을 맡는다.
// 클라이언트는 입력과 선택만 서버로 보내고, 판정은 하지 않는다.
public final class ClientMain implements Connection.Listener {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {
                // 기본 LAF
            }
            ClientMain app = new ClientMain(GameData.load(), new File("assets"));
            app.keys.useWindowsKeyState(); // 한 PC에 두 창: 포커스 없어도 대전 키를 받는다(1P/2P 키 자동)
            app.showWindow();
        });
    }

    static final String TITLE = "title";
    static final String MAIN = "main";
    static final String BATTLE = "battle";
    static final String RESULT = "result";

    public final GameData data;
    public final Keys keys = new Keys();
    private final File assetDir;
    private final Map<String, Optional<BufferedImage>> images = new HashMap<>();
    private final Map<String, Optional<Sprites>> sprites = new HashMap<>();
    private final CardLayout cards = new CardLayout();
    final JPanel root = new JPanel(cards);
    final TitleScreen title;
    final MainScreen main;
    final BattleScreen battle;
    final ResultScreen result;
    private JFrame frame;

    boolean muted;
    String nickname;               // Welcome을 받은 뒤 설정
    int wins, losses, draws;       // 이 실행에서의 전적(닉네임이 바뀌면 0부터). 저장은 후속 기능
    private Connection conn;

    // 경기 상태. 수신 스레드가 쓰고 EDT가 읽는다.
    public volatile Game.Snapshot snapshot;
    public volatile int mySlot;
    public volatile List<String> names = List.of("", "");
    public final ConcurrentLinkedQueue<Net.Event> events = new ConcurrentLinkedQueue<>();

    ClientMain(GameData data, File assetDir) {
        this.data = data;
        this.assetDir = assetDir;
        title = new TitleScreen(this);
        main = new MainScreen(this);
        battle = new BattleScreen(this);
        result = new ResultScreen(this);
        root.add(title, TITLE);
        root.add(main, MAIN);
        root.add(battle, BATTLE);
        root.add(result, RESULT);
    }

    private void showWindow() {
        frame = new JFrame("Pixel Arena [" + keys.player() + "P]");
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exit();
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                keys.clearHeld();
            }
        });
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys);
        frame.setContentPane(root);
        frame.setMinimumSize(new Dimension(400, 600));
        // 캔버스를 화면(작업표시줄 제외)에 맞춘 배율로 띄우는 크기
        root.setPreferredSize(BattleScreen.preferredWindowContent(frame.getGraphicsConfiguration()));
        frame.pack();
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
        // 창이 작업표시줄에 가리면 위로 올린다.
        java.awt.Rectangle usable = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        java.awt.Rectangle b = frame.getBounds();
        if (b.y + b.height > usable.y + usable.height) {
            frame.setLocation(b.x, Math.max(usable.y, usable.y + usable.height - b.height));
        }
    }

    void show(String screen) {
        cards.show(root, screen);
        if (frame != null) {
            String title = "Pixel Arena [" + keys.player() + "P]";
            frame.setTitle(nickname == null ? title : title + " - " + nickname);
        }
    }

    void exit() {
        if (conn != null) {
            conn.close();
        }
        if (frame != null) {
            frame.dispose();
        }
        System.exit(0);
    }

    // 효과음 자리. 음소거면 재생하지 않는다. (사운드 에셋 추가 후 구현)
    public void playSound(String name) {
        if (muted) {
            return;
        }
    }

    public BufferedImage image(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        // 없는 파일도 캐시해서 매 프레임 디스크를 다시 보지 않는다. 없으면 호출자가 임시 도형으로 그린다.
        return images.computeIfAbsent(path, p -> {
            File f = new File(assetDir, p);
            try {
                return Optional.ofNullable(f.isFile() ? ImageIO.read(f) : null);
            } catch (IOException e) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    // 캐시 없이 파일만 읽는다(백그라운드 스레드용: image()의 캐시는 화면 스레드 전용). 없거나 못 읽으면 null.
    public BufferedImage readImage(String path) {
        File f = new File(assetDir, path);
        try {
            return f.isFile() ? ImageIO.read(f) : null;
        } catch (IOException e) {
            return null;
        }
    }

    // 캐릭터 그림(characters/<id>/ 의 동작·이펙트). 없으면 null → 호출자가 임시 도형으로 그린다.
    public Sprites sprites(String characterId) {
        GameData.Character ch = data.character(characterId);
        if (ch == null) {
            return null;
        }
        return sprites.computeIfAbsent(characterId,
                id -> Optional.ofNullable(Sprites.load(assetDir, ch.art()))).orElse(null);
    }

    // ===== 서버 연결 =====

    // 타이틀에서 '시작'. 처음이면 접속하고, 이미 접속돼 있으면 닉네임만 다시 보낸다.
    void start(String nick) {
        if (conn != null) {
            conn.send(new Net.Hello(nick));
            return;
        }
        title.setBusy(true);
        new SwingWorker<Connection, Void>() {
            @Override
            protected Connection doInBackground() throws IOException {
                Socket socket = new Socket();
                socket.connect(new InetSocketAddress(Game.HOST, Game.PORT), 3000);
                return new Connection(socket);
            }

            @Override
            protected void done() {
                title.setBusy(false);
                try {
                    conn = get();
                    conn.start(ClientMain.this);
                    conn.send(new Net.Hello(nick));
                } catch (Exception e) {
                    title.showError("서버에 접속할 수 없습니다. 서버를 먼저 실행하세요. (" + Game.HOST + ":" + Game.PORT + ")");
                }
            }
        }.execute();
    }

    public void send(Msg msg) {
        if (conn != null) {
            conn.send(msg);
        }
    }

    // 수신 스레드. 매 틱 오는 상태·이벤트는 바로 저장하고, 나머지는 EDT로 넘긴다.
    @Override
    public void onMessage(Connection c, Msg msg) {
        switch (msg) {
            case Net.State s -> snapshot = s.snapshot();
            case Net.Event e -> events.add(e);
            case Net.MatchStart m -> {
                mySlot = m.slot();
                names = m.nicknames();
                snapshot = null;
                events.clear();
                SwingUtilities.invokeLater(() -> handle(m));
            }
            default -> SwingUtilities.invokeLater(() -> handle(msg));
        }
    }

    private void handle(Msg msg) {
        switch (msg) {
            case Net.Welcome w -> {
                if (!w.nickname().equals(nickname)) {
                    wins = losses = draws = 0;
                }
                nickname = w.nickname();
                main.onWelcome();
                show(MAIN);
            }
            case Net.Error e -> {
                if (nickname == null) {
                    title.showError(e.text());
                } else {
                    main.showError(e.text());
                }
            }
            case Net.QueueState q -> main.onQueue(q.queued());
            case Net.RoomList r -> main.onRoomList(r.rooms());
            case Net.RoomState r -> main.onRoomState(r);
            case Net.MatchStart m -> {
                main.onMatchStart();
                battle.start();
                show(BATTLE);
                playSound("match_start");
            }
            case Net.Result r -> {
                // 바로 넘어가지 않고 마지막 화면(쓰러지는 동작)을 보여 준 뒤 페이드아웃 → 결과 화면.
                boolean knockedOut = r.hpLeft().stream().anyMatch(hp -> hp <= 0);
                if (r.winnerSlot() < 0) {
                    draws++;
                } else if (r.winnerSlot() == mySlot) {
                    wins++;
                } else {
                    losses++;
                }
                main.updateRecord();
                battle.finish(knockedOut, () -> {
                    result.showResult(r, mySlot, names);
                    show(RESULT);
                    playSound(r.winnerSlot() == mySlot ? "win" : "lose");
                });
            }
            default -> {
                // 그 밖의 메시지는 없음
            }
        }
    }

    @Override
    public void onClosed(Connection c) {
        SwingUtilities.invokeLater(() -> {
            if (conn != c) {
                return;
            }
            conn = null;
            nickname = null;
            battle.stop();
            main.reset();
            show(TITLE);
            title.showError("서버와의 연결이 끊겼습니다.");
        });
    }

    // 결과 화면에서 메인으로 돌아갈 때.
    void backToMain() {
        main.showTab(MainScreen.MATCH);
        show(MAIN);
        send(new Net.RoomListRequest());
    }
}
