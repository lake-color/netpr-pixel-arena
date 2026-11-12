package pixelarena.client.ui;

import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import pixelarena.client.input.KeyMappings;
import pixelarena.client.input.KeyboardState;
import pixelarena.client.net.ClientSeat;
import pixelarena.client.net.Match;
import pixelarena.client.render.Assets;
import pixelarena.shared.data.GameData;
import pixelarena.shared.protocol.Message;

/**
 * 메인 창. 화면 전환(메뉴 → 키 설정 / 대기실 → 전투)과 내장 서버 메시지 라우팅을 맡는다.
 * 모든 메서드는 EDT에서 실행된다.
 */
public final class AppFrame extends JFrame implements ClientSeat.Listener {
    private static final String MENU = "menu";
    private static final String SETTINGS = "settings";
    private static final String LOBBY = "lobby";
    private static final String GAME = "game";

    private final GameData data;
    private final Assets assets;
    private final KeyMappings mappings = new KeyMappings();
    private final KeyboardState keyboard = new KeyboardState();

    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final SettingsPanel settings;

    private Match match;
    private LobbyScreen lobby;
    private GameScreen game;
    private final Set<ClientSeat> startedSeats = new HashSet<>();
    private boolean busy;

    public AppFrame(GameData data, Assets assets) {
        super("Pixel Arena");
        this.data = data;
        this.assets = assets;
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exit();
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                keyboard.clear();
            }
        });
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keyboard);

        settings = new SettingsPanel(mappings, this::showMenu);
        root.add(new MainMenuPanel(this::startMatch, this::showSettings, this::exit), MENU);
        root.add(settings, SETTINGS);
        setContentPane(root);
        setMinimumSize(new Dimension(640, 640));
        resizeTo(960, 760);
        setLocationRelativeTo(null);
    }

    // ===== 화면 전환 =====

    private void showMenu() {
        settings.onHide();
        cards.show(root, MENU);
    }

    private void showSettings() {
        settings.refresh();
        cards.show(root, SETTINGS);
    }

    private void startMatch() {
        if (busy) {
            return;
        }
        if (!mappings.conflicts().isEmpty()) {
            JOptionPane.showMessageDialog(this, "플레이어 키 설정에 충돌이 있습니다. 키 설정에서 고쳐 주세요.",
                    "키 충돌", JOptionPane.WARNING_MESSAGE);
            showSettings();
            return;
        }
        openMatch();
    }

    /** 내장 서버 실행과 루프백 접속은 블로킹이므로 백그라운드에서 수행하고, 완료되면 EDT에서 대기실로 전환한다. */
    private void openMatch() {
        busy = true;
        new SwingWorker<Match, Void>() {
            @Override
            protected Match doInBackground() throws Exception {
                return Match.start(data, AppFrame.this);
            }

            @Override
            protected void done() {
                busy = false;
                try {
                    match = get();
                    startedSeats.clear();
                    lobby = new LobbyScreen(match, data, mappings, AppFrame.this::leaveMatch);
                    root.add(lobby, LOBBY);
                    cards.show(root, LOBBY);
                    lobby.refresh();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    String reason = e.getCause() != null ? e.getCause().getMessage() : e.getMessage();
                    JOptionPane.showMessageDialog(AppFrame.this, "게임 준비 실패: " + reason,
                            "오류", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void showGame() {
        game = new GameScreen(match, data, assets, mappings, keyboard, this::leaveMatch);
        root.add(game, GAME);
        cards.show(root, GAME);
        // 세로형 시점 2개(P1·P2)를 나란히. 크기는 임시값.
        resizeTo(1120, 980);
        game.start();
    }

    private void leaveMatch() {
        if (match != null && game != null && !match.allFinished()) {
            int answer = JOptionPane.showConfirmDialog(this, "경기를 나가면 패배 처리됩니다. 나갈까요?",
                    "나가기", JOptionPane.YES_NO_OPTION);
            if (answer != JOptionPane.YES_OPTION) {
                return;
            }
        }
        closeMatch();
        showMenu();
    }

    private void closeMatch() {
        if (game != null) {
            game.stop();
            root.remove(game);
            game = null;
        }
        if (lobby != null) {
            root.remove(lobby);
            lobby = null;
        }
        if (match != null) {
            match.close();
            match = null;
        }
        startedSeats.clear();
        keyboard.clear();
    }

    private void exit() {
        closeMatch();
        dispose();
        System.exit(0);
    }

    private void resizeTo(int width, int height) {
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(width, screen.width), Math.min(height, screen.height));
        setLocationRelativeTo(null);
    }

    // ===== 서버 메시지 (EDT) =====

    @Override
    public void onSeatMessage(ClientSeat seat, Message message) {
        if (match == null || !match.seats().contains(seat)) {
            return; // 이미 닫힌 경기의 늦은 메시지
        }
        switch (message) {
            case Message.Welcome m -> refreshLobby();
            case Message.LobbyState m -> {
                if (lobby != null) {
                    lobby.clearError(seat);
                }
                refreshLobby();
            }
            case Message.Error m -> {
                if (lobby != null && game == null) {
                    lobby.showError(seat, m.text());
                }
            }
            case Message.GameStart m -> {
                startedSeats.add(seat);
                if (game == null && startedSeats.size() == match.seats().size()) {
                    showGame();
                }
            }
            case Message.GameResult m -> {
                if (game != null) {
                    game.onResult();
                }
            }
            default -> {
                // GameState / GameEvent 는 ClientSeat이 저장하고 렌더링이 읽는다.
            }
        }
    }

    @Override
    public void onSeatClosed(ClientSeat seat, Exception cause) {
        if (match == null || !match.seats().contains(seat) || match.allFinished()) {
            return;
        }
        String reason = cause != null && cause.getMessage() != null ? cause.getMessage() : "연결 종료";
        closeMatch();
        showMenu();
        JOptionPane.showMessageDialog(this, "내장 서버와의 연결이 끊겼습니다: " + reason, "연결 끊김",
                JOptionPane.WARNING_MESSAGE);
    }

    private void refreshLobby() {
        if (lobby != null) {
            lobby.refresh();
        }
    }
}
