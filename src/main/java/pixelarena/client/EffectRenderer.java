package pixelarena.client;

import static pixelarena.common.Game.EffectKind.*;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import pixelarena.common.Game;
import pixelarena.common.Game.EffectKind;
import pixelarena.common.GameData;

// 서버가 보낸 기술 이펙트(EffectView)와 투사체 그리기.
//   캐릭터 기술: assets/characters/<id>/fx/<이름>.png. 그림이 없으면 그리지 않는다.
//   카드 스킬: assets/skills/fx/<카드>_<이름>.png, 투사체는 assets/skills/projectile/<카드>.png. 그림이 없으면 그리지 않는다.
// 모든 기술에 주인 색 얇은 테두리(내 것 파랑, 상대 것 빨강). 파일 순서: 공통 → 그림 놓기 → 캐릭터별 → 카드.
final class EffectRenderer {
    // 노바 기본 공격처럼 이펙트에 맞춰 캐릭터 공격 동작을 시작해야 할 때 대전 화면에 알린다.
    interface AttackSync {
        void startAttack(int slot, String aimKey, long atMs);
    }

    // 이펙트 하나: 화면 좌표 (x, y) → (x2, y2), 진행도 t(0 → 1), 주인 색 team.
    private record Shot(Game.Snapshot snap, int me, Game.EffectView e, double x, double y, double x2, double y2, float t,
                        Color team) {
    }

    private final ClientMain app;
    private final LongSupplier clock;
    private final AttackSync attackSync;

    EffectRenderer(ClientMain app, LongSupplier clock, AttackSync attackSync) {
        this.app = app;
        this.clock = clock;
        this.attackSync = attackSync;
    }

    // ground = true 면 바닥에 깔리는 것(캐릭터 아래), false 면 캐릭터 위에 그리는 것.
    void draw(Graphics2D g, Game.Snapshot snap, int me, boolean ground) {
        for (Game.EffectView e : snap.effects()) {
            if (onGround(e.kind()) != ground) {
                continue;
            }
            Shot s = new Shot(snap, me, e, BattleScreen.viewX(me, e.x()), BattleScreen.viewY(me, e.y()),
                    BattleScreen.viewX(me, e.x2()), BattleScreen.viewY(me, e.y2()), e.progress(),
                    team(e.ownerSlot(), me)); // 내 것 파랑 / 상대 것 빨강 테두리
            switch (e.kind()) {
                case NOVA_AIM, NOVA_LASER, NOVA_BLAST, NOVA_BLAST_EMPOWERED -> nova(g, s);
                case RYUHEON_DAGGER, RYUHEON_STUCK, RYUHEON_LINE, RYUHEON_RETURN, RYUHEON_HIT, RYUHEON_SLASH, RYUHEON_STRIKE -> ryuheon(g, s);
                case OSCAR_LASER, OSCAR_HIT, OSCAR_FIELD, OSCAR_FIELD_HIT -> oscar(g, s);
                case PERSEPHONE_BEAM, PERSEPHONE_BURST, PERSEPHONE_ROOT, PERSEPHONE_NIGHT, PERSEPHONE_THRONE, PERSEPHONE_SLASH_WARN, PERSEPHONE_SLASH, PERSEPHONE_FINAL -> persephone(g, s);
                case NAZAR_TENTACLE_WARN, NAZAR_TENTACLE, NAZAR_MARK, NAZAR_LINK -> nazar(g, s);
                case CARD_EXPLOSION, CARD_METEOR_WARN, CARD_METEOR, CARD_BLINK, CARD_BARRIER, SLOWED, CARD_HEAL,
                     CARD_HASTE -> card(g, s);
                default -> {
                }
            }
        }
    }

    // 바닥에 깔리는 이펙트(캐릭터 아래에 그린다).
    private static boolean onGround(EffectKind kind) {
        return switch (kind) {
            case RYUHEON_LINE, RYUHEON_STUCK, OSCAR_FIELD, PERSEPHONE_NIGHT, PERSEPHONE_SLASH_WARN, NAZAR_TENTACLE_WARN, NAZAR_MARK,
                 CARD_METEOR_WARN, SLOWED, CARD_HASTE -> true;
            default -> false;
        };
    }

    // 카드 투사체: 그림 크기 그대로(1px = 게임 1px), 위쪽이 진행 방향. 칸이 여러 개면 반복한다.
    void drawProjectile(Graphics2D g, Game.ProjectileView p, double x, double y, double vx, double vy,
                        boolean mine) {
        GameData.Skill skill = app.data.findSkill(p.skillId());
        BufferedImage img = skill == null ? null : loop(frames(skill.projectile()), mine ? Ui.MINE : Ui.ENEMY);
        if (img != null) {
            drawRotated(g, img, x, y, img.getWidth(), vx, vy);
        }
    }

