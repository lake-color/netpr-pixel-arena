package pixelarena.client.battle.effect;

import static pixelarena.client.battle.effect.FxDraw.drawBeam;
import static pixelarena.client.battle.effect.FxDraw.drawCell;
import static pixelarena.common.Game.EffectKind.*;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.EnumSet;
import java.util.Set;
import pixelarena.client.Sprites;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;

// 페르세포네: 장미 빔(손끝에서), 적중 꽃·속박, 궁극기 밤·참격 예고·참격·마지막 큰 참격.
// 왕좌(PERSEPHONE_THRONE)는 대전 화면이 캐릭터 그림을 바꿔 그린다.
final class PersephoneFx extends CharacterFx {
    // 페르세포네 공격 동작 발사 프레임(5번째 칸)의 손끝 위치(칸 안 좌표). 뒷모습 / 정면(좌우 반전해서 씀).
    private static final int[] FINGER_BACK = {43, 26};
    private static final int[] FINGER_FRONT = {64 - 52, 30};

    PersephoneFx(EffectRenderer r) {
        super(r, "persephone");
    }

    @Override
    Set<EffectKind> kinds() {
        return EnumSet.of(PERSEPHONE_BEAM, PERSEPHONE_BURST, PERSEPHONE_ROOT, PERSEPHONE_NIGHT, PERSEPHONE_THRONE,
                PERSEPHONE_SLASH_WARN, PERSEPHONE_SLASH, PERSEPHONE_FINAL);
    }

    @Override
    boolean onGround(EffectKind kind) {
        return kind == PERSEPHONE_NIGHT || kind == PERSEPHONE_SLASH_WARN;
    }

    @Override
    void draw(Graphics2D g, Shot s) {
        Game.EffectView e = s.e();
        double x = s.x();
        double y = s.y();
        double x2 = s.x2();
        double y2 = s.y2();
        float t = s.t();
        Color team = s.team();
        Sprites persephone = sprites();
        switch (e.kind()) {
            // 페르세포네: 빔 = 손끝에서, 적중 꽃·속박은 캐릭터 앞에 진하게(두 번 겹쳐 그림).
            // 참격은 임시로 코드가 그린 붉은 장미 가지
            case PERSEPHONE_BEAM -> { // 곧게: 이 화면에 보이는 손끝에서(판정선은 뒷모습·정면 손끝의 가운데)
                double[] finger = EffectRenderer.spritePoint(s.snap(), e.ownerSlot(), s.me(), FINGER_BACK,
                        FINGER_FRONT);
                if (finger != null) {
                    x = finger[0];
                    y = finger[1];
                }
                drawLaser(g, persephone == null ? null : persephone.fx("beam"), x, y, x, y2, 1 - t * t);
            }
            case PERSEPHONE_BURST -> {
                float a = t < 0.6f ? 1 : (1 - t) / 0.4f;
                BufferedImage img = r.fx(persephone, "burst", 0, team);
                drawCell(g, img, x, y, Sprites.CELL, 0, 0, a, team);
                drawCell(g, img, x, y, Sprites.CELL, 0, 0, a, team);
            }
            case PERSEPHONE_ROOT -> {
                float a = t < 0.85f ? 1 : (1 - t) / 0.15f;
                BufferedImage img = r.fx(persephone, "root", 0, team);
                drawCell(g, img, x, y + 4, Sprites.CELL, 0, 0, a, team);
                drawCell(g, img, x, y + 4, Sprites.CELL, 0, 0, a, team);
            }
            case PERSEPHONE_NIGHT -> drawNight(g, x, y, x2, y2, e.size());
            case PERSEPHONE_THRONE -> { } // BattleScreen.drawPlayer 에서 캐릭터 그림을 바꾼다
            case PERSEPHONE_SLASH_WARN -> drawRoseBranch(g, x, y, x2, y2, e.size(), 0.3f + 0.6f * t, team, false);
            case PERSEPHONE_SLASH -> {
                if (!drawSlashArt(g, x, y, x2, y2, e.size(), t, team)) {
                    drawRoseBranch(g, x, y, x2, y2, e.size() * (1.3 - t * 0.3), 1 - t * t, team, true);
                }
            }
            case PERSEPHONE_FINAL -> drawFinalSlash(g, x, y, x2, y2, e.size(), t, team);
            default -> {
            }
        }
    }

    // 페르세포네 빔 = 장미 한 줄기: 그림(fx/beam.png, 1열 7행)은 왼쪽이 가는 줄기, 오른쪽 끝(x 49 ~ 63)이 꽃.
    //   꽃을 손끝 (x1, y1)에 두고, 줄기는 벽 (x2, y2)까지 한 줄로: 벽 쪽 끝은 가늘어지는 부분(x 1 ~ 12),
    //   나머지는 줄기에서 가장 고른 세로 한 줄(x 30)을 늘려 이음매 없이 그린다.
    private static final int[] ROSE_TAPER = {1, 12};
    private static final int ROSE_STEM_COLUMN = 30;
    private static final int[] ROSE_BLOOM = {49, 64};
    private static final double ROSE_SCALE = 1.5;

