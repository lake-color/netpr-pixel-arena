package pixelarena.client;

import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import pixelarena.client.asset.Assets;
import pixelarena.client.asset.Sound;
import pixelarena.client.battle.BattleScreen;
import pixelarena.client.screen.MainScreen;
import pixelarena.client.screen.ResultScreen;
import pixelarena.client.screen.TitleScreen;
import pixelarena.client.ui.Canvas;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.ScreenFx;
import pixelarena.client.ui.Ui;
import pixelarena.common.Connection;
import pixelarena.common.Game;
import pixelarena.common.GameData;
import pixelarena.common.Net;
import pixelarena.common.Net.Msg;

// 클라이언트 진입점
// - 화면 전환: 타이틀 → 메인(3탭) → 대전 → 결과
// - 서버 연결: Game.HOST:Game.PORT
// - 입력·선택만 보냄, 판정은 서버
public final class ClientMain implements Connection.Listener {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {
                // 기본 LAF
            }
            ClientMain app = new ClientMain(GameData.load(), findAssets(), Settings.load());
            app.keys.useWindowsKeyState(); // 포커스 없어도 대전 키 받음(1P/2P 자동)
            app.keys.decode(app.settings.get(app.keysSetting(), null));
            app.main.cards.refresh();
            Ui.clickSound = () -> app.playSound("click");
            Thread warm = new Thread(() -> app.sound.preload(), "sound-preload"); // 첫 재생 멈칫 방지
            warm.setDaemon(true);
            warm.start();
            app.showWindow();
        });
    }

    // 그림 폴더: -Dpixelarena.assets → ./assets → jar 옆·위 폴더의 assets
    static File findAssets() {
        String prop = System.getProperty("pixelarena.assets");
        if (prop != null && !prop.isBlank()) return new File(prop);
        File here = new File("assets");
        if (here.isDirectory()) return here;
        try {
            File code = new File(ClientMain.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File dir = code.isFile() ? code.getParentFile() : code;
            for (int i = 0; i < 4 && dir != null; i++, dir = dir.getParentFile()) {
                File a = new File(dir, "assets");
                if (a.isDirectory()) return a;
            }
        } catch (Exception ignored) {
        }
        return here;
    }

    // jar 의 Implementation-Version, IDE 실행이면 "dev"
    public static final String VERSION = Optional.ofNullable(ClientMain.class.getPackage().getImplementationVersion())
            .orElse("dev");

    static final String TITLE = "title";
    static final String MAIN = "main";
    static final String BATTLE = "battle";
    static final String RESULT = "result";

    public final GameData data;
    public final Settings settings;
    public final Keys keys = new Keys();
    private final Sound sound;
    public final Assets assets;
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
    public String nickname; // Welcome 뒤 설정
    public int wins, losses, draws; // 이번 실행 전적(저장 안 함)
    private Connection conn;

    // 경기 상태: 수신 스레드가 쓰고 EDT 가 읽음
    public volatile Game.Snapshot snapshot;
    public volatile int mySlot;
    public volatile List<String> names = List.of("", "");
    public volatile List<String> characterIds = List.of("", "");
    public final ConcurrentLinkedQueue<Net.Event> events = new ConcurrentLinkedQueue<>();

    ClientMain(GameData data, File assetDir, Settings settings) {
        this.data = data;
        this.assets = new Assets(data, assetDir);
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
        frame = new JFrame(windowTitle());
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
        frame.setIconImage(assets.image("ui/app_icon.png"));
        frame.setMinimumSize(new Dimension(400, 600));
        // 화면(작업표시줄 제외)에 맞춘 배율 크기
        root.setPreferredSize(Canvas.preferredWindowContent(frame.getGraphicsConfiguration(), BattleScreen.VIEW_W,
                BattleScreen.VIEW_H));
        frame.pack();
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
        // 작업표시줄에 가리면 위로
        Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        Rectangle b = frame.getBounds();
        if (b.y + b.height > usable.y + usable.height) {
            frame.setLocation(b.x, Math.max(usable.y, usable.y + usable.height - b.height));
        }
    }

    void show(String screen) {
        if (!screen.equals(current) && frame != null) fx.fadeIn(); // 화면 바뀔 때 페이드 인
        current = screen;
        cards.show(root, screen);
        if (frame != null) frame.setTitle(windowTitle());
    }

    // 창 제목: 1P/2P + 닉네임
    private String windowTitle() {
        String title = "Pixel Arena [" + keys.player() + "P]";
        return nickname == null ? title : title + " - " + nickname;
    }

    public void exit() {
        if (conn != null) conn.close();
        if (frame != null) frame.dispose();
        System.exit(0);
    }

    // 위쪽 알림(warn = 붉은 표, 아니면 금색)
    public void toast(String text, boolean warn) {
        if (frame != null) fx.toast(text, warn ? Colors.WARN : Colors.GOLD);
    }

    // 음소거면 재생 안 함
    public void playSound(String name) {
        playSound(name, 1f);
    }

    public void playSound(String name, float gain) {
        if (!muted) sound.play(name, gain);
    }

    // 우측 상단 음소거 토글(앱 전체 공통)
    public JToggleButton muteButton() {
        JToggleButton b = Ui.styled(new JToggleButton(), Ui.Style.NORMAL, 13);
        Runnable sync = () -> {
            b.setSelected(muted);
            b.setText(muted ? "소리 꺼짐" : "소리 켜짐");
        };
        b.addActionListener(e -> {
            setMuted(b.isSelected());
            sync.run();
        });
        // 다른 화면에서 바꾼 상태 맞추기
        b.addHierarchyListener(e -> sync.run());
        sync.run();
        return b;
    }

    public boolean muted() {
        return muted;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
        settings.put("muted", String.valueOf(muted));
    }

    // 키 설정 저장 이름(1P/2P 따로)
    String keysSetting() {
        return "keys." + keys.player();
    }

    public void saveKeys() {
        settings.put(keysSetting(), keys.encode());
    }

    // ===== 서버 연결 =====

    // 타이틀 '시작': 처음이면 접속, 이미 접속돼 있으면 닉네임만 다시 보냄
    public void start(String nick) {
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
                    title.showError("서버에 접속할 수 없습니다. 서버가 켜져 있는지 확인하세요.");
                }
            }
        }.execute();
    }

    public void send(Msg msg) {
        if (conn != null) conn.send(msg);
    }

    // 수신 스레드: State·Event 는 바로 저장, 나머지는 EDT 로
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
                if (!w.nickname().equals(nickname)) wins = losses = draws = 0;
                nickname = w.nickname();
                settings.put("nickname", nickname); // 서버가 받아 준 닉네임만 저장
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
                main.onQueue(false);
                battle.start(m);
                show(BATTLE);
                playSound("match_start");
            }
            case Net.Result r -> {
                // 마지막 화면(쓰러짐)을 보여 준 뒤 결과 화면
                boolean knockedOut = r.hpLeft().stream().anyMatch(hp -> hp <= 0);
                Outcome outcome = Outcome.of(r.winnerSlot(), mySlot);
                switch (outcome) {
                    case WIN -> wins++;
                    case LOSE -> losses++;
                    case DRAW -> draws++;
                }
                main.updateRecord();
                battle.finish(knockedOut, r, () -> {
                    result.showResult(r);
                    show(RESULT);
                    playSound(outcome.sound);
                });
            }
            default -> {
            }
        }
    }

    @Override
    public void onClosed(Connection c) {
        SwingUtilities.invokeLater(() -> {
            if (conn != c) return;
            conn = null;
            nickname = null;
            battle.stop();
            main.reset();
            show(TITLE);
            title.showError("서버와의 연결이 끊겼습니다.");
        });
    }

    // 결과 → 메인
    public void backToMain() {
        main.showTab(MainScreen.MATCH);
        show(MAIN);
        send(new Net.RoomListRequest());
    }
}
