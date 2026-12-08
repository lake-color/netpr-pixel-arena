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
            ClientMain app = new ClientMain(GameData.load(), findAssets(), Settings.load());
            app.keys.useWindowsKeyState(); // 한 PC에 두 창: 포커스 없어도 대전 키를 받는다(1P/2P 키 자동)
            app.keys.decode(app.settings.get(app.keysSetting(), null));
            if (args.length > 0) { // 실행 인자로 서버 주소를 줄 수 있다: client.bat 192.168.0.10:7777
                app.title.setServer(args[0]);
            }
            app.main.cards.refresh();
            Ui.clickSound = () -> app.playSound("click");
            Thread warm = new Thread(() -> app.sound.preload("click", "hit", "hurt", "defeated", "ready", "fight",
                    "match_start", "win", "lose", "draw", "heal", "ult", "cast", "meteor", "blink", "barrier",
                    "haste", "tick"), "sound-preload"); // 처음 재생 때 멈칫하지 않게 미리 만든다
            warm.setDaemon(true);
            warm.start();
            app.showWindow();
        });
    }

    // 그림 폴더: -Dpixelarena.assets → 현재 폴더의 assets → 실행 파일(jar) 옆·위 폴더의 assets.
    // 배포 패키지에서 어디서 실행하든 그림을 찾게 한다.
    static File findAssets() {
        String prop = System.getProperty("pixelarena.assets");
        if (prop != null && !prop.isBlank()) {
            return new File(prop);
        }
        File here = new File("assets");
        if (here.isDirectory()) {
            return here;
        }
        try {
            File code = new File(ClientMain.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File dir = code.isFile() ? code.getParentFile() : code;
            for (int i = 0; i < 4 && dir != null; i++, dir = dir.getParentFile()) {
                File a = new File(dir, "assets");
                if (a.isDirectory()) {
                    return a;
                }
            }
        } catch (Exception ignored) {
            // 아래 기본값
        }
        return here;
    }

    // 실행 파일 버전(jar 의 Implementation-Version). IDE 등에서 바로 돌리면 "dev".
    static final String VERSION = java.util.Optional.ofNullable(ClientMain.class.getPackage().getImplementationVersion())
            .orElse("dev");

    static final String TITLE = "title";
    static final String MAIN = "main";
    static final String BATTLE = "battle";
    static final String RESULT = "result";

    final GameData data;
    final Settings settings;
    final Keys keys = new Keys();
    private final Sound sound;
    private final File assetDir;
    private final Map<String, Optional<BufferedImage>> images = new HashMap<>();
    private final Map<String, Optional<Sprites>> sprites = new HashMap<>();
    private final CardLayout cards = new CardLayout();
    final JPanel root = new JPanel(cards);
    final TitleScreen title;
    final MainScreen main;
    final BattleScreen battle;
    final ResultScreen result;
    final ScreenFx fx = new ScreenFx();
    private JFrame frame;
    private String current = TITLE;

    boolean muted;
    String nickname;               // Welcome을 받은 뒤 설정
    int wins, losses, draws;       // 이 실행에서의 전적(닉네임이 바뀌면 0부터). 저장은 후속 기능
    private Connection conn;

    // 경기 상태. 수신 스레드가 쓰고 EDT가 읽는다.
    volatile Game.Snapshot snapshot;
    volatile int mySlot;
    volatile List<String> names = List.of("", "");
    volatile List<String> characterIds = List.of("", "");
    final ConcurrentLinkedQueue<Net.Event> events = new ConcurrentLinkedQueue<>();

    // 테스트용: 설정을 저장하지 않는다.
    ClientMain(GameData data, File assetDir) {
        this(data, assetDir, Settings.memory());
    }

    ClientMain(GameData data, File assetDir, Settings settings) {
        this.data = data;
        this.assetDir = assetDir;
        this.settings = settings;
        this.sound = new Sound(assetDir);
        this.muted = settings.getBoolean("muted", false);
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
        frame.setGlassPane(fx);
        try { // 창·작업표시줄 아이콘
            frame.setIconImages(java.util.List.of(appIcon(16), appIcon(32), appIcon(64)));
        } catch (RuntimeException ignored) {
            // 아이콘 없이
        }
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
        if (!screen.equals(current) && frame != null) {
            fx.fadeIn(); // 화면이 바뀔 때 검은색에서 밝아진다
        }
        current = screen;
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

    // 위쪽 알림. warn = 오류(붉은 표), 아니면 안내(금색 표).
    void toast(String text, boolean warn) {
        if (frame != null) {
            fx.toast(text, warn ? Ui.WARN : Ui.GOLD);
        }
    }

    // 앱 아이콘: 진한 판 위 금색 마름모와 칼(코드로 그림, 그림 파일 없이도 같은 모양).
    static BufferedImage appIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        double k = size / 64.0;
        g.scale(k, k);
        g.setColor(new java.awt.Color(24, 22, 40));
        g.fill(Ui.chamfer(2, 2, 60, 60, 12));
        g.setColor(Ui.GOLD);
        g.setStroke(new java.awt.BasicStroke(3f));
        g.draw(Ui.chamfer(4, 4, 56, 56, 11));
        g.setColor(new java.awt.Color(70, 150, 255));
        g.fill(new java.awt.Polygon(new int[]{32, 50, 32, 14}, new int[]{12, 32, 52, 32}, 4));
        g.setColor(new java.awt.Color(240, 90, 80));
        g.fill(new java.awt.Polygon(new int[]{32, 50, 32}, new int[]{12, 32, 52}, 3));
        g.setColor(java.awt.Color.WHITE);
        g.setStroke(new java.awt.BasicStroke(4f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
        g.drawLine(22, 42, 42, 22); // 칼
        g.drawLine(20, 34, 30, 44);
        g.dispose();
        return img;
    }

    // 효과음. 음소거면 재생하지 않는다.
    void playSound(String name) {
        playSound(name, 1f);
    }

    void playSound(String name, float gain) {
        if (!muted) {
            sound.play(name, gain);
        }
    }

    void setMuted(boolean muted) {
        this.muted = muted;
        settings.put("muted", String.valueOf(muted));
    }

    // 키 설정 저장 이름. 한 PC 두 창(1P/2P)은 따로 저장한다.
    String keysSetting() {
        return "keys." + keys.player();
    }

    void saveKeys() {
        settings.put(keysSetting(), keys.encode());
    }

    BufferedImage image(String path) {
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
    BufferedImage readImage(String path) {
        File f = new File(assetDir, path);
        try {
            return f.isFile() ? ImageIO.read(f) : null;
        } catch (IOException e) {
            return null;
        }
    }

    // 캐릭터 그림(characters/<id>/ 의 동작·이펙트). 없으면 null → 호출자가 임시 도형으로 그린다.
    Sprites sprites(String characterId) {
        GameData.Character ch = data.character(characterId);
        if (ch == null) {
            return null;
        }
        return sprites.computeIfAbsent(characterId,
                id -> Optional.ofNullable(Sprites.load(assetDir, ch.art()))).orElse(null);
    }

    // ===== 서버 연결 =====

    // 타이틀에서 '시작'. 처음이면 접속하고, 이미 접속돼 있으면 닉네임만 다시 보낸다.
    void start(String nick, String server) {
        if (conn != null) {
            conn.send(new Net.Hello(nick));
            return;
        }
        String host = Game.HOST;
        int port = Game.PORT;
        String s = server == null ? "" : server.strip();
        if (!s.isEmpty()) {
            int colon = s.lastIndexOf(':');
            host = colon > 0 ? s.substring(0, colon) : s;
            if (colon > 0) {
                try {
                    port = Integer.parseInt(s.substring(colon + 1));
                } catch (NumberFormatException e) {
                    port = -1;
                }
            }
        }
        if (port <= 0 || port > 65535) {
            title.showError("서버 주소가 올바르지 않습니다. 예: 192.168.0.10 또는 192.168.0.10:7777");
            return;
        }
        settings.put("nickname", nick);
        settings.put("server", s);
        String finalHost = host;
        int finalPort = port;
        title.setBusy(true);
        new SwingWorker<Connection, Void>() {
            @Override
            protected Connection doInBackground() throws IOException {
                Socket socket = new Socket();
                socket.connect(new InetSocketAddress(finalHost, finalPort), 3000);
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
                    title.showError("서버에 접속할 수 없습니다. 서버가 켜져 있는지, 주소가 맞는지 확인하세요. ("
                            + finalHost + ":" + finalPort + ")");
                }
            }
        }.execute();
    }

    void send(Msg msg) {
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
                characterIds = m.characterIds();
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
                battle.start(m);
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
                battle.finish(knockedOut, r, () -> {
                    // 최대 체력은 캐릭터 데이터에서(마지막 상태에 숨은 상대가 빠져 있어도 맞게).
                    GameData.Character c0 = data.character(characterIds.get(0));
                    GameData.Character c1 = data.character(characterIds.get(1));
                    List<Integer> maxHps = c0 == null || c1 == null ? null : List.of(c0.maxHp(), c1.maxHp());
                    result.showResult(r, mySlot, names, maxHps);
                    show(RESULT);
                    playSound(r.winnerSlot() < 0 ? "draw" : r.winnerSlot() == mySlot ? "win" : "lose");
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
