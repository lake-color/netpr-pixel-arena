package pixelarena.client.battle;

import static pixelarena.client.battle.EffectRenderer.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import pixelarena.client.asset.Sprites;
import pixelarena.client.ui.Draw;
import pixelarena.common.Game;

// 류헌: 비도(잔상 포함), 피격선, 궁극기 9칸(박힌 비도·적중·베기 그림은 표)
final class RyuheonFx {
    private static final String TRAIL = "characters/ryuheon/fx/dagger_trail.png"; // 비도 + 뒤 잔상 두 겹(구움)
    private static final int TRAIL_SIZE = Sprites.CELL + 28; // 위아래 잔상 여유 14px

    private RyuheonFx() {
    }

    static void draw(EffectRenderer r, Graphics2D g, Shot s) {
        double dx = s.x2() - s.x();
        double dy = s.y2() - s.y();
        float t = s.t();
        Color team = s.team();
        switch (s.e().kind()) {
            case RYUHEON_LINE -> drawBand(g, s.x(), s.y(), s.x2(), s.y2(), s.e().size(), 0.35f + 0.45f * t, team,
                    false);
            case RYUHEON_STRIKE -> drawStrike(r, g, s.e(), s.x(), s.y(), t, team);
            default -> { // 날아가는·돌아오는 비도: 9행 1~6열 반복, 칼끝 = 진행 방향
                BufferedImage[] f = r.frames(teamPath(TRAIL, team));
                if (f.length == 0 || Math.hypot(dx, dy) < 1e-6) return;
                drawCell(g, f[(int) (r.now() / 60 % f.length)], s.x(), s.y(), TRAIL_SIZE, dx, dy, 1);
            }
        }
    }

    // 궁극기 칸 하나(행×3+열)
    // - 수리검(1·3·8, 12행): 오래 남아 돎
    // - 단검(0·4·6, 11행): 바닥에 꽂힘
    // - 베기(2·5·7, 10행): 초승달, 칸마다 돌리고 뒤집은 그림을 구워 둠(ult_slash_<칸>)
    private static void drawStrike(EffectRenderer r, Graphics2D g, Game.EffectView e, double x, double y, float t,
                                   Color team) {
        int col = Math.max(0, Math.min(2, (int) (e.x() / (Game.FIELD_WIDTH / 3.0))));
        int row = Math.max(0, Math.min(2, (int) ((e.y() % (Game.FIELD_HEIGHT / 2.0)) / (Game.FIELD_HEIGHT / 6.0))));
        int cell = row * 3 + col;
        double size = e.size() * 2.4;
        Sprites ryuheon = r.sprites("ryuheon");
        if (!Game.ryuheonStrikeLingers(cell)) {
            String name = cell == 0 || cell == 4 || cell == 6 ? "ult_dagger" : "ult_slash_" + cell;
            drawCell(g, r.fx(ryuheon, name, Math.min(5, (int) (t * 6)), team), x, y, size, 0, 0, 1);
            return;
        }
        BufferedImage img = r.fx(ryuheon, "ult_shuriken", (int) (r.now() / 60 % 4), team);
        if (img == null) return;
        Graphics2D c = Draw.layer(g, t < 0.75f ? 1 : (1 - t) / 0.25f);
        c.translate(x, y);
        c.rotate(Math.toRadians(cell * 30) + t * Math.PI * 2 * 1.5);
        if (cell % 2 == 1) c.scale(-1, 1);
        c.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        c.dispose();
    }
}
