package arena.client.battle.character.fx;

import arena.client.ui.DrawImage;
import arena.client.ui.Sprites;
import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;

// 노바: 조준선 → 총구에서 레이저 + 폭발, 궁극기 중엔 몸에 오라
public final class NovaFx extends Fx {
    private static final String DIR = "characters/nova/fx/";

    NovaFx(int me) {
        super(me);
    }

    @Override
    void draw(Graphics2D g, ViewEffect e) {
        double r = e.size();
        float t = e.progress();
        switch (e.kind()) {
            case NOVA_AIM -> DrawImage.centered(g, teamCell(e, DIR + "aim.png", 0), e.x(), e.y(), 2.4 * r, 0.6 + 0.4 * t);
            case NOVA_BLAST -> DrawImage.centered(g, teamCell(e, DIR + "blast.png", 0), e.x(), e.y(), 2.6 * r, 1 - 0.7 * t);
            case NOVA_BLAST_EMPOWERED -> DrawImage.centered(g, teamCell(e, DIR + "blast_empowered.png", 0), e.x(), e.y(), 2.6 * r, 1 - 0.7 * t);
            case NOVA_LASER -> { // 레이저: 총구 (발사 칸 그림 안 좌표) → 조준선
                Point2D muzzle = ownerPoint(e, 45, 9, 13, 49);
                DrawImage.between(g, teamCell(e, DIR + "laser.png", 0), muzzle.getX(), muzzle.getY(), e.x2(), e.y2(), Sprites.CELL, 1 - t * t);
            }
        }
    }

    // 궁극기 오라: 두 장 번갈아 반투명 (상대 쪽은 정면 그림)
    public static void aura(Graphics2D g, long clock, boolean mine, int left, int top) {
        String path = DIR + (mine ? "aura.png" : "aura_front.png");
        BufferedImage aura = Sprites.cell(path, Sprites.CELL, (int) (clock / 120 % 2));
        DrawImage.at(g, aura, left, top, Sprites.CELL, Sprites.CELL, 0.45);
    }
}
