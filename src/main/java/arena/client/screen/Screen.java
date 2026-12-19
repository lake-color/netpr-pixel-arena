package arena.client.screen;

import arena.client.App;
import arena.client.ui.Assets;
import arena.client.ui.Button;
import arena.client.ui.DrawImage;
import arena.client.ui.DrawText;
import arena.client.ui.TextBox;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;

// 모든 화면의 부모: 고정 크기 캔버스를 창 크기에 맞게 키워 그림 + 그림 버튼 + 마우스
// - tab 0·1·2 = 로비 탭 화면 (카드·매칭·방): 위 얼굴·닉네임·키 설정·소리, 아래 탭 3개를 같이 그림
// - tab -1 = 로비 틀 없는 화면 (타이틀·결과·대전)
// - 자식이 채우는 곳: draw() 그리기만, tick() 매 프레임 상태, hoverAt()·clickAt() 버튼 밖 마우스
public abstract class Screen extends JComponent {
    public static final int W = 528;
    public static final int H = 990;
    protected static final Rectangle PANEL = new Rectangle(10, 80, 508, 850); // 로비 가운데 판 자리
    private static final String[] TABS = {"tab_cards", "tab_match", "tab_rooms"};

    protected final App app;
    protected boolean pixelArt; // 도트 그림은 nearest 로 키움
    private final boolean lobby;
    private final int canvasW;
    private final int canvasH;
    private final List<Button> buttons = new ArrayList<>();
    private Button keys;
    private Button sound;

    protected Screen(App app, int tab) {
        this(app, tab, W, H);
    }

    // 로비 탭이면 위 버튼·아래 탭 만들기 + 마우스 연결
    protected Screen(App app, int tab, int canvasW, int canvasH) {
        this.app = app;
        this.lobby = tab >= 0;
        this.canvasW = canvasW;
        this.canvasH = canvasH;
        setLayout(null);

        // 로비 틀 버튼: 키 설정, 소리, 탭 3개
        if (lobby) {
            keys = button(new Rectangle(312, 18, 88, 44), "keys", app::openKeys);
            sound(new Rectangle(406, 18, 98, 43));
            for (int i = 0; i < TABS.length; i++) {
                int index = i;
                button(new Rectangle(11 + i * 170, 938, 166, 42), TABS[i], () -> app.showTab(index)).on = i == tab;
            }
        }

        // 마우스: 버튼 표시·실행, 버튼 밖이면 hoverAt·clickAt (위치는 캔버스 좌표)
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                hover(toCanvas(e));
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                hover(toCanvas(e));
            }

            @Override
            public void mousePressed(MouseEvent e) {
                for (Button b : buttons) b.down = b.hover;
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                release(toCanvas(e));
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    // 화면 그리기 (캔버스 좌표)
    protected abstract void draw(Graphics2D g);

    // 매 프레임 상태 바꾸기: 자식이 덮어쓰면 super.tick() 도 부름 (소리·키 설정 버튼)
    public void tick() {
        if (sound != null) sound.name = Assets.muted() ? "sound_off" : "sound_on";
        if (keys != null) keys.enabled = !app.busy(); // 대기열·방·경기 중에는 키 설정 못 바꿈
    }

    // 마우스가 캔버스 p 로 움직임 (필요한 화면만 덮어씀)
    protected void hoverAt(Point p) {
    }

    // 버튼이 아닌 캔버스 p 를 누름 (필요한 화면만 덮어씀)
    protected void clickAt(Point p) {
    }

    // 버튼 만들어 목록에 넣음
    protected Button button(Rectangle bounds, String name, Runnable action) {
        Button b = new Button(bounds, name, action);
        buttons.add(b);
        return b;
    }

    // 소리 켜기·끄기 버튼 (그림은 tick() 에서 바꿈)
    protected void sound(Rectangle bounds) {
        sound = button(bounds, "sound_on", app.settings()::toggleMuted);
    }

    // 마우스 아래 버튼 표시
    private void hover(Point p) {
        for (Button b : buttons) b.hover = b.visible && b.bounds.contains(p);
        hoverAt(p);
    }

    // 뗀 자리 버튼 실행, 버튼이 아니면 clickAt
    private void release(Point p) {
        for (Button b : buttons) {
            boolean clicked = b.clicked();
            b.down = false;
            if (!clicked) continue;
            Assets.play("click");
            b.action.run();
            return;
        }
        clickAt(p);
    }

    // 캔버스 → 창 좌표: 가로·세로 중 작은 쪽에 맞춰 키우고 창 가운데에 놓음
    private AffineTransform canvasToWindow() {
        double s = Math.min(getWidth() / (double) canvasW, getHeight() / (double) canvasH);
        AffineTransform t = AffineTransform.getTranslateInstance((getWidth() - canvasW * s) / 2, (getHeight() - canvasH * s) / 2);
        t.scale(s, s);
        return t;
    }

    // 마우스 위치 → 캔버스 좌표
    private Point toCanvas(MouseEvent e) {
        AffineTransform t = canvasToWindow();
        return new Point((int) ((e.getX() - t.getTranslateX()) / t.getScaleX()), (int) ((e.getY() - t.getTranslateY()) / t.getScaleY()));
    }

    // 창 크기가 바뀌면 글자 입력 칸도 캔버스 자리에 맞춰 놓음
    @Override
    public void doLayout() {
        AffineTransform t = canvasToWindow();
        for (Component c : getComponents()) {
            if (c instanceof TextBox box) box.place(t.getScaleX(), t.getTranslateX(), t.getTranslateY());
        }
    }

    // 캔버스를 창 크기에 맞게 키워 그림: 로비 틀 → 화면 → 버튼
    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, getWidth(), getHeight());
        g.transform(canvasToWindow());
        g.clipRect(0, 0, canvasW, canvasH);
        Object interpolation = pixelArt ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BICUBIC;
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (lobby) drawLobby(g);
        draw(g);
        for (Button b : buttons) {
            if (b.visible) DrawImage.at(g, b.image(), b.bounds);
        }
        g.dispose();
    }

    // 로비 바탕 + 위 얼굴·닉네임 + 잠깐 뜨는 안내 글자
    private void drawLobby(Graphics2D g) {
        DrawImage.at(g, "ui/main/bg.png", 0, 0, W, H);
        DrawImage.at(g, "ui/main/face/" + app.settings().character() + ".png", 22, 21, 40, 40);
        DrawText.plain(g, app.settings().nickname(), 72, 47, Assets.font(16, true), Assets.color("gold"), DrawText.LEFT);
        DrawText.plain(g, app.toast(), W / 2.0, 72, Assets.font(12, false), Assets.color("gold"), DrawText.CENTER);
    }
}
