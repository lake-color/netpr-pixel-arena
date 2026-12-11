package pixelarena.client;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.Timer;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 결과 화면: 결과 그림(승리·패배·무승부) 위에 두 사람의 남은 체력 판, 아래 '메인으로'.
// 그림 = assets/ui/result_win.png · result_lose.png · result_draw.png (화면을 꽉 채워 그림, 넘치는 부분은 잘림).
// 체력 판은 그림의 승패 글자 바로 아래에 두고, 그림과 같은 색(금색·남색·은보라)으로 그린다.
// 판은 캔버스(384×720) 좌표로 그려 창 크기에 맞춰 키운다. 그림이 없으면 어두운 배경에 승패 글자를 대신 쓴다.
final class ResultScreen extends JPanel {
    static final String WIN = "ui/result_win.png";
    static final String LOSE = "ui/result_lose.png";
    static final String DRAW = "ui/result_draw.png";

    // 승패별 색: 밝은 색(글자·테두리), 중간(막대), 어두운 색(판 바탕). 결과 그림의 색에 맞춘다.
    private record Theme(Color light, Color mid, Color dark) {
    }

    private static final Theme WIN_THEME = new Theme(new Color(255, 218, 120), new Color(226, 150, 34),
            new Color(58, 34, 6));
    private static final Theme LOSE_THEME = new Theme(new Color(176, 188, 255), new Color(96, 104, 230),
            new Color(16, 18, 52));
    private static final Theme DRAW_THEME = new Theme(new Color(230, 222, 246), new Color(160, 146, 196),
            new Color(36, 30, 54));

    private static final int VIEW_W = BattleScreen.VIEW_W; // 384
    private static final int VIEW_H = BattleScreen.VIEW_H; // 720
    private static final int PANEL_X = 22;
    private static final int PANEL_W = VIEW_W - 44;
    private static final int PANEL_Y = 352;   // 승패 글자(그림 위쪽 약 40%) 바로 아래
    private static final int ROW_H = 74;
    private static final int ROW_GAP = 10;
    private static final long ANIM_MS = 1100; // 판이 올라오고 체력이 차오르는 시간

    private final ClientMain app;
    private final JButton back = Ui.bigButton("메인으로");
    private final Timer anim = new Timer(16, e -> repaint());
    private String image = WIN;
    private Theme theme = WIN_THEME;
    private long shownAt;
    // [0] = 나, [1] = 상대
    private final String[] names = {"", ""};
    private final String[] characters = {"", ""};
    private final int[] hp = new int[2];
    private final int[] maxHp = new int[2];
    private int winner = -1; // 0 = 나, 1 = 상대, -1 = 무승부

    ResultScreen(ClientMain app) {
        this.app = app;
        setBackground(Ui.BG);
        setLayout(null);
        back.addActionListener(e -> app.backToMain());
        add(back);
    }

    @Override
    public void doLayout() {
        Dimension d = back.getPreferredSize();
        int w = Math.min(d.width, getWidth() - 40);
        back.setBounds((getWidth() - w) / 2, getHeight() - d.height - Math.max(24, getHeight() / 14), w, d.height);
    }

    // nicknames·characterIds: 슬롯 순서. 최대 체력은 캐릭터 데이터에서(마지막 상태에 숨은 상대가 빠져 있어도 맞게).
    void showResult(Net.Result r, int mySlot, List<String> nicknames, List<String> characterIds) {
        if (r.winnerSlot() < 0) {
            image = DRAW;
            theme = DRAW_THEME;
            winner = -1;
        } else if (r.winnerSlot() == mySlot) {
            image = WIN;
            theme = WIN_THEME;
            winner = 0;
        } else {
            image = LOSE;
            theme = LOSE_THEME;
            winner = 1;
        }
        for (int i = 0; i < 2; i++) {
            int slot = i == 0 ? mySlot : 1 - mySlot;
            names[i] = nicknames.get(slot);
            hp[i] = Math.max(0, r.hpLeft().get(slot));
            characters[i] = characterIds.get(slot);
            GameData.Character ch = app.data.character(characters[i]);
            maxHp[i] = ch == null ? 0 : ch.maxHp();
        }
        shownAt = System.nanoTime();
        anim.restart();
        repaint();
    }

