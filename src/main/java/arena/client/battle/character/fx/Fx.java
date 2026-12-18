package arena.client.battle.character.fx;

import arena.client.ui.Assets;
import arena.client.ui.Draw;
import arena.client.ui.Sprites;
import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;

// 캐릭터 하나(또는 카드)의 이펙트 그리기 부모: 그림 고르기·놓기 도구를 같이 씀
// - 그림은 주인 색 테두리로 구워 둠: 내 것 = <이름>_blue.png, 상대 것 = <이름>_red.png
// - 그림 줄(가로로 칸이 이어진 PNG)에서 진행도에 맞는 칸을 골라 그림
abstract class Fx {
    // 이펙트 하나를 내 화면 좌표로 바꾼 것. progress 0 → 1, team = blue(내 것)·red(상대 것)
    record Effect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size,
                  float progress, String team) {
    }

    protected final int me;
    protected final GameData data;
    Game.Snapshot snap; // 이번 프레임 상태 (Effects 가 매 프레임 넣음)
    long now; // 동작 시계 (궁극기 정지 중엔 멈춤)

    Fx(int me, GameData data) {
        this.me = me;
        this.data = data;
    }

    abstract void draw(Graphics2D g, Effect e);

    // "a/b.png" → "a/b_blue.png"
    static String teamPath(String path, String team) {
        return path == null ? null : path.replace(".png", "_" + team + ".png");
    }

    // 주인 색 이름 (colors.properties): 내 것 mine, 상대 것 enemy
    static String ownerColor(Effect e) {
        return e.team().equals("blue") ? "mine" : "enemy";
    }

    // 주인 색 그림 줄의 index 번째 64px 칸
    static BufferedImage cell(Effect e, String path, int index) {
        return Sprites.cell(teamPath(path, e.team()), Sprites.CELL, index);
    }

    // 주인 색 그림 줄에서 진행도에 맞는 칸: 앞 count 칸을 진행도 0 → 1 동안 넘김
    static BufferedImage frame(Effect e, String path, int count) {
        return byProgress(Sprites.cells(teamPath(path, e.team()), 0), e.progress(), count);
    }

    // 그림 줄 전체를 진행도 0 → 1 동안 넘김
    static BufferedImage frame(Effect e, String path) {
        BufferedImage[] frames = Sprites.cells(teamPath(path, e.team()), 0);
        return byProgress(frames, e.progress(), frames.length);
    }

    static BufferedImage byProgress(BufferedImage[] frames, double progress, int count) {
        if (frames.length == 0) return null;
        return frames[Math.max(0, Math.min(frames.length - 1, (int) (progress * count)))];
    }

    // 그림 줄을 80ms 마다 한 칸씩 계속 반복
    BufferedImage looping(String path) {
        BufferedImage[] frames = Sprites.cells(path, 0);
        return frames.length == 0 ? null : frames[(int) (Math.floorMod(now, 80L * frames.length) / 80)];
    }

    // 주인 캐릭터 그림(64×64) 안의 한 점(총구·손끝)을 전장 좌표로, 뒷모습·정면 좌표가 다름
    // 주인이 숨어서 안 보이면 서버가 보낸 시작점
    Point2D ownerPoint(Effect e, int backX, int backY, int frontX, int frontY) {
        Game.PlayerView p = snap.player(e.owner());
        if (p == null) return new Point2D.Double(e.x(), e.y());
        boolean back = e.owner() == me;
        double left = Game.viewX(me, p.x()) - Sprites.CELL / 2.0;
        double top = Game.viewY(me, p.y()) + Game.BODY_HALF_H - Sprites.FOOT_Y;
        return new Point2D.Double(left + (back ? backX : frontX), top + (back ? backY : frontY));
    }

    // 진행도 fadeStart 까지 alpha 유지, 그 뒤 끝까지 endAlpha 로 줄어듦
    static double holdThenFade(Effect e, double alpha, double fadeStart, double endAlpha) {
        float t = e.progress();
        return t < fadeStart ? alpha : endAlpha + (alpha - endAlpha) * (1 - t) / (1 - fadeStart);
    }

    // 크기 size 정사각형, 가운데 (cx, cy)
    static void drawCentered(Graphics2D g, BufferedImage img, double cx, double cy, double size, double alpha) {
        drawRotated(g, img, cx, cy, size, 0, 0, alpha);
    }

    // 그림 위쪽이 (dx, dy) 방향을 보게 돌려서 (0, 0 이면 안 돌림)
    static void drawRotated(Graphics2D g, BufferedImage img, double cx, double cy, double size, double dx, double dy, double alpha) {
        if (img == null) return;
        Graphics2D c = Draw.withAlpha(g, alpha);
        c.translate(cx, cy);
        if (dx != 0 || dy != 0) c.rotate(Math.atan2(dy, dx) + Math.PI / 2);
        c.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        c.dispose();
    }

    // 그림 칸의 발밑 자리를 대상의 발에 맞춰서 (촉수·마법진)
    static void drawOnFeet(Graphics2D g, BufferedImage img, double cx, double cy, double size, double alpha) {
        double feet = cy + Game.BODY_HALF_H;
        drawCentered(g, img, cx, feet - size * (Sprites.FOOT_Y - Sprites.CELL / 2.0) / Sprites.CELL, size, alpha);
    }

    // 그림을 두 점 사이 길이로 늘려 돌림 (빔·실), thickness = 굵기
    static void stretch(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2, int thickness, double alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) return;
        Graphics2D c = Draw.withAlpha(g, alpha);
        c.translate((x1 + x2) / 2, (y1 + y2) / 2);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.drawImage(img, (int) (-len / 2), -thickness / 2, (int) Math.ceil(len), thickness, null);
        c.dispose();
    }

    // 판정 띠 (류헌 피격선·페르세포네 참격 예고): 옅은 띠 + 위아래 주인 색 선 + 가운데 붉은 선 (dashed = 점선)
    static void hitLine(Graphics2D g, Effect e, double x1, double y1, double x2, double y2, double alpha, boolean dashed) {
        int len = (int) Math.round(Math.hypot(x2 - x1, y2 - y1));
        if (len < 1 || alpha <= 0) return;
        double a = Math.min(1, alpha);
        int half = (int) Math.round(e.size() / 2);
        Graphics2D c = (Graphics2D) g.create();
        c.translate(x1, y1);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.setColor(Assets.color("band_fill", a / 3));
        c.fillRect(0, -half, len, half * 2);
        c.setColor(Assets.color(ownerColor(e), a * 2 / 3));
        c.fillRect(0, -half - 1, len, 1);
        c.fillRect(0, half, len, 1);
        c.setColor(Assets.color("ko_red", a));
        if (dashed) {
            for (int x = 0; x < len; x += 8) c.fillRect(x, -1, 5, 2); // 5px 선 + 3px 틈
        } else {
            c.fillRect(0, -1, len, 2);
        }
        c.dispose();
    }
}
