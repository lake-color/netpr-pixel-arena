package arena.client.ui;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;

// 그림·도형 그리기 도구: 모든 화면·이펙트가 그림은 여기서 그림 (alpha = 투명도 0~1)
// - at: 왼쪽 위 기준, centered: 가운데 기준, rotated: 가운데 기준 + 방향, between: 두 점 사이로 늘림, fit: 칸 안에 비율 유지
public final class DrawImage {
    private DrawImage() {
    }

    // 왼쪽 위 (x, y) 에 w×h
    public static void at(Graphics2D g, BufferedImage img, int x, int y, int w, int h) {
        g.drawImage(img, x, y, w, h, null);
    }

    public static void at(Graphics2D g, BufferedImage img, int x, int y, int w, int h, double alpha) {
        Graphics2D c = withAlpha(g, alpha);
        c.drawImage(img, x, y, w, h, null);
        c.dispose();
    }

    public static void at(Graphics2D g, String path, int x, int y, int w, int h) {
        at(g, Assets.image(path), x, y, w, h);
    }

    public static void at(Graphics2D g, String path, Rectangle r) {
        at(g, Assets.image(path), r.x, r.y, r.width, r.height);
    }

    // 가운데가 (cx, cy) 인 size×size
    public static void centered(Graphics2D g, BufferedImage img, double cx, double cy, double size, double alpha) {
        centered(g, img, cx, cy, size, size, alpha);
    }

    // 가운데가 (cx, cy) 인 w×h
    public static void centered(Graphics2D g, BufferedImage img, double cx, double cy, double w, double h, double alpha) {
        Graphics2D c = withAlpha(g, alpha);
        c.translate(cx, cy);
        c.drawImage(img, (int) (-w / 2), (int) (-h / 2), (int) w, (int) h, null);
        c.dispose();
    }

    // 가운데가 (cx, cy) 인 size×size, 그림 위쪽이 (dx, dy) 방향을 보게 돌림 (0, 0 이면 안 돌림)
    public static void rotated(Graphics2D g, BufferedImage img, double cx, double cy, double size, double dx, double dy, double alpha) {
        Graphics2D c = withAlpha(g, alpha);
        c.translate(cx, cy);
        if (dx != 0 || dy != 0) c.rotate(Math.atan2(dy, dx) + Math.PI / 2);
        c.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        c.dispose();
    }

    // 그림을 (x1, y1) → (x2, y2) 길이로 늘려 그 방향으로 돌림 (빔·실), thickness = 굵기
    public static void between(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2, int thickness, double alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        Graphics2D c = withAlpha(g, alpha);
        c.translate((x1 + x2) / 2, (y1 + y2) / 2);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.drawImage(img, (int) (-len / 2), -thickness / 2, (int) Math.ceil(len), thickness, null);
        c.dispose();
    }

    // 칸(x, y, w, h) 안에 비율을 지켜 가운데로
    public static void fit(Graphics2D g, BufferedImage img, double x, double y, double w, double h) {
        double scale = Math.min(w / img.getWidth(), h / img.getHeight());
        double dw = img.getWidth() * scale;
        double dh = img.getHeight() * scale;
        g.drawImage(img, (int) Math.round(x + (w - dw) / 2), (int) Math.round(y + (h - dh) / 2), (int) Math.round(dw), (int) Math.round(dh), null);
    }

    public static void fit(Graphics2D g, String path, double x, double y, double w, double h) {
        fit(g, Assets.image(path), x, y, w, h);
    }

    // 모서리를 cut 만큼 비스듬히 깎은 사각형 (HUD 칸, 결과 얼굴 테두리, 키 설정 칸)
    public static Polygon chamfer(int x, int y, int w, int h, int cut) {
        return new Polygon(new int[]{x + cut, x + w - cut, x + w, x + w, x + w - cut, x + cut, x, x},
                new int[]{y, y, y + cut, y + h - cut, y + h, y + h, y + h - cut, y + cut}, 8);
    }

    // 투명도(0~1)를 건 복사본, 다 쓰면 dispose
    public static Graphics2D withAlpha(Graphics2D g, double alpha) {
        Graphics2D c = (Graphics2D) g.create();
        c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, Math.min(1, alpha))));
        return c;
    }
}
