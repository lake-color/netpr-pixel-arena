package pixelarena.client.battle.effect;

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

// 류헌: 비도(날아감·박힘·회수), 붉은 피격선, 적중·베기, 궁극기 9칸 타격.
final class RyuheonFx extends CharacterFx {
    RyuheonFx(EffectRenderer r) {
        super(r, "ryuheon");
    }

    @Override
    Set<EffectKind> kinds() {
        return EnumSet.of(RYUHEON_DAGGER, RYUHEON_STUCK, RYUHEON_LINE, RYUHEON_RETURN, RYUHEON_HIT, RYUHEON_SLASH,
                RYUHEON_STRIKE);
    }

    @Override
    boolean onGround(EffectKind kind) {
        return kind == RYUHEON_LINE || kind == RYUHEON_STUCK;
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
        Sprites ryuheon = sprites();
        switch (e.kind()) {
            case RYUHEON_DAGGER -> drawDagger(g, ryuheon, x, y, x2 - x, y2 - y, team);
            case RYUHEON_STUCK ->
                    drawCell(g, r.fx(ryuheon, "dagger_stuck", 0, team), x, y, Sprites.CELL, x2 - x, y2 - y, 1, team);
            case RYUHEON_LINE -> drawLine(g, x, y, x2, y2, e.size(), 0.35f + 0.45f * t, team);
            case RYUHEON_RETURN -> drawDagger(g, ryuheon, x, y, x2 - x, y2 - y, team); // 갈 때와 같은 모습으로
            case RYUHEON_HIT -> drawCell(g, r.fx(ryuheon, "hit", (int) (t * 4), team), x, y, 48, 0, 0,
                    1, team);
            case RYUHEON_SLASH -> drawCell(g, r.fx(ryuheon, "slash", (int) (t * 4), team), x, y,
                    Sprites.CELL, x2 - x, y2 - y, 1, team);
            case RYUHEON_STRIKE -> drawStrike(g, ryuheon, e, x, y, t, team);
            default -> {
            }
        }
    }

    // 류헌 비도: 9행 1~6열(초록 독 빛·꼬리가 그려진 비도, 반복) + 옅은 잔상. 칸 위쪽(칼끝)이 진행 방향.
    private void drawDagger(Graphics2D g, Sprites ryuheon, double x, double y, double dx, double dy, Color team) {
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return;
        }
        double ux = dx / len;
        double uy = dy / len;
        BufferedImage img = ryuheon == null ? null : ryuheon.fx("dagger", (int) (r.now() / 60 % 6));
        drawCell(g, img, x - ux * 14, y - uy * 14, Sprites.CELL, dx, dy, 0.12f, team);
        drawCell(g, img, x - ux * 7, y - uy * 7, Sprites.CELL, dx, dy, 0.25f, team);
        drawCell(g, r.outlined(img, team), x, y, Sprites.CELL, dx, dy, 1, team);
    }

    // 류헌 궁극기 칸 하나(행 × 3 + 열). 칸마다 그림·방향·반전을 다르게 한다.
    // 수리검(1·3·8번, 12행 1~4열): 오래 남아 1.5바퀴 돌며 가른다.
    // 단검(0·4·6번, 11행 1~6열): 바닥에 꽂힌다. 베기(2·5·7번, 10행 1~6열): 초승달 베기.
    private void drawStrike(Graphics2D g, Sprites ryuheon, Game.EffectView e, double x, double y, float t,
                            Color team) {
        int col = Math.max(0, Math.min(2, (int) (e.x() / (Game.FIELD_WIDTH / 3.0))));
        int row = Math.max(0, Math.min(2, (int) ((e.y() % (Game.FIELD_HEIGHT / 2.0)) / (Game.FIELD_HEIGHT / 6.0))));
        int cell = row * 3 + col;
        int frame = Math.min(5, (int) (t * 6));
        double angle = 0;
        boolean flipX = cell % 2 == 1;
        boolean flipY = false;
        BufferedImage img;
        float alpha = 1;
        if (Game.ryuheonStrikeLingers(cell)) {
            img = r.fx(ryuheon, "ult_shuriken", (int) (r.now() / 60 % 4), team);
            angle = Math.toRadians(cell * 30) + t * Math.PI * 2 * 1.5;
            alpha = t < 0.75f ? 1 : (1 - t) / 0.25f;
        } else if (cell == 0 || cell == 4 || cell == 6) {
            img = r.fx(ryuheon, "ult_dagger", frame, team); // 바닥에 꽂히는 그림이라 돌리지 않고 좌우만 바꾼다
        } else {
            img = r.fx(ryuheon, "ult_slash", frame, team);
            angle = Math.toRadians((cell * 3 % 4) * 90);
            flipY = cell % 3 == 0;
        }
        double size = e.size() * 2.4;
        if (img == null) {
            drawCell(g, null, x, y, size, 0, 0, alpha, team);
            return;
        }
        Composite saved = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alpha))));
        AffineTransform tr = g.getTransform();
        g.translate(x, y);
        g.rotate(angle);
        g.scale(flipX ? -1 : 1, flipY ? -1 : 1);
        g.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        g.setTransform(tr);
        g.setComposite(saved);
    }

    // 류헌 피격선: 폭 width의 붉은 직사각형.
    private static void drawLine(Graphics2D g, double x1, double y1, double x2, double y2, double width, float alpha,
                                 Color team) {
        int a = (int) (255 * Math.max(0, Math.min(1, alpha)));
        int len = (int) Math.round(Math.hypot(x2 - x1, y2 - y1));
        if (len <= 0) {
            return;
        }
        // (x1, y1) → (x2, y2) 방향으로 돌려 폭 width 띠를 그린다(비도가 대각선으로 날아가도 그 줄 그대로)
        AffineTransform saved = g.getTransform();
        g.translate(x1, y1);
        g.rotate(Math.atan2(y2 - y1, x2 - x1));
        int w = (int) Math.round(width);
        g.setColor(new Color(220, 40, 40, a / 3));
        g.fillRect(0, -w / 2, len, w);
        g.setColor(new Color(team.getRed(), team.getGreen(), team.getBlue(), a)); // 테두리 = 주인 색
        g.drawRect(0, -w / 2, len - 1, w - 1);
        g.drawRect(0, -w / 2 - 1, len - 1, w + 1);
        g.setColor(new Color(255, 70, 60, a));
        g.fillRect(0, -1, len, 2);
        g.setTransform(saved);
    }
}
