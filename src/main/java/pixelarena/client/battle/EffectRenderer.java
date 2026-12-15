package pixelarena.client.battle;

import static pixelarena.common.Game.EffectKind.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.LongSupplier;
import pixelarena.client.ClientMain;
import pixelarena.client.asset.Sprites;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Draw;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.GameData;

// 기술 이펙트(EffectView)와 투사체 그리기
// - 한 자리에 그림 한 장 = 표(data/effects.properties)대로
// - 길이·각도가 바뀌는 것 = 캐릭터별 클래스(NovaFx, RyuheonFx, OscarFx, PersephoneFx, NazarFx)
// - 그림 없으면 안 그림, 모든 기술에 주인 색 테두리(구운 그림 blue/ = 내 것, red/ = 상대)
// - 여기: 고르기, 표, 그림 놓기 공통, 카드(블링크·회복 숫자)
final class EffectRenderer {
    // 이펙트에 맞춰 공격 동작을 시작할 때(노바) 대전 화면에 알림
    interface AttackSync {
        void startAttack(int slot, String aimKey, long atMs);
    }

    // 이펙트 하나: 화면 좌표, 진행도 t(0 → 1), 주인 색 team
    record Shot(Game.Snapshot snap, int me, Game.EffectView e, double x, double y, double x2, double y2, float t,
                Color team) {
    }

    // 표 한 줄(뜻은 effects.properties 머리 주석)
    private record Spec(String image, int frames, String place, double dy, int repeat, double size, boolean perSize,
                        double[] alpha) {
    }

    static final int ALL = 0; // 칸: 진행도로 전부
    static final int LOOP = -1; // 칸: 80ms 반복
    private static final int LOOP_FRAME_MS = 80;
    private static final BufferedImage[] NO_FRAMES = new BufferedImage[0];

    final ClientMain app;
    final AttackSync attackSync;
    private final LongSupplier clock;
    private final Map<EffectKind, Spec> table = readTable();
    private final Map<String, BufferedImage[]> frameCache = new HashMap<>();

    EffectRenderer(ClientMain app, LongSupplier clock, AttackSync attackSync) {
        this.app = app;
        this.clock = clock;
        this.attackSync = attackSync;
    }

    // ground = 바닥(캐릭터 아래) / 아니면 캐릭터 위
    void draw(Graphics2D g, Game.Snapshot snap, int me, boolean ground) {
        for (Game.EffectView e : snap.effects()) {
            if (onGround(e.kind()) != ground) continue;
            Shot s = new Shot(snap, me, e, BattleScreen.viewX(me, e.x()), BattleScreen.viewY(me, e.y()),
                    BattleScreen.viewX(me, e.x2()), BattleScreen.viewY(me, e.y2()), e.progress(),
                    team(e.ownerSlot(), me));
            Spec spec = table.get(e.kind());
            if (spec != null) simple(g, s, spec);
            switch (e.kind()) { // 표에 있는 것도 덧붙일 게 있으면 여기(노바 조준선, 회복 숫자)
                case NOVA_AIM, NOVA_LASER -> NovaFx.draw(this, g, s);
                case RYUHEON_DAGGER, RYUHEON_RETURN, RYUHEON_LINE, RYUHEON_STRIKE -> RyuheonFx.draw(this, g, s);
                case OSCAR_LASER, OSCAR_FIELD -> OscarFx.draw(this, g, s);
                case PERSEPHONE_BEAM, PERSEPHONE_NIGHT, PERSEPHONE_SLASH_WARN, PERSEPHONE_SLASH, PERSEPHONE_FINAL ->
                        PersephoneFx.draw(this, g, s);
                case NAZAR_TENTACLE_WARN, NAZAR_TENTACLE, NAZAR_LINK -> NazarFx.draw(this, g, s);
                case CARD_BLINK, CARD_HEAL -> card(g, s);
                default -> { // 표만, 또는 안 그림(페르세포네 왕좌는 대전 화면이 그림)
                }
            }
        }
    }

    // 바닥 이펙트
    private static boolean onGround(EffectKind kind) {
        return switch (kind) {
            case RYUHEON_LINE, RYUHEON_STUCK, OSCAR_FIELD, PERSEPHONE_NIGHT, PERSEPHONE_SLASH_WARN, NAZAR_TENTACLE_WARN, NAZAR_MARK,
                 CARD_METEOR_WARN, SLOWED, CARD_HASTE -> true;
            default -> false;
        };
    }

