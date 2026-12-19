package arena.client.battle.character.fx;

import arena.client.ui.Assets;
import arena.client.ui.Draw;
import arena.client.ui.Sprites;
import arena.common.EffectKind;
import arena.common.Game;
import arena.common.Net;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;

// 캐릭터 하나(또는 카드)의 이펙트 그리기 부모: 그림 고르기·놓기 도구를 같이 씀
// - 그림은 주인 색 테두리로 구워 둠: 내 것 = <이름>_blue.png, 상대 것 = <이름>_red.png
// - 그림 줄(가로로 칸이 이어진 PNG)에서 진행도에 맞는 칸을 골라 그림
abstract class Fx {
    // 이펙트 하나를 내 화면 좌표로 바꾼 것. progress 0 → 1, mine = 내 것이면 true
    record ViewEffect(EffectKind kind, int owner, double x, double y, double x2, double y2, double size,
                  float progress, boolean mine) {
    }

    protected final int me;
    Net.State snap; // 이번 프레임 상태 (Effects 가 매 프레임 넣음)
    long now; // 동작 시계 (궁극기 정지 중엔 멈춤)

    Fx(int me) {
        this.me = me;
    }

    // 이펙트 하나 그리기 (종류는 e.kind)
    abstract void draw(Graphics2D g, ViewEffect e);

    // 주인 색 그림 경로: "a/b.png" → 내 것 "a/b_blue.png", 상대 것 "a/b_red.png"
    static String teamPath(String path, boolean mine) {
        return path.replace(".png", mine ? "_blue.png" : "_red.png");
    }

    // 이 이펙트 주인 색의 그림 경로
    static String teamPath(ViewEffect e, String path) {
        return teamPath(path, e.mine());
    }

    // 주인 색 이름 (colors.properties): 내 것 mine, 상대 것 enemy
    static String ownerColor(ViewEffect e) {
        return e.mine() ? "mine" : "enemy";
    }

    // 주인 색 그림 줄의 index 번째 64px 칸
    static BufferedImage cell(ViewEffect e, String path, int index) {
        return Sprites.cell(teamPath(e, path), Sprites.CELL, index);
    }

    // 주인 색 그림 줄에서 진행도에 맞는 칸: 앞 count 칸을 진행도 0 → 1 동안 넘김
    static BufferedImage frame(ViewEffect e, String path, int count) {
        return byProgress(Sprites.cells(teamPath(e, path), 0), e.progress(), count);
    }

    // 그림 줄 전체를 진행도 0 → 1 동안 넘김
    static BufferedImage frame(ViewEffect e, String path) {
        BufferedImage[] frames = Sprites.cells(teamPath(e, path), 0);
        return byProgress(frames, e.progress(), frames.length);
    }

    // 진행도 → 칸 (앞 count 칸 사이에서)
    static BufferedImage byProgress(BufferedImage[] frames, double progress, int count) {
        return frames[Math.min(frames.length - 1, (int) (progress * count))];
    }

    // 그림 줄을 80ms 마다 한 칸씩 계속 반복
    BufferedImage looping(String path) {
        BufferedImage[] frames = Sprites.cells(path, 0);
        return frames[(int) (Math.floorMod(now, 80L * frames.length) / 80)];
    }

    // 두 점을 모서리로 하는 칸 (역장·밤), 슬롯 1 화면은 뒤집혀서 어느 점이 왼쪽 위인지 다름
    static Rectangle area(ViewEffect e) {
        int left = (int) Math.round(Math.min(e.x(), e.x2()));
        int top = (int) Math.round(Math.min(e.y(), e.y2()));
        int w = (int) Math.round(Math.abs(e.x2() - e.x()));
        int h = (int) Math.round(Math.abs(e.y2() - e.y()));
        return new Rectangle(left, top, w, h);
    }

