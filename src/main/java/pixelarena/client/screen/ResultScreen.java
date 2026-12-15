package pixelarena.client.screen;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.Timer;
import pixelarena.client.ClientMain;
import pixelarena.client.Outcome;
import pixelarena.client.battle.BattleScreen;
import pixelarena.client.ui.Button;
import pixelarena.client.ui.Canvas;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Draw;
import pixelarena.common.Net;

// 결과 화면: 캔버스 528×990(메인과 같음)
// - 결과 그림(assets/ui/result_*.png)을 꽉 채움, 아래 '메인으로'
// - 그 위에 남은 체력 판: 대전 캔버스(384×720) 좌표로 그려 1.375배
//   - 머리말·줄 판(표 포함)은 구운 그림 ui/result/, 이름·숫자·막대만 코드
public final class ResultScreen extends Canvas {
    private static final double K = MainScreen.W / (double) BattleScreen.VIEW_W; // 1.375
    private static final int PANEL_X = 22;
    private static final int PANEL_W = BattleScreen.VIEW_W - 44;
    private static final int PANEL_Y = 352; // 승패 글자 바로 아래
    private static final int ROW_H = 74;
    private static final int ROW_GAP = 10;
    private static final long ANIM_MS = 1100; // 판 올라옴·체력 차오름
    private static final double STAMP_SCALE = 3; // 구운 K.O. 도장 배율

    private final ClientMain app;
    private final Button back;
    private final Timer anim = new Timer(16, e -> repaint());
    private Outcome outcome = Outcome.WIN;
    private long shownAt;
    // [0] = 나, [1] = 상대
    private final String[] names = {"", ""};
    private final String[] characters = {"", ""};
    private final int[] hp = new int[2];
    private final int[] maxHp = new int[2];
    private int winner = -1; // 0 = 나, 1 = 상대, -1 = 무승부

    public ResultScreen(ClientMain app) {
        super(MainScreen.W, MainScreen.H);
        this.app = app;
        back = new Button("result_back", 124, 870, 280, 50, app::backToMain);
    }

    @Override
    protected List<Button> buttons() {
        return List.of(back);
    }

    // 내 슬롯·닉네임·캐릭터는 ClientMain 에서
    // - 최대 체력은 데이터에서(숨은 상대가 빠져 있어도 맞게)
    public void showResult(Net.Result r) {
        ClientMain.Match match = app.match;
        int mySlot = match.slot;
        outcome = Outcome.of(r.winnerSlot(), mySlot);
        winner = outcome == Outcome.DRAW ? -1 : outcome == Outcome.WIN ? 0 : 1;
        for (int i = 0; i < 2; i++) {
            int slot = i == 0 ? mySlot : 1 - mySlot;
            names[i] = match.names.get(slot);
            hp[i] = r.hpLeft().get(slot);
            characters[i] = match.characterIds.get(slot);
            maxHp[i] = app.data.character(characters[i]).maxHp();
        }
        shownAt = Draw.millis();
        anim.restart();
        repaint();
    }

    @Override
    protected void draw(Graphics2D g) {
        Draw.drawImage(g, app.assets.image(outcome.image), 0, 0, MainScreen.W, MainScreen.H, true);
        long t = Draw.millis() - shownAt;
        if (t > ANIM_MS + 200) anim.stop();
        Graphics2D c = (Graphics2D) g.create();
        c.scale(K, K);
        paintPanel(c, t);
        c.dispose();
        back.draw(g, app.assets);
    }

    // 체력 판: 머리말 + 두 줄, 올라오며 나타나고 체력이 차오름
    private void paintPanel(Graphics2D g0, long t) {
        double in = Draw.easeOut(Draw.clamp01(t / 320.0));
        double fill = Draw.easeOut(Draw.clamp01((t - 260) / (double) (ANIM_MS - 260)));
        Graphics2D g = Draw.layer(g0, in);
        g.translate(0, (1 - in) * 24);
        String name = outcome.name().toLowerCase();
        image(g, "head_" + name, PANEL_X, PANEL_Y - 1, PANEL_W, 18); // ◆── 남은 체력 ──◆
        for (int i = 0; i < 2; i++) {
            int y = PANEL_Y + 24 + i * (ROW_H + ROW_GAP);
            image(g, "row_" + name + "_" + i, PANEL_X - 1, y - 1, PANEL_W + 2, ROW_H + 2);
            paintRow(g, i, PANEL_X, y, fill, t);
        }
        g.dispose();
    }

