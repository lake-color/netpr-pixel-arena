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
import java.util.List;

// 페르세포네: 장미 빔 + 맞은 자리 꽃·속박 뿌리, 궁극기 왕좌·밤·대각선 참격·마지막 큰 참격
public final class PersephoneFx extends Fx {
    private static final String DIR = "characters/persephone/fx/";

    PersephoneFx(int me, GameData data) {
        super(me, data);
    }

    @Override
    void draw(Graphics2D g, Effect e) {
        float t = e.progress();
        switch (e.kind()) {
            case PERSEPHONE_BEAM -> {
                Point2D finger = ownerPoint(e, 43, 26, 12, 30);
                roseBeam(g, finger.getX(), finger.getY(), finger.getX(), e.y2(), 1 - t * t);
            }
            case PERSEPHONE_BURST -> drawTwice(g, frame(e, DIR + "burst.png", 1), e.x(), e.y(), holdThenFade(e, 1, 0.6, 0));
            case PERSEPHONE_ROOT -> drawTwice(g, frame(e, DIR + "root.png", 1), e.x(), e.y() + 4, holdThenFade(e, 1, 0.85, 0));
            case PERSEPHONE_NIGHT -> night(g, e);
            case PERSEPHONE_SLASH_WARN -> hitLine(g, e, e.x(), e.y(), e.x2(), e.y2(), 0.3 + 0.6 * t, true);
            case PERSEPHONE_SLASH -> slash(g, e);
            case PERSEPHONE_FINAL -> finalSlash(g, e);
            default -> {
                // 왕좌는 캐릭터 뒤에 그림 (throne), 마지막 참격 예고는 밤이 밝아지는 것으로 보임
            }
        }
    }

    // 같은 그림을 두 번 겹쳐 진하게 (64px)
    private static void drawTwice(Graphics2D g, BufferedImage img, double cx, double cy, double alpha) {
        drawCentered(g, img, cx, cy, 64, alpha);
        drawCentered(g, img, cx, cy, 64, alpha);
    }

    // 장미 빔: 꽃 = 손끝, 벽 쪽 = 가는 끝, 사이는 줄기 한 줄(그림 x 30)을 늘림, 그림은 1.5배로
    private static void roseBeam(Graphics2D g, double x1, double y1, double x2, double y2, float alpha) {
        BufferedImage img = Assets.image(DIR + "beam.png");
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) return;
        int h = 96;
        int tipW = 17; // 가는 끝 (그림 x 1~11)
        int bloomW = 23; // 꽃 (그림 x 49~63)
        int wall = (int) Math.round(-len);
        int stemEnd = -11; // 꽃 가운데(그림 x 56)가 손끝에 오도록
        Graphics2D c = Draw.withAlpha(g, alpha);
        c.translate(x1, y1); // 원점 = 손끝, -x 쪽 = 벽
        c.rotate(Math.atan2(y1 - y2, x1 - x2));
        c.drawImage(img.getSubimage(1, 0, 11, Sprites.CELL), wall, -h / 2, tipW, h, null);
        int stemW = stemEnd - wall - tipW;
        if (stemW > 0) c.drawImage(img.getSubimage(30, 0, 1, Sprites.CELL), wall + tipW, -h / 2, stemW, h, null);
        c.drawImage(img.getSubimage(49, 0, 15, Sprites.CELL), stemEnd, -h / 2, bloomW, h, null);
        c.dispose();
    }

    // 밤: 상대 진영을 덮고, 마지막 참격 예고 동안 밝아짐
    private void night(Graphics2D g, Effect e) {
        float bright = 0;
        for (Game.EffectView v : snap.effects()) {
            if (v.kind() == EffectKind.PERSEPHONE_FINAL_WARN && v.owner() == e.owner()) bright = v.progress();
        }
        int left = (int) Math.round(Math.min(e.x(), e.x2()));
        int top = (int) Math.round(Math.min(e.y(), e.y2()));
        int w = (int) Math.round(Math.abs(e.x2() - e.x()));
        int h = (int) Math.round(Math.abs(e.y2() - e.y()));
        g.setColor(Assets.color("night", 215 * (1 - bright) / 255.0));
        g.fillRect(left, top, w, h);
        if (bright <= 0) return;
        g.setColor(Assets.color("night_light", 150 * bright / 255.0));
        g.fillRect(left, top, w, h);
    }

    // 대각선 참격 (slash_1~3: 나타남·가득·사라짐): 덩굴 띠(약 24px)를 판정 폭에 맞게 키우고 길이만큼 이어 붙임
    private void slash(Graphics2D g, Effect e) {
        float t = e.progress();
        int stage = 3;
        if (t < 0.65f) stage = 2;
        if (t < 0.2f) stage = 1;
        BufferedImage img = Assets.image(DIR + "slash_" + stage + ".png");
        double len = Math.hypot(e.x2() - e.x(), e.y2() - e.y());
        if (img == null || len < 1) return;
        double scale = e.size() / 24;
        int w = (int) Math.round(img.getWidth() * scale);
        int h = (int) Math.round(img.getHeight() * scale);
        Graphics2D c = Draw.withAlpha(g, t < 0.8f ? 1 : (1 - t) / 0.2f);
        c.translate((e.x() + e.x2()) / 2, (e.y() + e.y2()) / 2);
        c.rotate(Math.atan2(e.y2() - e.y(), e.x2() - e.x()));
        c.clipRect((int) Math.floor(-len / 2), -h, (int) Math.ceil(len) + 1, h * 2);
        double first = w >= len ? -w / 2.0 : -len / 2; // 한 장보다 짧으면 한 장을 가운데에, 길면 왼쪽 끝부터
        for (double x = first; x < len / 2; x += w) c.drawImage(img, (int) Math.round(x), -h / 2, w, h, null);
        c.setColor(Assets.color(ownerColor(e), 150 / 255.0)); // 위아래 주인 색 선
        int half = (int) Math.round(e.size() / 2);
        c.fillRect((int) Math.floor(-len / 2), -half - 1, (int) Math.ceil(len), 1);
        c.fillRect((int) Math.floor(-len / 2), half, (int) Math.ceil(len), 1);
        c.dispose();
    }

    // 마지막 큰 참격: 구운 18장 (한 장 = 전장 폭 × 220)
    private void finalSlash(Graphics2D g, Effect e) {
        BufferedImage strip = Assets.image(teamPath(DIR + "final.png", e.team()));
        if (strip == null) return;
        int w = strip.getWidth() / 18;
        int index = Math.min(17, (int) (e.progress() * 18));
        double cy = (e.y() + e.y2()) / 2;
        g.drawImage(strip.getSubimage(index * w, 0, w, strip.getHeight()), 0, (int) Math.round(cy - 110), Game.FIELD_W, 220, null);
    }

    // 궁극기 중이면 캐릭터 뒤에 왕좌 (캐릭터 칸의 1.25배, 발밑 맞춤)
    public static void throne(Graphics2D g, List<Game.EffectView> effects, int slot, double cx, int top) {
        boolean on = effects.stream().anyMatch(v -> v.kind() == EffectKind.PERSEPHONE_THRONE && v.owner() == slot);
        BufferedImage img = Sprites.cell(DIR + "throne.png", Sprites.CELL, 0);
        if (!on || img == null) return;
        int size = 80;
        g.drawImage(img, (int) Math.round(cx - size / 2.0), top + Sprites.CELL - size + 4, size, size, null);
    }
}