    private void drawLaser(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2, float alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (len < 1) {
            return;
        }
        if (img == null) {
            drawBeam(g, null, x1, y1, x2, y2, alpha);
            return;
        }
        int h = (int) Math.round(Sprites.CELL * ROSE_SCALE);
        int bloomW = (int) Math.round((ROSE_BLOOM[1] - ROSE_BLOOM[0]) * ROSE_SCALE);
        int bloomCenter = (int) Math.round((56 - ROSE_BLOOM[0]) * ROSE_SCALE); // 꽃 가운데 = 칸 x 56
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        AffineTransform t = g.getTransform();
        g.translate(x1, y1); // 원점 = 손끝, -x = 벽 쪽
        g.rotate(Math.atan2(y1 - y2, x1 - x2));
        int stemEnd = -bloomCenter;
        int wall = (int) Math.round(-len);
        int taperW = (int) Math.round((ROSE_TAPER[1] - ROSE_TAPER[0]) * ROSE_SCALE);
        g.drawImage(img.getSubimage(ROSE_TAPER[0], 0, ROSE_TAPER[1] - ROSE_TAPER[0], Sprites.CELL),
                wall, -h / 2, taperW, h, null);
        if (stemEnd > wall + taperW) {
            g.drawImage(img.getSubimage(ROSE_STEM_COLUMN, 0, 1, Sprites.CELL),
                    wall + taperW, -h / 2, stemEnd - wall - taperW, h, null);
        }
        g.drawImage(img.getSubimage(ROSE_BLOOM[0], 0, ROSE_BLOOM[1] - ROSE_BLOOM[0], Sprites.CELL),
                stemEnd, -h / 2, bloomW, h, null);
        g.setTransform(t);
        g.setComposite(saved);
    }

    // 페르세포네 궁극기 밤: 상대 진영을 검게 덮고, 마지막 참격 전에는 밝아진다(bright 0 → 1).
    private static void drawNight(Graphics2D g, double x1, double y1, double x2, double y2, float bright) {
        int left = (int) Math.round(Math.min(x1, x2));
        int top = (int) Math.round(Math.min(y1, y2));
        int w = (int) Math.round(Math.abs(x2 - x1));
        int h = (int) Math.round(Math.abs(y2 - y1));
        g.setColor(new Color(8, 0, 6, (int) (215 * (1 - bright))));
        g.fillRect(left, top, w, h);
        if (bright > 0) {
            g.setColor(new Color(255, 235, 240, (int) (150 * bright)));
            g.fillRect(left, top, w, h);
        }
    }

