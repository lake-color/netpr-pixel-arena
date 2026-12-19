package arena.client.battle.character.fx;

import arena.client.ui.Assets;
import arena.client.ui.Sprites;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.image.BufferedImage;
import java.util.List;

// 오스카: 굴절 레이저 + 맞은 자리 파편, 궁극기 역장 + 역장 피해
final class OscarFx extends Fx {
    private static final String DIR = "characters/oscar_crucia/fx/";

    // 역장 위 결정 조각 하나: 칸 안 위치 비율 x·y, 반짝이는 시간차, 색
    private record Glint(double x, double y, int delayMs, String color) {
    }

    private static final List<Glint> GLINTS = List.of(
            new Glint(0.10, 0.20, 0, "blue"), new Glint(0.30, 0.10, 900, "purple"), new Glint(0.52, 0.28, 1800, "blue"),
            new Glint(0.74, 0.12, 450, "purple"), new Glint(0.92, 0.30, 1350, "blue"), new Glint(0.18, 0.55, 2250, "purple"),
            new Glint(0.40, 0.62, 300, "blue"), new Glint(0.63, 0.50, 1200, "purple"), new Glint(0.86, 0.62, 2100, "blue"),
            new Glint(0.08, 0.88, 1500, "blue"), new Glint(0.30, 0.90, 600, "purple"), new Glint(0.55, 0.86, 2400, "blue"),
            new Glint(0.80, 0.90, 150, "purple"));

    OscarFx(int me) {
        super(me);
    }

    @Override
    void draw(Graphics2D g, ViewEffect e) {
        switch (e.kind()) {
            case OSCAR_FIELD -> field(g, e);
            case OSCAR_HIT -> drawCentered(g, frame(e, DIR + "shatter.png", 3), e.x(), e.y(), 56, holdThenFade(e, 1, 0.7, 0));
            case OSCAR_FIELD_HIT -> drawOnFeet(g, frame(e, DIR + "eruption.png", 4), e.x(), e.y(), 56, holdThenFade(e, 1, 0.7, 0));
            case OSCAR_LASER -> laser(g, e);
        }
    }

    // 레이저: 늘인 몸통 + 양 끝(발사구·착탄) 그림은 빔과 직각
    private void laser(Graphics2D g, ViewEffect e) {
        float alpha = 1 - e.progress() * e.progress();
        double normalX = e.y2() - e.y();
        double normalY = e.x() - e.x2();
        stretch(g, Assets.image(DIR + "beam_body.png"), e.x(), e.y(), e.x2(), e.y2(), Sprites.CELL, alpha);
        drawRotated(g, cell(e, DIR + "beam.png", 0), e.x(), e.y(), 40, normalX, normalY, alpha);
        drawRotated(g, cell(e, DIR + "beam.png", 3), e.x2(), e.y2(), 48, normalX, normalY, alpha);
    }

    // 역장: 남색 바닥 + 큰 마법진 둘이 천천히 돎 + 결정 조각이 시간차로 반짝임, 처음·끝은 서서히
    private void field(Graphics2D g, ViewEffect e) {
        double left = Math.min(e.x(), e.x2());
        double top = Math.min(e.y(), e.y2());
        double w = Math.abs(e.x2() - e.x());
        double h = Math.abs(e.y2() - e.y());
        double cx = left + w / 2;
        double cy = top + h / 2;
        float t = e.progress();
        double fade = Math.min(1, Math.min(t / 0.06, (1 - t) / 0.1)); // 처음 6% 동안 나타나고 마지막 10% 동안 사라짐

        // 바닥
        g.setPaint(new RadialGradientPaint((float) cx, (float) cy, (float) Math.max(w, h) * 0.7f, new float[]{0f, 1f},
                new Color[]{Assets.color("field_center", 90 * fade / 255.0), Assets.color("field_edge2", 150 * fade / 255.0)}));
        g.fillRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));

        // 마법진 둘 (반대로 돎)
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        double pulse = 0.5 + 0.5 * Math.sin(now / 500.0);
        double size = Math.max(w, h) * 1.05;
        double spin = now / 9000.0; // 9초에 1라디안
        BufferedImage purple = Assets.image(DIR + "field_circle_purple.png"); // 큰 원: 천천히 돎
        BufferedImage blue = Assets.image(DIR + "field_circle_blue.png"); // 작은 원: 반대로 1.6배 빠르게
        drawRotated(c, purple, cx, cy, size, Math.cos(spin), Math.sin(spin), (0.5 + 0.2 * pulse) * fade);
        drawRotated(c, blue, cx, cy, size * 0.55, Math.cos(-spin * 1.6), Math.sin(-spin * 1.6), (0.45 + 0.2 * (1 - pulse)) * fade);

        // 결정 조각
        for (Glint glint : GLINTS) {
            double phase = ((now + glint.delayMs()) % 2700) / 2700.0; // 2.7초마다 떠올랐다 사라짐
            double alpha = Math.max(0, Math.sin(phase * Math.PI * 2)) * 0.85 * fade;
            if (alpha <= 0) continue;
            BufferedImage img = Assets.image(DIR + "field_glint_" + glint.color() + ".png");
            drawCentered(c, img, left + w * glint.x(), top + h * glint.y() - phase * 10, 36, alpha);
        }
        c.dispose();
    }
}