    // 카드 투사체: 원래 크기, 위쪽 = 진행 방향
    void drawProjectile(Graphics2D g, Game.ProjectileView p, double x, double y, double vx, double vy, int me) {
        GameData.Skill skill = app.data.findSkill(p.skillId());
        BufferedImage img = skill == null ? null : pick(skill.projectile(), team(p.ownerSlot(), me), LOOP, 0);
        if (img != null) drawRotated(g, img, x, y, img.getWidth(), vx, vy);
    }

    // ===== 표 =====

    private static Map<EffectKind, Spec> readTable() {
        Map<EffectKind, Spec> out = new EnumMap<>(EffectKind.class);
        Properties p = GameData.read("data/effects.properties");
        for (String kind : p.stringPropertyNames()) {
            String[] c = p.getProperty(kind).split("\\|");
            String frames = c[1].trim();
            String[] place = c[2].trim().split("\\s+"); // "center+4 x2"
            String[] at = place[0].split("(?=[+-])");
            String size = c[3].trim();
            out.put(EffectKind.valueOf(kind.trim()), new Spec(c[0].trim(),
                    frames.equals("all") ? ALL : frames.equals("loop") ? LOOP : Integer.parseInt(frames),
                    at[0], at.length > 1 ? Double.parseDouble(at[1]) : 0,
                    place.length > 1 ? Integer.parseInt(place[1].substring(1)) : 1,
                    Double.parseDouble(size.replace("r", "")), size.endsWith("r"),
                    Arrays.stream(c[4].trim().split("\\s+")).mapToDouble(Double::parseDouble).toArray()));
        }
        return out;
    }

    private void simple(Graphics2D g, Shot s, Spec p) {
        BufferedImage img = pick(p.image(), s.team(), p.frames(), s.t());
        double size = p.perSize() ? s.e().size() * p.size() : p.size();
        double feet = s.y() + Game.BODY_HALF_H;
        double y = p.dy() + switch (p.place()) {
            case "foot" -> feet - size * (Sprites.FOOT_Y - Sprites.CELL / 2.0) / Sprites.CELL;
            case "feet" -> feet;
            default -> s.y();
        };
        boolean dir = p.place().equals("dir");
        double a = alpha(p.alpha(), s.t());
        for (int i = 0; i < p.repeat(); i++) {
            drawCell(g, img, s.x(), y, size, dir ? s.x2() - s.x() : 0, dir ? s.y2() - s.y() : 0, a);
        }
    }

    // t < f 동안 a + b·t, f 부터 끝까지 e 로 줄어듦
    private static double alpha(double[] v, double t) {
        double rise = v.length > 1 ? v[1] : 0;
        if (v.length < 4 || t < v[2]) return v[0] + rise * t;
        return v[3] + (v[0] + rise * v[2] - v[3]) * (1 - t) / (1 - v[2]);
    }

    // ===== 그림 고르기 =====

    // 궁극기 정지 중엔 멈추는 시계
    long now() {
        return clock.getAsLong();
    }

    Sprites sprites(String characterId) {
        return app.assets.sprites(characterId);
    }

    static Color team(int ownerSlot, int me) {
        return ownerSlot == me ? Colors.MINE : Colors.ENEMY;
    }

    // "a/b.png" → "a/blue/b.png"(내 것) / "a/red/b.png"
    static String teamPath(String path, Color team) {
        if (path == null) return null;
        int i = path.lastIndexOf('/') + 1;
        return path.substring(0, i) + (team == Colors.MINE ? "blue/" : "red/") + path.substring(i);
    }

    // 캐릭터 fx 의 frame번째(테두리 그림), 없으면 null
    BufferedImage fx(Sprites sprites, String name, int frame, Color team) {
        return sprites == null ? null : sprites.fx(teamPath(name, team), frame);
    }

    // 그림 줄(정사각형 칸)의 칸들, 없으면 빈 배열
    BufferedImage[] frames(String path) {
        return frameCache.computeIfAbsent(path, p -> {
            BufferedImage strip = p == null ? null : app.assets.image(p);
            if (strip == null || strip.getHeight() == 0) return NO_FRAMES;
            return Sprites.cells(strip, strip.getHeight());
        });
    }

    // 테두리 그림 줄에서 한 칸: frames = N(진행도로 N칸 중) / ALL / LOOP, 없으면 null
    BufferedImage pick(String path, Color team, int frames, double t) {
        BufferedImage[] f = frames(teamPath(path, team));
        if (f.length == 0) return null;
        int i = frames == LOOP ? (int) (Math.floorMod(now(), (long) LOOP_FRAME_MS * f.length) / LOOP_FRAME_MS)
                : (int) (t * (frames == ALL ? f.length : frames));
        return f[Math.max(0, Math.min(f.length - 1, i))];
    }

    // ===== 그림 놓기: 칸, 늘인 빔, 발밑 칸, 돌린 그림, 판정 띠 =====