    private void image(Graphics2D g, String name, int x, int y, int w, int h) {
        Draw.drawImage(g, app.assets.image("ui/result/" + name + ".png"), x, y, w, h, false);
    }

    // 한 줄(판·표는 구운 그림): 얼굴 | 닉네임·캐릭터 | 체력 숫자·막대 (이긴 쪽 밝게, 쓰러지면 K.O.)
    private void paintRow(Graphics2D g, int i, int x, int y, double fill, long t) {
        boolean won = winner == i;
        boolean down = hp[i] <= 0;

        // 얼굴(쓰러지면 어둡게)
        int fs = ROW_H - 16;
        int fx = x + 8;
        int fy = y + 8;
        Shape frame = Draw.chamfer(fx, fy, fs, fs, 5);
        Graphics2D f = (Graphics2D) g.create();
        f.clip(frame);
        f.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        int size = (int) (fs * 1.55);
        f.drawImage(app.assets.sprites(characters[i]).frame("front_idle", down ? 0 : t, true), fx + (fs - size) / 2,
                fy + fs - size + 10, size, size, null);
        if (down) {
            f.setColor(Draw.black(120));
            f.fill(frame);
        }
        f.dispose();
        g.setStroke(new BasicStroke(1.5f));
        g.setColor(Draw.alpha(outcome.light, won ? 230 : 140));
        g.draw(frame);

        int tx = fx + fs + 12;
        g.setFont(Draw.font(Font.BOLD, 16));
        g.setColor(Color.WHITE);
        g.drawString(names[i], tx + Draw.chipWidth(g, i == 0 ? "나" : "상대", 11) + 6, y + 23);
        g.setFont(Draw.font(Font.PLAIN, 11));
        g.setColor(Draw.alpha(outcome.light, 190));
        g.drawString(app.data.character(characters[i]).name(), tx, y + 40);

        // 체력 숫자 + 막대
        int shown = (int) Math.round(hp[i] * fill);
        int right = x + PANEL_W - 12;
        String max = " / " + maxHp[i];
        g.setFont(Draw.font(Font.BOLD, 11));
        int mw = g.getFontMetrics().stringWidth(max);
        g.setColor(Draw.alpha(outcome.light, 170));
        g.drawString(max, right - mw, y + 46);
        Draw.outlined(g, String.valueOf(shown), right - mw - Draw.textWidth(g, String.valueOf(shown), 22) / 2.0 - 2,
                y + 40, 22, down ? Colors.WARN : won ? outcome.light : Color.WHITE, outcome.dark, 4f);

        int bx = tx;
        int by = y + ROW_H - 18;
        int bw = right - bx;
        int bh = 9;
        g.setColor(Draw.black(170));
        g.fillRect(bx, by, bw, bh);
        double ratio = Math.min(1, hp[i] / (double) maxHp[i]);
        int fw = (int) Math.round(bw * ratio * fill);
        if (fw > 0) {
            g.setPaint(new GradientPaint(0, by, outcome.light, 0, by + bh, outcome.mid));
            g.fillRect(bx, by, fw, bh);
            g.setColor(Draw.alpha(Color.WHITE, 110));
            g.drawLine(bx, by, bx + fw - 1, by);
        }
        g.setStroke(new BasicStroke(1f));
        g.setColor(Draw.alpha(outcome.light, 120));
        g.drawRect(bx, by, bw - 1, bh - 1);

        if (down) stamp(g, fx + fs / 2.0, fy + fs / 2.0, t);
    }

    // K.O. 도장: 크게 → 제자리로 찍힘, -14도
    private void stamp(Graphics2D g, double cx, double cy, long t) {
        double k = Draw.easeOut(Draw.clamp01((t - 500) / 220.0));
        BufferedImage img = app.assets.image("ui/result/ko_stamp.png");
        if (k <= 0 || img == null) return;
        Graphics2D st = (Graphics2D) g.create();
        st.translate(cx, cy);
        st.rotate(Math.toRadians(-14));
        double sc = (1.8 - 0.8 * k) / STAMP_SCALE;
        st.scale(sc, sc);
        st.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) k));
        st.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        st.drawImage(img, -img.getWidth() / 2, -img.getHeight() / 2, null);
        st.dispose();
    }
}
