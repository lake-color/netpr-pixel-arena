package pixelarena.client.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import pixelarena.client.input.KeyMappings;
import pixelarena.client.input.KeyboardState;
import pixelarena.client.net.ClientSeat;
import pixelarena.client.net.Match;
import pixelarena.client.render.Assets;
import pixelarena.client.render.GameView;
import pixelarena.shared.data.GameData;

/**
 * 전투 화면. 좌석마다 {@link GameView}를 하나씩 둔다.
 * 로컬 모드는 좌우 2분할(각자 자기 진영이 아래) — 명세 2.2의 우선 설계안이며 확정 전 임시 배치.
 *
 * <p>EDT의 Swing Timer가 매 프레임 키보드 상태를 읽어 좌석별 입력을 보내고 화면을 다시 그린다.
 * 게임 판정은 하지 않는다(서버 권한).
 */
final class GameScreen extends JPanel {
    private static final int FRAME_MS = 16;

    private final Match match;
    private final KeyboardState keyboard;
    private final KeyMappings mappings;
    private final List<GameView> views = new ArrayList<>();
    private final JButton leave = Ui.button("나가기");
    private final JLabel status = Ui.muted("Esc: 나가기");
    private final Timer timer;

    GameScreen(Match match, GameData data, Assets assets, KeyMappings mappings, KeyboardState keyboard,
               Runnable onLeave) {
        this.match = match;
        this.keyboard = keyboard;
        this.mappings = mappings;
        setBackground(Ui.BG);
        setLayout(new BorderLayout(0, 6));
        Ui.pad(this, 6);

        JPanel center = new JPanel(new GridLayout(1, match.seats().size(), 8, 0));
        center.setOpaque(false);
        for (ClientSeat seat : match.seats()) {
            GameView view = new GameView(seat, data, assets, mappings);
            views.add(view);
            if (match.isLocal()) {
                JPanel wrap = new JPanel(new BorderLayout());
                wrap.setOpaque(false);
                wrap.add(Ui.title(seat.label() + " 시점", 14), BorderLayout.NORTH);
                wrap.add(view, BorderLayout.CENTER);
                center.add(wrap);
            } else {
                center.add(view);
            }
        }
        add(center, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.add(status, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        buttons.setOpaque(false);
        buttons.add(leave);
        south.add(buttons, BorderLayout.EAST);
        add(south, BorderLayout.SOUTH);

        leave.addActionListener(e -> onLeave.run());
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "leave");
        getActionMap().put("leave", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onLeave.run();
            }
        });

        timer = new Timer(FRAME_MS, e -> frame());
        timer.setCoalesce(true);
    }

    void start() {
        keyboard.clear();
        timer.start();
        if (!views.isEmpty()) {
            views.get(0).requestFocusInWindow();
        }
    }

    void stop() {
        timer.stop();
    }

    void onResult() {
        if (match.allFinished()) {
            status.setText("경기 종료 · Esc 또는 '메인 메뉴로'를 눌러 돌아갑니다.");
            leave.setText("메인 메뉴로");
        }
    }

    private void frame() {
        for (ClientSeat seat : match.seats()) {
            seat.sendInput(keyboard.mask(mappings.view(seat.profile())));
        }
        keyboard.endPoll();
        views.forEach(GameView::repaint);
    }
}
