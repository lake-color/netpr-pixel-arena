package arena.client.screen;

import arena.client.App;
import arena.client.ui.Assets;
import arena.client.ui.Draw;
import arena.client.ui.Sprites;
import arena.common.Net;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;

// 결과 화면(528×990): 결과 그림 꽉 채움 + 남은 체력 판 + 메인으로
// - 줄 바탕은 승패·줄·캐릭터마다 구운 그림(ui/result/row/): 판, 얼굴 테두리, 칩, 캐릭터 이름, '/ 최대 체력', 막대 바탕
// - 코드로 그리는 건 바뀌는 것만: 움직이는 얼굴, 닉네임, 남은 체력 숫자, 막대 길이, K.O. 도장(구운 8장)
public final class ResultScreen extends Screen {
    private static final double SCALE = Screen.W / 384.0; // 판은 대전 캔버스(384) 좌표로 그려 1.375배
    private static final int PANEL_X = 22;
    private static final int PANEL_W = 384 - 44;
    private static final int PANEL_Y = 352;
    private static final int ROW_H = 74;
    private static final long STAMP_AT_MS = 500;

    private final String outcome;
    private final String[] names = new String[2]; // [0] 나, [1] 상대
    private final String[] characters = new String[2];
    private final int[] hp = new int[2];
    private final int[] maxHp = new int[2];
    private final int winner; // 0 나, 1 상대, -1 무승부
    private final long shownAt = System.currentTimeMillis();

    public ResultScreen(App app, Net.MatchStart start, Net.Result result) {
        super(app, -1);
        int me = start.slot();
        if (result.winner() < 0) {
            outcome = "draw";
            winner = -1;
        } else if (result.winner() == me) {
            outcome = "win";
            winner = 0;
        } else {
            outcome = "lose";
            winner = 1;
        }
        for (int i = 0; i < 2; i++) {
            int slot = i == 0 ? me : 1 - me;
            names[i] = start.nicknames().get(slot);
            characters[i] = start.characterIds().get(slot);
            hp[i] = result.hpLeft().get(slot);
            maxHp[i] = app.data().character(characters[i]).maxHp();
        }
        button(new Rectangle(124, 870, 280, 50), "result_back", app::backToLobby);
        Assets.play(outcome);
    }

    @Override
    protected void draw(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        Draw.image(g, "ui/result_" + outcome + ".png", 0, 0, W, H);
        long t = System.currentTimeMillis() - shownAt;
        Graphics2D c = (Graphics2D) g.create();
        c.scale(SCALE, SCALE);
        double in = Draw.easeOut(t, 320);
        double fill = Draw.easeOut(t - 260, 840); // 판이 올라오기 시작하고 0.26초 뒤부터 체력이 차오름
        Graphics2D p = Draw.withAlpha(c, in);
        p.translate(0, (1 - in) * 24);
        Draw.fit(p, "ui/result/head_" + outcome + ".png", PANEL_X, PANEL_Y - 1, PANEL_W, 18); // ◆── 남은 체력 ──◆
        for (int i = 0; i < 2; i++) row(p, i, PANEL_Y + 24 + i * (ROW_H + 10), fill, t);
        p.dispose();
        c.dispose();
    }

    // 한 줄: 구운 바탕 + 얼굴 + 닉네임 + 남은 체력 숫자·막대 (+ 쓰러지면 K.O. 도장)
    private void row(Graphics2D g, int i, int y, double fill, long t) {
        int x = PANEL_X;
        Draw.fit(g, "ui/result/row/" + outcome + "_" + i + "_" + characters[i] + ".png", x - 1, y - 1, PANEL_W + 2, ROW_H + 2);
        boolean down = hp[i] <= 0;
        int face = ROW_H - 16;
        face(g, i, x + 8, y + 8, face, down, t);
        int textX = x + 8 + face + 12;
        g.setFont(Assets.font(11, true));
        int chipW = g.getFontMetrics().stringWidth(i == 0 ? "나" : "상대") + 12; // 구운 칩 뒤
        g.setFont(Assets.font(16, true));
        g.setColor(Assets.color("white"));
        g.drawString(names[i], textX + chipW + 6, y + 23);
        hpBar(g, i, x, y, textX, fill, down);
        if (down && t >= STAMP_AT_MS) { // K.O. 도장: 크게 → 제자리(220ms)
            int frame = (int) Math.min(7, (t - STAMP_AT_MS) * 8 / 220);
            BufferedImage img = Sprites.cell("ui/result/ko_stamp_frames.png", 0, frame);
            double cx = x + 8 + face / 2.0;
            double cy = y + 8 + face / 2.0;
            if (img != null) g.drawImage(img, (int) Math.round(cx - 58), (int) Math.round(cy - 58), 116, 116, null);
        }
    }

    // 얼굴: 정면 대기 동작(쓰러지면 첫 장에 멈추고 어둡게)
    private void face(Graphics2D g, int i, int x, int y, int size, boolean down, long t) {
        Shape frame = Draw.chamfer(x, y, size, size, 5);
        Graphics2D f = (Graphics2D) g.create();
        f.clip(frame);
        f.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        int art = (int) (size * 1.55); // 캐릭터 칸을 크게 키워 얼굴·상반신만 보이게
        BufferedImage idle = Sprites.frame(characters[i], "front_idle", down ? 0 : t, true, false); // 쓰러지면 첫 장에 멈춤
        f.drawImage(idle, x + (size - art) / 2, y + size - art + 10, art, art, null);
        if (down) {
            f.setColor(Assets.color("black", 120 / 255.0));
            f.fill(frame);
        }
        f.dispose();
    }

    // 남은 체력: 숫자가 0부터 올라가고 막대가 차오름(이긴 쪽 밝게, 쓰러지면 붉게)
    private void hpBar(Graphics2D g, int i, int x, int y, int barX, double fill, boolean down) {
        int right = x + PANEL_W - 12;
        g.setFont(Assets.font(11, true));
        int maxW = g.getFontMetrics().stringWidth(" / " + maxHp[i]);
        String shown = String.valueOf((int) Math.round(hp[i] * fill));
        Color color = Assets.color("white");
        if (winner == i) color = Assets.color(outcome + "_light");
        if (down) color = Assets.color("warn");
        double cx = right - maxW - g.getFontMetrics(Assets.font(22, true)).stringWidth(shown) / 2.0 - 2;
        Draw.outlinedText(g, shown, cx, y + 40, 22, color, Assets.color(outcome + "_dark"), 4f);
        int barY = y + ROW_H - 18;
        int barW = (int) Math.round((right - barX) * Math.min(1, hp[i] / (double) maxHp[i]) * fill);
        if (barW <= 0) return;
        g.setPaint(new GradientPaint(0, barY, Assets.color(outcome + "_light"), 0, barY + 9, Assets.color(outcome + "_mid")));
        g.fillRect(barX, barY, barW, 9);
        g.setColor(Assets.color("white", 110 / 255.0));
        g.drawLine(barX, barY, barX + barW - 1, barY);
    }
}