    // 붉은 장미 가지(임시 그림, 참격 이미지가 오면 교체): (x1, y1) → (x2, y2), 굵기 width.
    // slash = false 면 가늘게 예고선만.
    private static void drawRoseBranch(Graphics2D g, double x1, double y1, double x2, double y2, double width,
                                       float alpha, Color team, boolean slash) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (len < 1 || alpha <= 0) {
            return;
        }
        int a = (int) (255 * Math.max(0, Math.min(1, alpha)));
        AffineTransform saved = g.getTransform();
        g.translate(x1, y1);
        g.rotate(Math.atan2(y2 - y1, x2 - x1));
        if (!slash) { // 예고: 맞는 폭 그대로 옅은 붉은 띠 + 주인 색 테두리 + 가운데 붉은 점선
            int hw = (int) Math.round(width / 2);
            g.setColor(new Color(200, 20, 50, a / 4));
            g.fillRect(0, -hw, (int) len, hw * 2);
            g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a * 2 / 3));
            g.fillRect(0, -hw - 1, (int) len, 1);
            g.fillRect(0, hw, (int) len, 1);
            g.setColor(new Color(240, 40, 70, a));
            for (int x = 0; x < len; x += 8) {
                g.fillRect(x, -1, 5, 2);
            }
            g.setTransform(saved);
            return;
        }
        double hw = width / 2;
        g.setColor(new Color(140, 0, 25, a / 3)); // 베인 자리 붉은 기운
        g.fillRect(0, (int) -hw, (int) len, (int) width);
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a / 2)); // 주인 색 테두리
        g.fillRect(0, (int) -hw - 1, (int) len, 1);
        g.fillRect(0, (int) hw, (int) len, 1);
        // 줄기: 살짝 굽이치는 가지
        int stem = Math.max(2, (int) (width * 0.22));
        for (int x = 0; x < len; x += 2) {
            int wy = (int) Math.round(Math.sin(x / 11.0) * hw * 0.18);
            g.setColor(new Color(170, 15, 40, a));
            g.fillRect(x, wy - stem / 2, 2, stem);
            g.setColor(new Color(255, 120, 140, a));
            g.fillRect(x, wy - stem / 2, 2, 1);
        }
        // 가시: 위아래 번갈아
        g.setColor(new Color(90, 0, 18, a));
        int thorn = Math.max(2, (int) (hw * 0.5));
        for (int x = 6, i = 0; x < len; x += 9, i++) {
            int wy = (int) Math.round(Math.sin(x / 11.0) * hw * 0.18);
            int dir = i % 2 == 0 ? -1 : 1;
            for (int k = 0; k < thorn; k++) {
                g.fillRect(x + k, wy + dir * (stem / 2 + k), 1, 1);
            }
        }
        // 장미 송이
        for (int x = 30; x < len - 10; x += 64) {
            int wy = (int) Math.round(Math.sin(x / 11.0) * hw * 0.18);
            int r = Math.max(3, (int) (hw * 0.45));
            g.setColor(new Color(200, 20, 50, a));
            g.fillOval(x - r, wy - r, r * 2, r * 2);
            g.setColor(new Color(110, 0, 20, a));
            g.fillOval(x - r / 2, wy - r / 2, r, r);
            g.setColor(new Color(255, 150, 170, a));
            g.fillRect(x - r + 1, wy - r + 1, 2, 1);
        }
        g.setTransform(saved);
    }

    // 참격 그림(characters/persephone/fx/slash_1~3.png: 나타남 / 가득 / 사라짐, 543×64, 가운데 가로줄 = 베는 선).
    // 그림의 덩굴 띠(약 24px)가 판정 폭 width 와 맞도록 width / 24 배로 그리고, 선 길이만큼 가운데를 잘라 쓴다(모자라면 이어 붙임).
    // 그림이 없으면 false → 코드로 그린 장미 가지.
    private static final double SLASH_ART_BAND = 24;

    private boolean drawSlashArt(Graphics2D g, double x1, double y1, double x2, double y2, double width, float t,
                                 Color team) {
        BufferedImage img = r.image("characters/persephone/fx/slash_" + (t < 0.2f ? 1 : t < 0.65f ? 2 : 3) + ".png");
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) {
            return img != null;
        }
        double k = width / SLASH_ART_BAND;
        int w = (int) Math.round(img.getWidth() * k);
        int h = (int) Math.round(img.getHeight() * k);
        float alpha = t < 0.8f ? 1 : (1 - t) / 0.2f;
        AffineTransform saved = g.getTransform();
        Composite comp = g.getComposite();
        g.translate((x1 + x2) / 2, (y1 + y2) / 2);
        g.rotate(Math.atan2(y2 - y1, x2 - x1));
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect((int) Math.floor(-len / 2), -h, (int) Math.ceil(len) + 1, h * 2);
        double start = w >= len ? -w / 2.0 : -len / 2;
        for (double x = start; x < len / 2; x += w) {
            c.drawImage(img, (int) Math.round(x), -h / 2, w, h, null);
        }
        c.dispose();
        int a = (int) (150 * Math.max(0, Math.min(1, alpha))); // 주인 색 얇은 테두리(미러전 구분)
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a));
        int hw = (int) Math.round(width / 2);
        g.fillRect((int) Math.floor(-len / 2), -hw - 1, (int) Math.ceil(len), 1);
        g.fillRect((int) Math.floor(-len / 2), hw, (int) Math.ceil(len), 1);
        g.setComposite(comp);
        g.setTransform(saved);
        return true;
    }

    // 마지막 큰 참격: 가로 띠(높이 h)에 굵은 장미 가지 여러 줄 + 하얀 섬광.
    private void drawFinalSlash(Graphics2D g, double x1, double y1, double x2, double y2, double h, float t,
                                Color team) {
        double cy = (y1 + y2) / 2;
        int left = (int) Math.round(Math.min(x1, x2));
        int w = (int) Math.round(Math.abs(x2 - x1));
        int a = (int) (255 * (1 - t));
        g.setColor(new Color(255, 240, 245, (int) (200 * Math.max(0, 1 - t * 3)))); // 처음 번쩍
        g.fillRect(left, (int) (cy - h / 2), w, (int) h);
        g.setColor(new Color(120, 0, 20, a / 2));
        g.fillRect(left, (int) (cy - h / 2), w, (int) h);
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a));
        g.fillRect(left, (int) (cy - h / 2), w, 1);
        g.fillRect(left, (int) (cy + h / 2) - 1, w, 1);
        for (int i = -2; i <= 2; i++) {
            double oy = cy + i * h / 5.5;
            double tilt = (i % 2 == 0 ? 1 : -1) * h * 0.08;
            if (!drawSlashArt(g, left, oy - tilt, left + w, oy + tilt, h / 5, t, team)) {
                drawRoseBranch(g, left, oy - tilt, left + w, oy + tilt, h / 5, 1 - t, team, true);
            }
        }
    }
}