    private long elapsedMs() {
        return (System.nanoTime() - shownAt) / 1_000_000L;
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Ui.smooth(g0);
        int w = getWidth();
        int h = getHeight();
        BufferedImage bg = app.image(image);
        if (bg != null) {
            Ui.drawImage(g, bg, 0, 0, w, h, true);
        } else {
            Ui.paintBackdrop(g, w, h);
        }
        long t = elapsedMs();
        if (t > ANIM_MS + 200) {
            anim.stop();
        }
        // 캔버스 좌표(384×720)로 바꿔 가운데에 맞춘다. 그림도 같은 비율이라 판이 그림과 같이 움직인다.
        double s = Math.max(w / (double) VIEW_W, h / (double) VIEW_H);
        Graphics2D c = (Graphics2D) g.create();
        c.translate((w - VIEW_W * s) / 2, (h - VIEW_H * s) / 2);
        c.scale(s, s);
        // 버튼 위로 넘치지 않게: 창이 납작하면 판을 위로 올린다.
        double buttonTop = (back.getY() - (h - VIEW_H * s) / 2) / s;
        double panelH = 24 + 2 * ROW_H + ROW_GAP;
        double top = Math.min(PANEL_Y, buttonTop - 14 - panelH);
        paintPanel(c, top, t);
        c.dispose();
        g.dispose();
    }

