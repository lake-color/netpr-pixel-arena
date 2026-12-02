package pixelarena.client.battle.effect;

import static pixelarena.client.battle.effect.FxDraw.drawRotated;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import pixelarena.client.ClientMain;
import pixelarena.client.Sprites;
import pixelarena.client.Ui;
import pixelarena.client.battle.BattleScreen;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.GameData;

// 기술 이펙트 그리기(그림 = assets/characters/<id>/fx/<이름>.png).
// 이펙트 종류마다 맡은 캐릭터 클래스(NovaFx 등, 서버 battle/character/ 와 짝)에 넘기고,
// 여기에는 모든 캐릭터가 같이 쓰는 것(주인 색 테두리, 빔 몸통 자르기, 투사체)만 둔다.
public final class EffectRenderer {
    // 노바 기본 공격처럼 이펙트에 맞춰 캐릭터 공격 동작을 시작해야 할 때 대전 화면에 알린다.
    public interface AttackSync {
        void startAttack(int slot, String aimKey, long atMs);
    }

    private final ClientMain app;
    private final LongSupplier clock;
    private final AttackSync attackSync;
    private final Map<EffectKind, CharacterFx> byKind = new EnumMap<>(EffectKind.class);

    public EffectRenderer(ClientMain app, LongSupplier clock, AttackSync attackSync) {
        this.app = app;
        this.clock = clock;
        this.attackSync = attackSync;
        for (CharacterFx fx : List.of(new NovaFx(this), new RyuheonFx(this), new OscarCruciaFx(this),
                new PersephoneFx(this), new NazarFx(this))) {
            for (EffectKind k : fx.kinds()) {
                byKind.put(k, fx);
            }
        }
    }

    // ground = true 면 바닥에 깔리는 것(캐릭터 아래), false 면 캐릭터 위에 그리는 것.
    public void draw(Graphics2D g, Game.Snapshot snap, int me, boolean ground) {
        for (Game.EffectView e : snap.effects()) {
            CharacterFx fx = byKind.get(e.kind());
            if (fx == null || fx.onGround(e.kind()) != ground) {
                continue;
            }
            fx.draw(g, new CharacterFx.Shot(snap, me, e, BattleScreen.viewX(me, e.x()), BattleScreen.viewY(me, e.y()),
                    BattleScreen.viewX(me, e.x2()), BattleScreen.viewY(me, e.y2()), e.progress(),
                    team(e.ownerSlot(), me))); // 내 것 파랑 / 상대 것 빨강 테두리
        }
    }

    public void drawProjectile(Graphics2D g, Game.ProjectileView p, double x, double y, double vx, double vy,
                                boolean mine) {
        GameData.Skill skill = app.data.findSkill(p.skillId());
        BufferedImage img = skill != null ? app.image(skill.projectile()) : null;
        double r = p.radius();
        if (img != null) {
            drawRotated(g, outlined(img, mine ? Ui.MINE : Ui.ENEMY), x, y, r * 2.2, vx, vy);
            return;
        }
        g.setColor(mine ? new Color(140, 220, 255) : new Color(255, 170, 80));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    // ===== 캐릭터 이펙트(CharacterFx)가 쓰는 것 =====

    ClientMain app() {
        return app;
    }

    // 동작·이펙트용 시계(ms). 궁극기 정지 중에는 흐르지 않는다.
    long now() {
        return clock.getAsLong();
    }

    void startAttack(int slot, String aimKey, long atMs) {
        attackSync.startAttack(slot, aimKey, atMs);
    }

    Sprites sprites(String characterId) {
        return app.sprites(characterId);
    }

    BufferedImage image(String path) {
        return app.image(path);
    }

    // 주인 캐릭터 그림 칸 안의 (cx, cy) 지점 → 화면 좌표. 주인이 안 보이면 null.
    static double[] spritePoint(Game.Snapshot snap, int owner, int me, int[] back, int[] front) {
        Game.PlayerView p = snap.player(owner);
        if (p == null) {
            return null;
        }
        boolean mine = owner == me;
        double left = BattleScreen.viewX(me, p.x()) - Sprites.CELL / 2.0;
        double top = BattleScreen.viewY(me, p.y()) + Game.BODY_HALF_H - Sprites.FOOT_Y;
        int[] at = mine ? back : front;
        return new double[]{left + at[0], top + at[1]};
    }

    // ===== 아군/적 표시: 모든 기술 그림에 주인 색 테두리(내 것 파랑, 상대 것 빨강) =====

    private final Map<BufferedImage, BufferedImage[]> outlines = new IdentityHashMap<>();

    static Color team(int ownerSlot, int me) {
        return ownerSlot == me ? Ui.MINE : Ui.ENEMY;
    }

    // 이펙트 그림(fx/<name>.png 의 frame번째)에 주인 색 테두리. 그림이 없으면 null.
    BufferedImage fx(Sprites sprites, String name, int frame, Color team) {
        return outlined(sprites == null ? null : sprites.fx(name, frame), team);
    }

    // 그림 둘레에 1px 얇은 테두리(티만 나게). 그림 크기는 그대로(칸 여백 안에 그린다).
    BufferedImage outlined(BufferedImage src, Color team) {
        if (src == null) {
            return null;
        }
        BufferedImage[] pair = outlines.computeIfAbsent(src, k -> new BufferedImage[2]);
        int i = team == Ui.MINE ? 0 : 1;
        if (pair[i] == null) {
            int w = src.getWidth();
            int h = src.getHeight();
            int[] a = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    a[y * w + x] = src.getRGB(x, y) >>> 24;
                }
            }
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            int rgb = team.getRGB() & 0xFFFFFF;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int own = a[y * w + x];
                    int near = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx;
                            int ny = y + dy;
                            if (nx >= 0 && ny >= 0 && nx < w && ny < h && a[ny * w + nx] >= 110) {
                                near = Math.max(near, dx == 0 || dy == 0 ? 2 : 1); // 상하좌우 = 진하게, 대각선 = 옅게
                            }
                        }
                    }
                    if (own < 60 && near > 0) {
                        out.setRGB(x, y, (near == 2 ? 170 : 70) << 24 | rgb);
                    }
                }
            }
            java.awt.Graphics2D g = out.createGraphics();
            g.drawImage(src, 0, 0, null);
            g.dispose();
            pair[i] = out;
        }
        return pair[i];
    }

    // 가로 빔 조각 칸에서 그림이 있는 가로 구간만 잘라 둔다(늘려 그릴 때 칸 양 끝 빈 곳이 끊겨 보이지 않게).
    private final Map<BufferedImage, BufferedImage> beamBodies = new IdentityHashMap<>();

    BufferedImage beamBody(Sprites sprites, String name, int frame) {
        BufferedImage src = sprites == null ? null : sprites.fx(name, frame);
        if (src == null) {
            return null;
        }
        return beamBodies.computeIfAbsent(src, img -> {
            int left = img.getWidth();
            int right = -1;
            for (int x = 0; x < img.getWidth(); x++) {
                for (int y = 0; y < img.getHeight(); y++) {
                    if ((img.getRGB(x, y) >>> 24) > 40) {
                        left = Math.min(left, x);
                        right = Math.max(right, x);
                    }
                }
            }
            if (right - left < 4) {
                return img;
            }
            int margin = (right - left) / 6; // 양 끝의 가늘어지는 부분은 빼고 고른 몸통만
            return img.getSubimage(left + margin, 0, right - left + 1 - margin * 2, img.getHeight());
        });
    }
}
