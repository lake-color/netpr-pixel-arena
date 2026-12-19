package arena.client.battle.character.fx;

import arena.client.ui.DrawImage;
import arena.client.ui.Sprites;
import arena.common.EffectKind;
import arena.common.Game;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

// 류헌: 날아가는 비도 → 벽에 박힘 → 피격선 → 돌아오는 비도, 궁극기 9칸 타격
final class RyuheonFx extends Fx {
    private static final String DIR = "characters/ryuheon/fx/";

    RyuheonFx(int me) {
        super(me);
    }

    @Override
    void draw(Graphics2D g, ViewEffect e) {
        float t = e.progress();
        double dx = e.x2() - e.x();
        double dy = e.y2() - e.y();
        switch (e.kind()) {
            case RYUHEON_LINE -> hitLine(g, e, e.x(), e.y(), e.x2(), e.y2(), 0.35 + 0.45 * t, false);
            case RYUHEON_STRIKE, RYUHEON_SHURIKEN -> ultimateCell(g, e);
            case RYUHEON_STUCK -> DrawImage.rotated(g, teamCell(e, DIR + "dagger_stuck.png", 0), e.x(), e.y(), 64, dx, dy, 1);
            case RYUHEON_SLASH -> DrawImage.rotated(g, progressFrame(e, DIR + "slash.png", 4), e.x(), e.y(), 64, dx, dy, 1);
            case RYUHEON_HIT -> DrawImage.centered(g, progressFrame(e, DIR + "hit.png", 4), e.x(), e.y(), 48, 1);
            case RYUHEON_RETURN -> { // 남은 피격선 + 돌아오는 비도 (벽 → 던진 자리)
                double cx = e.x() + dx * t;
                double cy = e.y() + dy * t;
                hitLine(g, e, cx, cy, e.x2(), e.y2(), 0.8, false);
                dagger(g, e, cx, cy, dx, dy);
            }
            case RYUHEON_DAGGER -> dagger(g, e, e.x(), e.y(), dx, dy); // 날아가는 비도
        }
    }

    // 비도 + 뒤 잔상 (구운 그림 줄 60ms 반복), 칼끝 = 날아가는 방향
    private void dagger(Graphics2D g, ViewEffect e, double cx, double cy, double dx, double dy) {
        BufferedImage[] frames = Sprites.cells(teamPath(e, DIR + "dagger_trail.png"), 0);
        DrawImage.rotated(g, frames[(int) (clock / 60 % frames.length)], cx, cy, Sprites.CELL + 28, dx, dy, 1);
    }

    // 궁극기 9칸 중 하나 (칸 번호 = 행×3+열): 수리검은 오래 돎, 단검(0·4·6) 꽂힘, 나머지 베기
    private void ultimateCell(Graphics2D g, ViewEffect e) {
        double worldX = Game.viewX(me, e.x()); // 화면 좌표를 한 번 더 뒤집으면 서버 좌표
        double worldY = Game.viewY(me, e.y());
        int col = (int) (worldX / (Game.FIELD_W / 3.0));
        int row = (int) ((worldY % (Game.FIELD_H / 2.0)) / (Game.FIELD_H / 6.0));
        int cell = row * 3 + col;
        double size = e.size() * 2.4;
        float t = e.progress();
        if (e.kind() != EffectKind.RYUHEON_SHURIKEN) {
            String name = cell == 0 || cell == 4 || cell == 6 ? "ult_dagger" : "ult_slash_" + cell;
            DrawImage.centered(g, teamCell(e, DIR + name + ".png", Math.min(5, (int) (t * 6))), e.x(), e.y(), size, 1);
            return;
        }

        // 수리검: 돌며 사라짐
        BufferedImage shuriken = teamCell(e, DIR + "ult_shuriken.png", (int) (clock / 60 % 4));
        Graphics2D c = (Graphics2D) g.create();
        c.translate(e.x(), e.y());
        c.rotate(Math.toRadians(cell * 30) + t * Math.PI * 3); // 칸마다 다른 각도에서 1.5바퀴
        if (cell % 2 == 1) c.scale(-1, 1);
        DrawImage.centered(c, shuriken, 0, 0, size, t < 0.75f ? 1 : (1 - t) / 0.25f);
        c.dispose();
    }
}