    // 체력 판: 머리말(남은 체력) + 두 사람 줄. 처음에 아래에서 올라오며 나타나고, 체력 막대·숫자가 0에서 차오른다.
    private void paintPanel(Graphics2D g, double top, long t) {
        double in = Ui.easeOut(Ui.clamp01(t / 320.0));
        double fill = Ui.easeOut(Ui.clamp01((t - 260) / (double) (ANIM_MS - 260)));
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) in));
        g.translate(0, (1 - in) * 24);

        // 머리말: ◆── 남은 체력 ──◆
        int hy = (int) top + 8;
        g.setFont(Ui.font(Font.BOLD, 13));
        FontMetrics fm = g.getFontMetrics();
        String label = "남은 체력";
        int lw = fm.stringWidth(label);
        int cx = VIEW_W / 2;
        g.setColor(Ui.alpha(theme.light(), 200));
        g.setStroke(new BasicStroke(1.2f));
        g.drawLine(PANEL_X + 18, hy, cx - lw / 2 - 10, hy);
        g.drawLine(cx + lw / 2 + 10, hy, PANEL_X + PANEL_W - 18, hy);
        diamond(g, PANEL_X + 14, hy, 4, theme.light());
        diamond(g, PANEL_X + PANEL_W - 14, hy, 4, theme.light());
        Ui.outlined(g, label, cx, hy, 13, theme.light(), theme.dark(), 3f);

        for (int i = 0; i < 2; i++) {
            paintRow(g, i, PANEL_X, (int) top + 24 + i * (ROW_H + ROW_GAP), fill, t);
        }
        g.translate(0, -(1 - in) * 24);
        g.setComposite(saved);
    }

    // 한 사람 줄: 얼굴 | 나·상대, 닉네임, 캐릭터 이름 | 남은 체력(큰 숫자) / 막대. 이긴 쪽은 밝게, 쓰러진 쪽은 K.O. 도장.
    private void paintRow(Graphics2D g, int i, int x, int y, double fill, long t) {
        boolean won = winner == i;
        boolean down = hp[i] <= 0;
        Shape plate = Ui.chamfer(x, y, PANEL_W, ROW_H, 9);
        g.setPaint(new GradientPaint(x, y, Ui.alpha(Ui.mix(theme.dark(), theme.mid(), won ? 0.45 : 0.18), 225),
                x + PANEL_W, y + ROW_H, Ui.alpha(theme.dark(), 235)));
        g.fill(plate);
        g.setStroke(new BasicStroke(won ? 2f : 1.2f));
        g.setColor(Ui.alpha(won ? theme.light() : theme.mid(), won ? 230 : 150));
        g.draw(plate);
        g.setColor(Ui.alpha(Color.WHITE, 40));
        g.drawLine(x + 10, y + 3, x + PANEL_W - 10, y + 3);

        // 얼굴: 캐릭터 정면 대기 그림(도트라 최근접으로 키움). 쓰러졌으면 어둡게.
        int fs = ROW_H - 16;
        int fx = x + 8;
        int fy = y + 8;
        Shape frame = Ui.chamfer(fx, fy, fs, fs, 5);
        g.setColor(Ui.alpha(Color.BLACK, 150));
        g.fill(frame);
        GameData.Character ch = app.data.character(characters[i]);
        Sprites sprites = ch == null ? null : app.sprites(ch.id());
        if (sprites != null) {
            Graphics2D f = (Graphics2D) g.create();
            f.clip(frame);
            f.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            int size = (int) (fs * 1.55);
            f.drawImage(sprites.frame("front_idle", down ? 0 : t, true), fx + (fs - size) / 2, fy + fs - size + 10,
                    size, size, null);
            if (down) {
                f.setColor(Ui.black(120));
                f.fill(frame);
            }
            f.dispose();
        }
        g.setStroke(new BasicStroke(1.5f));
        g.setColor(Ui.alpha(theme.light(), won ? 230 : 140));
        g.draw(frame);

        // 이름 칸
        int tx = fx + fs + 12;
        Ui.paintChip(g, i == 0 ? "나" : "상대", tx, y + 9, i == 0 ? Ui.MINE : Ui.ENEMY, 11);
        int chipW = Ui.chipWidth(g, i == 0 ? "나" : "상대", 11);
        g.setFont(Ui.font(Font.BOLD, 16));
        g.setColor(Color.WHITE);
        g.drawString(names[i], tx + chipW + 6, y + 23);
        if (ch != null) {
            g.setFont(Ui.font(Font.PLAIN, 11));
            g.setColor(Ui.alpha(theme.light(), 190));
            g.drawString(ch.name(), tx, y + 40);
        }
        if (won) { // 이긴 쪽 표시
            Ui.paintChip(g, "WIN", x + PANEL_W - Ui.chipWidth(g, "WIN", 11) - 10, y + 9, theme.light(), 11);
        }

        // 체력 숫자(차오르는 값) + 막대
        int shown = (int) Math.round(hp[i] * fill);
        int right = x + PANEL_W - 12;
        String max = maxHp[i] > 0 ? " / " + maxHp[i] : "";
        g.setFont(Ui.font(Font.BOLD, 11));
        int mw = g.getFontMetrics().stringWidth(max);
        g.setColor(Ui.alpha(theme.light(), 170));
        g.drawString(max, right - mw, y + 46);
        Ui.outlined(g, String.valueOf(shown), right - mw - textWidth(g, String.valueOf(shown), 22) / 2.0 - 2,
                y + 40, 22, down ? Ui.WARN : won ? theme.light() : Color.WHITE, theme.dark(), 4f);

        int bx = tx;
        int by = y + ROW_H - 18;
        int bw = right - bx;
        int bh = 9;
        g.setColor(Ui.black(170));
        g.fillRect(bx, by, bw, bh);
        double ratio = maxHp[i] > 0 ? Math.min(1, hp[i] / (double) maxHp[i]) : hp[i] > 0 ? 1 : 0;
        int fw = (int) Math.round(bw * ratio * fill);
        if (fw > 0) {
            g.setPaint(new GradientPaint(0, by, theme.light(), 0, by + bh, theme.mid()));
            g.fillRect(bx, by, fw, bh);
            g.setColor(Ui.alpha(Color.WHITE, 110));
            g.drawLine(bx, by, bx + fw - 1, by);
        }
        g.setStroke(new BasicStroke(1f));
        g.setColor(Ui.alpha(theme.light(), 120));
        g.drawRect(bx, by, bw - 1, bh - 1);

        if (down) { // K.O. 도장: 얼굴 위에 비스듬히 찍힌다
            double k = Ui.easeOut(Ui.clamp01((t - 500) / 220.0));
            if (k > 0) {
                Graphics2D st = (Graphics2D) g.create();
                st.translate(fx + fs / 2.0, fy + fs / 2.0);
                st.rotate(Math.toRadians(-14));
                double sc = 1.8 - 0.8 * k;
                st.scale(sc, sc);
                st.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) k));
                Ui.outlined(st, "K.O.", 0, 0, 17, Ui.KO_RED, new Color(40, 0, 0), 4f);
                st.dispose();
            }
        }
    }

    private static int textWidth(Graphics2D g, String s, int size) {
        return g.getFontMetrics(Ui.font(Font.BOLD, size)).stringWidth(s);
    }

    private static void diamond(Graphics2D g, int cx, int cy, int r, Color c) {
        g.setColor(c);
        g.fill(new Polygon(new int[]{cx, cx + r, cx, cx - r}, new int[]{cy - r, cy, cy + r, cy}, 4));
    }
}