    // 주인 캐릭터 그림(64×64) 안의 한 점(총구·손끝)을 전장 좌표로, 뒷모습·정면 좌표가 다름
    // 주인이 숨어서 안 보이면 서버가 보낸 시작점
    Point2D ownerPoint(ViewEffect e, int backX, int backY, int frontX, int frontY) {
        Game.PlayerView p = snap.player(e.owner());
        if (p == null) return new Point2D.Double(e.x(), e.y());
        boolean back = e.owner() == me;
        double left = Game.viewX(me, p.x()) - Sprites.CELL / 2.0;
        double top = Game.viewY(me, p.y()) + Game.BODY_HALF_H - Sprites.FOOT_Y;
        return new Point2D.Double(left + (back ? backX : frontX), top + (back ? backY : frontY));
    }

    // 진행도 fadeStart 까지 alpha 유지, 그 뒤 끝까지 endAlpha 로 줄어듦
    static double holdThenFade(ViewEffect e, double alpha, double fadeStart, double endAlpha) {
        float t = e.progress();
        return t < fadeStart ? alpha : endAlpha + (alpha - endAlpha) * (1 - t) / (1 - fadeStart);
    }

    // 크기 size 정사각형, 가운데 (cx, cy)
    static void drawCentered(Graphics2D g, BufferedImage img, double cx, double cy, double size, double alpha) {
        drawRotated(g, img, cx, cy, size, 0, 0, alpha);
    }

    // 그림 위쪽이 (dx, dy) 방향을 보게 돌려서 (0, 0 이면 안 돌림)
    static void drawRotated(Graphics2D g, BufferedImage img, double cx, double cy, double size, double dx, double dy, double alpha) {
        Graphics2D c = Draw.withAlpha(g, alpha);
        c.translate(cx, cy);
        if (dx != 0 || dy != 0) c.rotate(Math.atan2(dy, dx) + Math.PI / 2);
        c.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        c.dispose();
    }

    // 그림 칸의 발밑 자리를 대상의 발에 맞춰서 (촉수·마법진·역장 분출)
    static void drawOnFeet(Graphics2D g, BufferedImage img, double cx, double cy, double size, double alpha) {
        double feet = cy + Game.BODY_HALF_H;
        drawCentered(g, img, cx, feet - size * (Sprites.FOOT_Y - Sprites.CELL / 2.0) / Sprites.CELL, size, alpha);
    }

    // 그림을 두 점 사이 길이로 늘려 돌림 (빔·실), thickness = 굵기
    static void stretch(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2, int thickness, double alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        Graphics2D c = Draw.withAlpha(g, alpha);
        c.translate((x1 + x2) / 2, (y1 + y2) / 2);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.drawImage(img, (int) (-len / 2), -thickness / 2, (int) Math.ceil(len), thickness, null);
        c.dispose();
    }

    // 판정 띠 (류헌 피격선·페르세포네 참격 예고): 옅은 띠 + 위아래 주인 색 선 + 가운데 붉은 선 (dashed = 점선)
    static void hitLine(Graphics2D g, ViewEffect e, double x1, double y1, double x2, double y2, double alpha, boolean dashed) {
        int len = (int) Math.round(Math.hypot(x2 - x1, y2 - y1));
        int half = (int) Math.round(e.size() / 2);
        Graphics2D c = (Graphics2D) g.create();
        c.translate(x1, y1);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.setColor(Assets.color("band_fill", alpha / 3));
        c.fillRect(0, -half, len, half * 2);
        c.setColor(Assets.color(ownerColor(e), alpha * 2 / 3));
        c.fillRect(0, -half - 1, len, 1);
        c.fillRect(0, half, len, 1);
        c.setColor(Assets.color("ko_red", alpha));
        if (dashed) {
            for (int x = 0; x < len; x += 8) c.fillRect(x, -1, 5, 2); // 5px 선 + 3px 틈
        } else {
            c.fillRect(0, -1, len, 2);
        }
        c.dispose();
    }
}
