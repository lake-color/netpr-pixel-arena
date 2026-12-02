package pixelarena.client.battle.effect;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import pixelarena.client.Sprites;
import pixelarena.common.Game;

// 이펙트 그림을 놓는 공통 방법: 칸 하나, 늘인 빔, 발밑에 세운 칸, 방향대로 돌린 그림.
final class FxDraw {
    private FxDraw() {
    }

    // 칸 하나를 (cx, cy) 중심에 size 크기로. 방향이 있으면 칸 위쪽이 그 방향을 향하게 돌린다. 그림이 없으면 원.
    static void drawCell(Graphics2D g, BufferedImage img, double cx, double cy, double size, double dirX,
                                 double dirY, float alpha, Color fallback) {
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        if (img != null) {
            drawRotated(g, img, cx, cy, size, dirX, dirY);
        } else {
            g.setColor(fallback);
            g.setStroke(new BasicStroke(2f));
            g.draw(new Ellipse2D.Double(cx - size / 4, cy - size / 4, size / 2, size / 2));
            g.setStroke(new BasicStroke(1f));
        }
        g.setComposite(saved);
    }

    // 레이저: 가로로 그려진 칸(5열 7행)을 (x1, y1) → (x2, y2) 방향으로 돌려 길이만큼 늘린다.
    static void drawBeam(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2,
                                 float alpha) {
        drawBeam(g, img, x1, y1, x2, y2, alpha, Sprites.CELL);
    }

    // 칸 세로 길이를 height 로 줄여 그린다(가는 선).
    static void drawBeam(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2,
                                 float alpha, int height) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (len < 1) {
            return;
        }
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        AffineTransform t = g.getTransform();
        g.translate((x1 + x2) / 2, (y1 + y2) / 2);
        g.rotate(Math.atan2(y2 - y1, x2 - x1));
        if (img != null) {
            int h = height;
            g.drawImage(img, (int) (-len / 2), -h / 2, (int) Math.ceil(len), h, null);
        } else {
            g.setColor(new Color(170, 120, 255));
            g.fillRect((int) (-len / 2), -1, (int) len, 3);
        }
        g.setTransform(t);
        g.setComposite(saved);
    }

    // 칸 아래 중앙(바닥)을 캐릭터 발밑((x, y) = 캐릭터 중심)에 맞춰 그린다. 촉수·결정 분출·마법진처럼 바닥에서 솟는 그림용.
    static void drawFoot(Graphics2D g, BufferedImage img, double x, double y, double size, float alpha,
                                 Color team) {
        double feet = y + Game.BODY_HALF_H;
        drawCell(g, img, x, feet - size * (Sprites.FOOT_Y - Sprites.CELL / 2.0) / Sprites.CELL, size, 0, 0, alpha,
                team);
    }

    // 이미지 위쪽이 진행 방향을 향하도록 돌려서 그린다.
    static void drawRotated(Graphics2D g, BufferedImage img, double cx, double cy, double size,
                                    double dirX, double dirY) {
        AffineTransform saved = g.getTransform();
        g.translate(cx, cy);
        if (dirX != 0 || dirY != 0) {
            g.rotate(Math.atan2(dirY, dirX) + Math.PI / 2);
        }
        g.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        g.setTransform(saved);
    }
}
