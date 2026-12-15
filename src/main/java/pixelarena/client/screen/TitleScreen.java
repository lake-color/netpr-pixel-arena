package pixelarena.client.screen;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.List;
import javax.swing.JTextField;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Button;
import pixelarena.client.ui.Canvas;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Draw;
import pixelarena.client.ui.Ui;

// 타이틀 화면: 캔버스 528×990(메인과 같음)
// - 배경(로고 포함) 위에 판(구운 그림 ui/title_panel.png) + 닉네임 입력 칸 + 시작·종료
// - 우측 상단 음소거, 우측 하단 버전
// - 닉네임은 다음 실행에도 남음
public final class TitleScreen extends Canvas {
    static final String BACKGROUND = "ui/title_bg.png"; // 원본 assets/raw/title/title.webp

    private final ClientMain app;
    private final JTextField nickname = Ui.field(new JTextField(12)); // 한글 입력(IME) 때문에 Swing 칸
    private final Button start;
    private final Button exit;
    private final Button mute;
    private String status = "";
    private boolean error;
    private boolean busy; // 접속 중: Enter 로도 다시 시작 안 함

    public TitleScreen(ClientMain app) {
        super(MainScreen.W, MainScreen.H);
        this.app = app;
        setLayout(null); // 입력 칸 자리는 doLayout
        nickname.setText(app.settings.get("nickname", ""));
        nickname.addActionListener(e -> go());
        add(nickname);
        start = new Button("title_start", 124, 682, 280, 50, this::go);
        exit = new Button("title_exit", 124, 742, 280, 50, app::exit);
        mute = new Button("sound_on", 422, 8, 98, 43, () -> app.setMuted(!app.muted()));
    }

    private void go() {
        if (busy) return;
        String nick = nickname.getText().strip();
        if (nick.isEmpty()) {
            showError("닉네임을 입력하세요.");
            return;
        }
        status = "";
        app.start(nick);
    }

    @Override
    protected List<Button> buttons() {
        return List.of(start, exit, mute);
    }

    // 입력 칸: 캔버스 (202, 632) 174×35, 글자도 같은 배율
    @Override
    public void doLayout() {
        nickname.setBounds(toWindow(202, 632, 174, 35));
        nickname.setFont(Draw.font(Font.PLAIN, (float) (16 * scale())));
    }

    @Override
    protected void draw(Graphics2D g) {
        int w = MainScreen.W;
        int h = MainScreen.H;
        Draw.drawImage(g, app.assets.image(BACKGROUND), 0, 0, w, h, true);
        Draw.drawImage(g, app.assets.image("ui/title_panel.png"), 99, 613, 330, 241, false);
        mute.name = app.soundButton(); // 메인에서 바꾼 것도 맞춤
        for (Button b : buttons()) b.draw(g, app.assets);
        drawStatus(g);
        g.setFont(Draw.font(Font.PLAIN, 11));
        String ver = "v" + ClientMain.VERSION;
        g.setColor(Draw.black(140));
        Draw.text(g, ver, w - 9, h - 7, Draw.RIGHT);
        g.setColor(Draw.white(170));
        Draw.text(g, ver, w - 10, h - 8, Draw.RIGHT);
    }

    // 안내·오류 글: 칸 (115, 802) 298×36, 가운데 정렬, 넘치면 글자 단위로 다음 줄
    private void drawStatus(Graphics2D g) {
        g.setFont(Draw.font(Font.PLAIN, 12));
        g.setColor(error ? Colors.WARN : Colors.MUTED);
        FontMetrics fm = g.getFontMetrics();
        int y = 802 + fm.getAscent();
        String rest = status;
        while (!rest.isEmpty()) {
            int n = rest.length();
            while (n > 1 && fm.stringWidth(rest.substring(0, n)) > 298) n--;
            Draw.text(g, rest.substring(0, n).strip(), 264, y, Draw.CENTER);
            rest = rest.substring(n);
            y += fm.getHeight();
        }
    }

    public void setBusy(boolean busy) {
        this.busy = busy;
        start.enabled = !busy;
        if (busy) {
            error = false;
            status = "서버에 접속 중...";
        }
        repaint();
    }

    public void showError(String text) {
        error = true;
        status = text;
        repaint();
    }
}