    // ===== 캐릭터별 그리기가 쓰는 것 =====

    // 동작·이펙트용 시계(ms). 궁극기 정지 중에는 흐르지 않는다.
    long now() {
        return clock.getAsLong();
    }

    Sprites sprites(String characterId) {
        return app.sprites(characterId);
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

    // 이펙트가 나가는 자리 = 주인 그림의 총구·손끝. 주인이 안 보이면 서버가 준 시작점.
    private static double[] from(Shot s, int[] back, int[] front) {
        double[] p = spritePoint(s.snap(), s.e().ownerSlot(), s.me(), back, front);
        return p != null ? p : new double[]{s.x(), s.y()};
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
            Graphics2D g = out.createGraphics();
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

    // ===== 그림 놓기 공통: 칸 하나, 늘인 빔, 발밑에 세운 칸, 방향대로 돌린 그림 =====

    // 투명도 alpha 를 건 복사본. 쓰고 나서 dispose 한다(원래 g 의 변환·투명도는 그대로).
    private static Graphics2D layer(Graphics2D g, double alpha) {
        Graphics2D c = (Graphics2D) g.create();
        c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Ui.clamp01(alpha)));
        return c;
    }

    // 칸 하나를 (cx, cy) 중심에 size 크기로. 방향이 있으면 칸 위쪽이 그 방향을 향하게 돌린다. 그림이 없으면 그리지 않는다.
    private static void drawCell(Graphics2D g, BufferedImage img, double cx, double cy, double size, double dirX,
                                 double dirY, double alpha) {
        if (img != null) {
            Graphics2D c = layer(g, alpha);
            drawRotated(c, img, cx, cy, size, dirX, dirY);
            c.dispose();
        }
    }