    // 주인 그림 칸 안 (cx, cy) → 화면 좌표, 안 보이면 null
    static double[] spritePoint(Game.Snapshot snap, int owner, int me, int[] back, int[] front) {
        Game.PlayerView p = snap.player(owner);
        if (p == null) return null;
        double left = BattleScreen.viewX(me, p.x()) - Sprites.CELL / 2.0;
        double top = BattleScreen.viewY(me, p.y()) + Game.BODY_HALF_H - Sprites.FOOT_Y;
        int[] at = owner == me ? back : front;
        return new double[]{left + at[0], top + at[1]};
    }

    // 발사 자리 = 주인의 총구·손끝, 안 보이면 서버 시작점
    static double[] from(Shot s, int[] back, int[] front) {
        double[] p = spritePoint(s.snap(), s.e().ownerSlot(), s.me(), back, front);
        return p != null ? p : new double[]{s.x(), s.y()};
    }

    // (cx, cy) 중심 size 크기, 방향 있으면 위쪽이 그 방향
    static void drawCell(Graphics2D g, BufferedImage img, double cx, double cy, double size, double dirX, double dirY,
                         double alpha) {
        if (img == null) return;
        Graphics2D c = Draw.layer(g, alpha);
        drawRotated(c, img, cx, cy, size, dirX, dirY);
        c.dispose();
    }

    // 가로 칸을 (x1, y1) → (x2, y2)로 돌려 늘림, height = 굵기
    static void drawBeam(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2, double alpha,
                         int height) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) return;
        Graphics2D c = Draw.layer(g, alpha);
        c.translate((x1 + x2) / 2, (y1 + y2) / 2);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.drawImage(img, (int) (-len / 2), -height / 2, (int) Math.ceil(len), height, null);
        c.dispose();
    }

    // 칸 아래 중앙을 발밑에(촉수·마법진)
    static void drawFoot(Graphics2D g, BufferedImage img, double x, double y, double size, double alpha) {
        double feet = y + Game.BODY_HALF_H;
        drawCell(g, img, x, feet - size * (Sprites.FOOT_Y - Sprites.CELL / 2.0) / Sprites.CELL, size, 0, 0, alpha);
    }

    // 위쪽이 진행 방향
    static void drawRotated(Graphics2D g, BufferedImage img, double cx, double cy, double size, double dirX,
                            double dirY) {
        AffineTransform saved = g.getTransform();
        g.translate(cx, cy);
        if (dirX != 0 || dirY != 0) g.rotate(Math.atan2(dirY, dirX) + Math.PI / 2);
        g.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        g.setTransform(saved);
    }

    // 판정 띠(피격선·참격 예고): 옅은 붉은 띠 + 테두리 + 가운데 선
    static void drawBand(Graphics2D g, double x1, double y1, double x2, double y2, double width, float alpha,
                         Color team, boolean dashed) {
        int len = (int) Math.round(Math.hypot(x2 - x1, y2 - y1));
        if (len < 1 || alpha <= 0) return;
        int a = (int) (255 * Draw.clamp01(alpha));
        int hw = (int) Math.round(width / 2);
        Graphics2D c = (Graphics2D) g.create();
        c.translate(x1, y1);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.setColor(Draw.alpha(Colors.BAND_FILL, a / 3));
        c.fillRect(0, -hw, len, hw * 2);
        c.setColor(Draw.alpha(team, a * 2 / 3));
        c.fillRect(0, -hw - 1, len, 1);
        c.fillRect(0, hw, len, 1);
        c.setColor(Draw.alpha(Colors.KO_RED, a));
        for (int x = 0; x < len; x += dashed ? 8 : len) {
            c.fillRect(x, -1, dashed ? 5 : len, 2);
        }
        c.dispose();
    }

    // ===== 카드: 블링크, 회복 숫자(회복 그림은 표) =====

    private void card(Graphics2D g, Shot s) {
        float t = s.t();
        if (s.e().kind() == CARD_HEAL) {
            int r = (int) s.e().size();
            if (r > 0) {
                Draw.shadowText(g, "+" + r, (int) s.x() + 14, (int) (s.y() - 4 - 18 * t), app.assets.cardColor("heal"), 13);
            }
            return;
        }
        // 떠난 자리 사라짐, 나타난 자리 생김
        drawCell(g, pick("skills/fx/blink.png", s.team(), ALL, t), s.x(), s.y(), Sprites.CELL, 0, 0, 1);
        drawCell(g, pick("skills/fx/blink.png", s.team(), ALL, 1 - t), s.x2(), s.y2(), Sprites.CELL, 0, 0, 1);
    }
}