    // 빔: 가로로 그려진 칸을 (x1, y1) → (x2, y2) 방향으로 돌려 길이만큼 늘린다. height = 세로 굵기.
    private static void drawBeam(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2,
                                 double alpha, int height) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) {
            return;
        }
        Graphics2D c = layer(g, alpha);
        c.translate((x1 + x2) / 2, (y1 + y2) / 2);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.drawImage(img, (int) (-len / 2), -height / 2, (int) Math.ceil(len), height, null);
        c.dispose();
    }

    // 칸 아래 중앙(바닥)을 캐릭터 발밑((x, y) = 캐릭터 중심)에 맞춰 그린다. 촉수·결정 분출·마법진처럼 바닥에서 솟는 그림용.
    private static void drawFoot(Graphics2D g, BufferedImage img, double x, double y, double size, double alpha) {
        double feet = y + Game.BODY_HALF_H;
        drawCell(g, img, x, feet - size * (Sprites.FOOT_Y - Sprites.CELL / 2.0) / Sprites.CELL, size, 0, 0, alpha);
    }

    // 이미지 위쪽이 진행 방향을 향하도록 돌려서 그린다.
    private static void drawRotated(Graphics2D g, BufferedImage img, double cx, double cy, double size,
                                    double dirX, double dirY) {
        AffineTransform saved = g.getTransform();
        g.translate(cx, cy);
        if (dirX != 0 || dirY != 0) {
            g.rotate(Math.atan2(dirY, dirX) + Math.PI / 2);
        }
        g.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        g.setTransform(saved);
    }

    // 판정 띠(류헌 피격선·페르세포네 참격 예고): 폭 width 의 옅은 붉은 띠 + 주인 색 테두리 + 가운데 붉은 선(dashed 면 점선).
    private static void drawBand(Graphics2D g, double x1, double y1, double x2, double y2, double width, float alpha,
                                 Color team, boolean dashed) {
        int len = (int) Math.round(Math.hypot(x2 - x1, y2 - y1));
        if (len < 1 || alpha <= 0) {
            return;
        }
        int a = (int) (255 * Ui.clamp01(alpha));
        int hw = (int) Math.round(width / 2);
        Graphics2D c = (Graphics2D) g.create();
        c.translate(x1, y1);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.setColor(new Color(210, 30, 45, a / 3));
        c.fillRect(0, -hw, len, hw * 2);
        c.setColor(Ui.alpha(team, a * 2 / 3));
        c.fillRect(0, -hw - 1, len, 1);
        c.fillRect(0, hw, len, 1);
        c.setColor(Ui.alpha(Ui.KO_RED, a));
        for (int x = 0; x < len; x += dashed ? 8 : len) {
            c.fillRect(x, -1, dashed ? 5 : len, 2);
        }
        c.dispose();
    }

    // ===== 노바 =====
    // 노바: 조준선, 격발 레이저(총구에서), 타격(강화 중엔 다른 그림).

    // 노바 시트 공격 동작 발사 프레임(6번째 칸)의 총구 반짝임 위치(칸 안 좌표). 뒷모습 2행, 정면 5행(좌우 반전해서 씀).
    private static final int[] MUZZLE_BACK = {45, 9};
    private static final int[] MUZZLE_FRONT = {64 - 51, 49};

    private void nova(Graphics2D g, Shot s) {
        Game.EffectView e = s.e();
        Sprites nova = sprites("nova");
        float t = s.t();
        switch (e.kind()) {
            case NOVA_AIM -> { // 조준선은 캐릭터 위에. 격발이 가까울수록 진해진다.
                drawCell(g, fx(nova, "aim", 0, s.team()), s.x(), s.y(), e.size() * 2.4, 0, 0, 0.6f + 0.4f * t);
                syncShot(nova, s);
            }
            case NOVA_LASER -> { // 레이저는 공격 동작 발사 프레임의 총구 반짝임 자리에서 나간다
                double[] muzzle = from(s, MUZZLE_BACK, MUZZLE_FRONT);
                drawBeam(g, fx(nova, "laser", 0, s.team()), muzzle[0], muzzle[1], s.x2(), s.y2(), 1 - t * t, Sprites.CELL);
            }
            case NOVA_BLAST, NOVA_BLAST_EMPOWERED -> drawCell(g, fx(nova, e.kind() == NOVA_BLAST ? "blast" : "blast_empowered",
                    0, s.team()), s.x(), s.y(), e.size() * 2.6, 0, 0, 1 - t * 0.7f);
            default -> {
            }
        }
    }

    // 노바 공격 동작을 격발에 맞춘다: 발사 프레임(총구 반짝)이 레이저·타격이 뜨는 순간과 겹치도록
    // 격발까지 남은 시간이 '동작 시작 → 발사 프레임' 시간과 같아질 때 공격 동작을 시작한다.
    private void syncShot(Sprites nova, Shot s) {
        if (nova == null) {
            return;
        }
        Game.EffectView aim = s.e();
        String face = aim.ownerSlot() == s.me() ? "back_" : "front_";
        double lead = nova.fireLeadMs(face + "attack");
        double remain = (1 - s.t()) * app.data.skill("nova_basic").param("aimDelayMs");
        if (remain <= lead) {
            attackSync.startAttack(aim.ownerSlot(), aim.x() + "," + aim.y(), now() - (long) (lead - remain));
        }
    }

    // ===== 류헌 =====
    // 류헌: 비도(날아감·박힘·회수), 붉은 피격선, 적중·베기, 궁극기 9칸 타격.

    private void ryuheon(Graphics2D g, Shot s) {
        Sprites ryuheon = sprites("ryuheon");
        double dx = s.x2() - s.x();
        double dy = s.y2() - s.y();
        float t = s.t();
        Color team = s.team();
        switch (s.e().kind()) {
            case RYUHEON_DAGGER, RYUHEON_RETURN -> drawDagger(g, ryuheon, s.x(), s.y(), dx, dy, team); // 돌아올 때도 같은 모습
            case RYUHEON_STUCK -> drawCell(g, fx(ryuheon, "dagger_stuck", 0, team), s.x(), s.y(), Sprites.CELL, dx, dy, 1);
            case RYUHEON_LINE -> drawBand(g, s.x(), s.y(), s.x2(), s.y2(), s.e().size(), 0.35f + 0.45f * t, team, false);
            case RYUHEON_HIT -> drawCell(g, fx(ryuheon, "hit", (int) (t * 4), team), s.x(), s.y(), 48, 0, 0, 1);
            case RYUHEON_SLASH ->
                    drawCell(g, fx(ryuheon, "slash", (int) (t * 4), team), s.x(), s.y(), Sprites.CELL, dx, dy, 1);
            case RYUHEON_STRIKE -> drawStrike(g, ryuheon, s.e(), s.x(), s.y(), t, team);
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
        BufferedImage img = ryuheon == null ? null : ryuheon.fx("dagger", (int) (now() / 60 % 6));
        drawCell(g, img, x - ux * 14, y - uy * 14, Sprites.CELL, dx, dy, 0.12f);
        drawCell(g, img, x - ux * 7, y - uy * 7, Sprites.CELL, dx, dy, 0.25f);
        drawCell(g, outlined(img, team), x, y, Sprites.CELL, dx, dy, 1);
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
            img = fx(ryuheon, "ult_shuriken", (int) (now() / 60 % 4), team);
            angle = Math.toRadians(cell * 30) + t * Math.PI * 2 * 1.5;
            alpha = t < 0.75f ? 1 : (1 - t) / 0.25f;
        } else if (cell == 0 || cell == 4 || cell == 6) {
            img = fx(ryuheon, "ult_dagger", frame, team); // 바닥에 꽂히는 그림이라 돌리지 않고 좌우만 바꾼다
        } else {
            img = fx(ryuheon, "ult_slash", frame, team);
            angle = Math.toRadians((cell * 3 % 4) * 90);
            flipY = cell % 3 == 0;
        }
        double size = e.size() * 2.4;
        if (img == null) {
            return;
        }
        Graphics2D c = layer(g, alpha);
        c.translate(x, y);
        c.rotate(angle);
        c.scale(flipX ? -1 : 1, flipY ? -1 : 1);
        c.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        c.dispose();
    }

    // ===== 오스카 크루시아 =====
    // 오스카 크루시아: 원본 시트 7행 빔 조각(0 발사구 구체, 2 몸통, 3 착탄), 공간 파열, 결정 분출, 6행 마법진, 8행 결정 조각.

    private void oscar(Graphics2D g, Shot s) {
        Sprites oscar = sprites("oscar_crucia");
        float t = s.t();
        Color team = s.team();
        float fade = t < 0.7f ? 1 : (1 - t) / 0.3f;
        switch (s.e().kind()) {
            case OSCAR_LASER -> {
                float a = 1 - t * t;
                double nx = s.y2() - s.y(); // 발사구·착탄 칸은 빔과 직각으로 세운다
                double ny = s.x() - s.x2();
                drawBeam(g, beamBody(oscar, "beam", 2), s.x(), s.y(), s.x2(), s.y2(), a, Sprites.CELL);
                drawCell(g, fx(oscar, "beam", 0, team), s.x(), s.y(), 40, nx, ny, a);
                drawCell(g, fx(oscar, "beam", 3, team), s.x2(), s.y2(), 48, nx, ny, a);
            }
            case OSCAR_HIT -> drawCell(g, fx(oscar, "shatter", (int) (t * 3), team), s.x(), s.y(), 56, 0, 0, fade);
            case OSCAR_FIELD -> drawField(g, oscar, s.x(), s.y(), s.x2(), s.y2(), t);
            case OSCAR_FIELD_HIT -> drawFoot(g, fx(oscar, "eruption", (int) (t * 4), team), s.x(), s.y(), 56, fade);
            default -> {
            }
        }
    }

    // 오스카 궁극기 역장(공간 마법): 상대 진영을 남색으로 어둡게 덮고, 진영보다 큰 마법진(6행 7열)을 진영 안에 잘라
    // 천천히 돌리며 숨 쉬듯 밝아졌다 어두워지게 한다. 그 위로 결정 조각(8행 4열)들을 짙은 파랑·보라로 물들여
    // 자리마다 시간차를 두고 떠오르듯 반짝이게 한다. 시작·끝은 서서히.
    private static final double[][] FIELD_GLINTS = { // 역장 안 위치(가로·세로 비율), 반짝이는 시간차(ms), 색(0 파랑, 1 보라)
            {0.10, 0.20, 0, 0}, {0.30, 0.10, 900, 1}, {0.52, 0.28, 1800, 0}, {0.74, 0.12, 450, 1},
            {0.92, 0.30, 1350, 0}, {0.18, 0.55, 2250, 1}, {0.40, 0.62, 300, 0}, {0.63, 0.50, 1200, 1},
            {0.86, 0.62, 2100, 0}, {0.08, 0.88, 1500, 0}, {0.30, 0.90, 600, 1}, {0.55, 0.86, 2400, 0},
            {0.80, 0.90, 150, 1}};
    private static final Color[][] FIELD_TINTS = { // 어두운 곳 → 밝은 곳 색
            {new Color(6, 10, 40), new Color(90, 140, 255)},   // 짙은 파랑
            {new Color(18, 4, 40), new Color(165, 95, 255)}};  // 짙은 보라
    private final Map<BufferedImage, BufferedImage[]> fieldTinted = new IdentityHashMap<>();

    private BufferedImage tinted(BufferedImage src, int tint) {
        if (src == null) {
            return null;
        }
        return fieldTinted.computeIfAbsent(src, img -> {
            BufferedImage[] out = new BufferedImage[FIELD_TINTS.length];
            for (int k = 0; k < out.length; k++) {
                Color lo = FIELD_TINTS[k][0];
                Color hi = FIELD_TINTS[k][1];
                out[k] = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < img.getHeight(); y++) {
                    for (int x = 0; x < img.getWidth(); x++) {
                        int c = img.getRGB(x, y);
                        double l = (0.3 * (c >> 16 & 255) + 0.59 * (c >> 8 & 255) + 0.11 * (c & 255)) / 255;
                        int r = (int) (lo.getRed() + (hi.getRed() - lo.getRed()) * l);
                        int gg = (int) (lo.getGreen() + (hi.getGreen() - lo.getGreen()) * l);
                        int bb = (int) (lo.getBlue() + (hi.getBlue() - lo.getBlue()) * l);
                        out[k].setRGB(x, y, (c & 0xff000000) | r << 16 | gg << 8 | bb);
                    }
                }
            }
            return out;
        })[tint];
    }

    private void drawField(Graphics2D g, Sprites oscar, double x1, double y1, double x2, double y2, float t) {
        double left = Math.min(x1, x2);
        double top = Math.min(y1, y2);
        double w = Math.abs(x2 - x1);
        double h = Math.abs(y2 - y1);
        float fade = t < 0.06f ? t / 0.06f : t > 0.9f ? (1 - t) / 0.1f : 1;
        double cx = left + w / 2;
        double cy = top + h / 2;
        g.setPaint(new RadialGradientPaint((float) cx, (float) cy, (float) Math.max(w, h) * 0.7f,
                new float[]{0f, 1f}, new Color[]{new Color(30, 14, 80, (int) (90 * fade)),
                new Color(4, 4, 24, (int) (150 * fade))}));
        g.fillRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        if (oscar == null) {
            return;
        }
        double pulse = 0.5 + 0.5 * Math.sin(now() / 500.0);
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        double size = Math.max(w, h) * 1.05;
        double spin = now() / 9000.0; // 9초에 1라디안: 아주 천천히 돈다
        BufferedImage circle = oscar.fx("circle", 2);
        drawCell(c, tinted(circle, 1), cx, cy, size, Math.cos(spin), Math.sin(spin),
                (float) ((0.5 + 0.2 * pulse) * fade));
        drawCell(c, tinted(circle, 0), cx, cy, size * 0.55, Math.cos(-spin * 1.6), Math.sin(-spin * 1.6),
                (float) ((0.45 + 0.2 * (1 - pulse)) * fade));
        BufferedImage glint = oscar.fx("glint");
        for (double[] p : FIELD_GLINTS) {
            double phase = ((now() + p[2]) % 2700) / 2700.0; // 2.7초마다 한 번: 떠올랐다 사라짐
            float a = (float) Math.max(0, Math.sin(phase * Math.PI * 2)) * 0.85f * fade;
            if (a > 0) {
                double rise = phase * 10; // 반짝이는 동안 조금 떠오른다
                drawCell(c, tinted(glint, (int) p[3]), left + w * p[0], top + h * p[1] - rise, 36, 0, 0, a);
            }
        }
        c.dispose();
    }

    // ===== 페르세포네 =====
    // 페르세포네: 장미 빔(손끝에서), 적중 꽃·속박, 궁극기 밤·참격 예고·참격·마지막 큰 참격.
    // 왕좌(PERSEPHONE_THRONE)는 대전 화면이 캐릭터 그림을 바꿔 그린다.

    // 페르세포네 공격 동작 발사 프레임(5번째 칸)의 손끝 위치(칸 안 좌표). 뒷모습 / 정면(좌우 반전해서 씀).
    private static final int[] FINGER_BACK = {43, 26};
    private static final int[] FINGER_FRONT = {64 - 52, 30};

    private void persephone(Graphics2D g, Shot s) {
        Sprites persephone = sprites("persephone");
        float t = s.t();
        Color team = s.team();
        double size = s.e().size();
        switch (s.e().kind()) {
            case PERSEPHONE_BEAM -> { // 곧게: 이 화면에 보이는 손끝에서(판정선은 뒷모습·정면 손끝의 가운데)
                double[] finger = from(s, FINGER_BACK, FINGER_FRONT);
                drawRose(g, persephone == null ? null : persephone.fx("beam"), finger[0], finger[1], finger[0], s.y2(),
                        1 - t * t);
            }
            case PERSEPHONE_BURST, PERSEPHONE_ROOT -> { // 적중 꽃·속박: 캐릭터 앞에 진하게(두 번 겹쳐 그림)
                boolean burst = s.e().kind() == PERSEPHONE_BURST;
                float a = burst ? (t < 0.6f ? 1 : (1 - t) / 0.4f) : (t < 0.85f ? 1 : (1 - t) / 0.15f);
                BufferedImage img = fx(persephone, burst ? "burst" : "root", 0, team);
                double y = s.y() + (burst ? 0 : 4);
                drawCell(g, img, s.x(), y, Sprites.CELL, 0, 0, a);
                drawCell(g, img, s.x(), y, Sprites.CELL, 0, 0, a);
            }
            case PERSEPHONE_NIGHT -> drawNight(g, s.x(), s.y(), s.x2(), s.y2(), (float) size);
            case PERSEPHONE_SLASH_WARN -> drawBand(g, s.x(), s.y(), s.x2(), s.y2(), size, 0.3f + 0.6f * t, team, true);
            case PERSEPHONE_SLASH -> drawSlashArt(g, s.x(), s.y(), s.x2(), s.y2(), size, t, team);
            case PERSEPHONE_FINAL -> drawFinalSlash(g, s.x(), s.y(), s.x2(), s.y2(), size, t, team);
            default -> { // 왕좌(PERSEPHONE_THRONE)는 대전 화면이 캐릭터 그림을 바꿔 그린다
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

    private static void drawRose(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2,
                                 float alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) {
            return;
        }
        int h = (int) Math.round(Sprites.CELL * ROSE_SCALE);
        int bloomW = (int) Math.round((ROSE_BLOOM[1] - ROSE_BLOOM[0]) * ROSE_SCALE);
        int bloomCenter = (int) Math.round((56 - ROSE_BLOOM[0]) * ROSE_SCALE); // 꽃 가운데 = 칸 x 56
        Graphics2D c = layer(g, alpha);
        c.translate(x1, y1); // 원점 = 손끝, -x = 벽 쪽
        c.rotate(Math.atan2(y1 - y2, x1 - x2));
        int stemEnd = -bloomCenter;
        int wall = (int) Math.round(-len);
        int taperW = (int) Math.round((ROSE_TAPER[1] - ROSE_TAPER[0]) * ROSE_SCALE);
        c.drawImage(img.getSubimage(ROSE_TAPER[0], 0, ROSE_TAPER[1] - ROSE_TAPER[0], Sprites.CELL),
                wall, -h / 2, taperW, h, null);
        if (stemEnd > wall + taperW) {
            c.drawImage(img.getSubimage(ROSE_STEM_COLUMN, 0, 1, Sprites.CELL),
                    wall + taperW, -h / 2, stemEnd - wall - taperW, h, null);
        }
        c.drawImage(img.getSubimage(ROSE_BLOOM[0], 0, ROSE_BLOOM[1] - ROSE_BLOOM[0], Sprites.CELL),
                stemEnd, -h / 2, bloomW, h, null);
        c.dispose();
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

    // 참격 그림(characters/persephone/fx/slash_1~3.png: 나타남 / 가득 / 사라짐, 543×64, 가운데 가로줄 = 베는 선).
    // 그림의 덩굴 띠(약 24px)가 판정 폭 width 와 맞도록 width / 24 배로 그리고, 선 길이만큼 가운데를 잘라 쓴다(모자라면 이어 붙임).
    private static final double SLASH_ART_BAND = 24;

    private void drawSlashArt(Graphics2D g, double x1, double y1, double x2, double y2, double width, float t,
                              Color team) {
        BufferedImage img = app.image("characters/persephone/fx/slash_" + (t < 0.2f ? 1 : t < 0.65f ? 2 : 3) + ".png");
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) {
            return;
        }
        double k = width / SLASH_ART_BAND;
        int w = (int) Math.round(img.getWidth() * k);
        int h = (int) Math.round(img.getHeight() * k);
        Graphics2D c = layer(g, t < 0.8f ? 1 : (1 - t) / 0.2f);
        c.translate((x1 + x2) / 2, (y1 + y2) / 2);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.clipRect((int) Math.floor(-len / 2), -h, (int) Math.ceil(len) + 1, h * 2);
        for (double x = w >= len ? -w / 2.0 : -len / 2; x < len / 2; x += w) {
            c.drawImage(img, (int) Math.round(x), -h / 2, w, h, null);
        }
        c.setColor(Ui.alpha(team, 150)); // 주인 색 얇은 테두리(미러전 구분)
        int hw = (int) Math.round(width / 2);
        c.fillRect((int) Math.floor(-len / 2), -hw - 1, (int) Math.ceil(len), 1);
        c.fillRect((int) Math.floor(-len / 2), hw, (int) Math.ceil(len), 1);
        c.dispose();
    }

    // 마지막 큰 참격: 가로 띠(높이 h)에 참격 그림 다섯 줄 + 하얀 섬광.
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
        g.setColor(Ui.alpha(team, a));
        g.fillRect(left, (int) (cy - h / 2), w, 1);
        g.fillRect(left, (int) (cy + h / 2) - 1, w, 1);
        for (int i = -2; i <= 2; i++) {
            double oy = cy + i * h / 5.5;
            double tilt = (i % 2 == 0 ? 1 : -1) * h * 0.08;
            drawSlashArt(g, left, oy - tilt, left + w, oy + tilt, h / 5, t, team);
        }
    }

    // ===== 나자르 =====
    // 나자르: 원본 시트 6행 눈 마법진, 7행 촉수 소환(0~3 솟아오름 = 예고, 4~7 내려침), 8행 눈 빔(실).

    private void nazar(Graphics2D g, Shot s) {
        Sprites nazar = sprites("nazar");
        float t = s.t();
        Color team = s.team();
        int step = Math.min(3, (int) (t * 4));
        switch (s.e().kind()) {
            case NAZAR_TENTACLE_WARN -> { // 마법진 + 고정한 위치에서 촉수가 솟아오름(0~3) = 예고
                drawFoot(g, fx(nazar, "circle", 0, team), s.x2(), s.y2(), 44, 0.4f + 0.4f * t);
                drawFoot(g, fx(nazar, "tentacle", step, team), s.x2(), s.y2(), Sprites.CELL, 1);
            }
            case NAZAR_TENTACLE -> { // 판정 기둥(벽 → 고정한 위치)에 작은 촉수들 + 고정한 위치에 큰 촉수 내려침(4~7)
                drawTentacleRow(g, nazar, s.x(), s.y(), s.x2(), s.y2(), t, team);
                drawFoot(g, fx(nazar, "tentacle", 4 + step, team), s.x2(), s.y2(), Sprites.CELL, 1);
            }
            case NAZAR_MARK -> drawFoot(g, fx(nazar, "circle", 0, team), s.x(), s.y(), 34,
                    0.6f * (t < 0.85f ? 1 : (1 - t) / 0.15f));
            case NAZAR_LINK -> drawBeam(g, beamBody(nazar, "beam", 1), s.x(), s.y(), s.x2(), s.y2(), 0.5f, 22); // 가는 실
            default -> {
            }
        }
    }

    // 나자르 촉수 판정 기둥: (x1, y1) 벽 → (x2, y2) 고정한 위치. 기둥을 따라 작은 촉수(7행 5~8열 내려침)가
    // 벽 쪽부터 차례로 솟았다 사라진다. 고정한 위치의 큰 촉수는 따로 그린다.
    private void drawTentacleRow(Graphics2D g, Sprites nazar, double x1, double y1, double x2, double y2, float t,
                                 Color team) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        double step = 30;
        int n = (int) (len / step);
        for (int i = 0; i < n; i++) {
            double d = (i + 0.5) * step;
            double lt = (t - 0.35 * d / len) / 0.65; // 벽에서 먼 촉수일수록 늦게
            if (lt < 0 || lt >= 1) {
                continue;
            }
            double cx = x1 + (x2 - x1) * d / len;
            double cy = y1 + (y2 - y1) * d / len - Game.BODY_HALF_H; // drawFoot 은 (x, y) = 몸 중심이라 발밑을 맞춘다
            float a = lt < 0.7 ? 1 : (float) ((1 - lt) / 0.3);
            drawFoot(g, fx(nazar, "tentacle", 4 + Math.min(3, (int) (lt * 4)), team), cx, cy, 36, a);
        }
    }

    // ===== 카드 스킬 =====
    // 그림 = 정사각형 칸을 가로로 이은 한 줄(칸 = 그림 높이). 이펙트는 진행도대로 한 번, 결계·둔화·질풍·투사체는 칸마다 80ms 로 반복.
    // 지금 그림은 예전 코드 도형을 그대로 구운 임시 그림이다. 주인 색 테두리는 캐릭터 기술과 같다.

    private final Map<String, BufferedImage[]> frameCache = new HashMap<>();
    private static final BufferedImage[] NO_FRAMES = new BufferedImage[0];
    private static final int LOOP_FRAME_MS = 80;

    // 그림 줄(assets 기준 경로)의 칸들. 없으면 빈 배열.
    private BufferedImage[] frames(String path) {
        return frameCache.computeIfAbsent(path, p -> {
            BufferedImage strip = p == null ? null : app.image(p);
            if (strip == null || strip.getHeight() == 0) {
                return NO_FRAMES;
            }
            int size = strip.getHeight();
            BufferedImage[] f = new BufferedImage[Math.max(1, strip.getWidth() / size)];
            for (int i = 0; i < f.length; i++) {
                f[i] = f.length == 1 ? strip : strip.getSubimage(i * size, 0, size, size);
            }
            return f;
        });
    }

    // 진행도 t(0 → 1)에 맞는 칸(테두리 포함). 그림이 없으면 null.
    private BufferedImage cardFrame(String name, double t, Color team) {
        BufferedImage[] f = frames("skills/fx/" + name + ".png");
        return f.length == 0 ? null : outlined(f[Math.max(0, Math.min(f.length - 1, (int) (t * f.length)))], team);
    }

    // 반복하는 그림의 지금 칸(테두리 포함). 그림이 없으면 null.
    private BufferedImage loop(BufferedImage[] f, Color team) {
        return f.length == 0 ? null : outlined(f[(int) (Math.floorMod(now(), (long) LOOP_FRAME_MS * f.length) / LOOP_FRAME_MS)], team);
    }

    private void card(Graphics2D g, Shot s) {
        double x = s.x();
        double y = s.y();
        double feet = y + Game.BODY_HALF_H;
        double r = s.e().size();
        float t = s.t();
        Color team = s.team();
        switch (s.e().kind()) {
            case CARD_EXPLOSION -> drawCell(g, cardFrame("fireball_explode", t, team), x, y, r * 2.6, 0, 0, 1);
            case CARD_METEOR_WARN -> drawCell(g, cardFrame("meteor_warn", t, team), x, y, r * 2.2, 0, 0, 1); // 떨어질 때가 가까울수록 차오른다
            case CARD_METEOR -> drawCell(g, cardFrame("meteor_impact", t, team), x, y, r * 2.6, 0, 0, 1);
            case CARD_BLINK -> { // 떠난 자리에서 사라지고(칸 순서대로), 나타난 자리에서 생긴다(거꾸로)
                drawCell(g, cardFrame("blink", t, team), x, y, Sprites.CELL, 0, 0, 1);
                drawCell(g, cardFrame("blink", 1 - t, team), s.x2(), s.y2(), Sprites.CELL, 0, 0, 1);
            }
            case CARD_BARRIER -> drawCell(g, loop(frames("skills/fx/barrier.png"), team), x, y, Sprites.CELL, 0, 0,
                    t > 0.8f ? (1 - t) / 0.2f * 0.5f + 0.4f : 0.9f); // 끝날 때쯤 옅어진다
            case SLOWED -> drawCell(g, loop(frames("skills/fx/slowed.png"), team), x, feet - 4, 40, 0, 0, 1);
            case CARD_HASTE -> drawCell(g, loop(frames("skills/fx/haste.png"), team), x, feet - 6, 48, 0, 0, 1);
            case CARD_HEAL -> {
                drawCell(g, cardFrame("heal", t, team), x, y, 96, 0, 0, 1);
                if (r > 0) { // 회복량
                    Ui.shadowText(g, "+" + (int) r, (int) x + 14, (int) (y - 4 - 18 * t), app.cardColor("heal"), 13);
                }
            }
            default -> {
            }
        }
    }

    // 맞힌 자리 이펙트(skills/fx/<카드>_hit.png). 그림이 없는 카드는 대전 화면의 기본 번쩍임만.
    private record CardHit(String skillId, double x, double y, long at, Color team) {
    }

    private final List<CardHit> cardHits = new ArrayList<>();
    private static final int CARD_HIT_MS = 320;

    void addCardHit(String skillId, double x, double y, boolean mine) {
        if (app.data.card(skillId) != null && frames("skills/fx/" + skillId + "_hit.png").length > 0) {
            cardHits.add(new CardHit(skillId, x, y, now(), mine ? Ui.MINE : Ui.ENEMY));
        }
    }

    void drawCardHits(Graphics2D g) {
        long now = now();
        cardHits.removeIf(h -> now - h.at() > CARD_HIT_MS);
        for (CardHit h : cardHits) {
            BufferedImage img = cardFrame(h.skillId() + "_hit", (now - h.at()) / (double) CARD_HIT_MS, h.team());
            if (img != null) {
                drawRotated(g, img, h.x(), h.y(), img.getWidth(), 0, 0);
            }
        }
    }
}
