package arena.client.battle;

import arena.client.ui.Assets;
import arena.client.ui.Screen;
import arena.client.ui.Sprites;
import arena.common.EffectKind;
import arena.common.Game;
import arena.common.GameData;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.List;

// 서버가 보낸 이펙트·투사체 그리기(전장 좌표, 내 쪽이 아래)
// - 그림은 주인 색 테두리로 구워 둠: 내 것 = .../blue/, 상대 것 = .../red/
// - 그림 줄(가로로 64px 칸이 이어진 PNG)에서 진행도에 맞는 칸을 골라 그림
final class Effects {
    // 오스카 역장 위 결정 조각 하나: 칸 안 위치 비율 x·y, 반짝이는 시간차, 색
    private record Glint(double x, double y, int delayMs, String color) {
    }

    private static final List<Glint> FIELD_GLINTS = List.of(
            new Glint(0.10, 0.20, 0, "blue"), new Glint(0.30, 0.10, 900, "purple"), new Glint(0.52, 0.28, 1800, "blue"),
            new Glint(0.74, 0.12, 450, "purple"), new Glint(0.92, 0.30, 1350, "blue"), new Glint(0.18, 0.55, 2250, "purple"),
            new Glint(0.40, 0.62, 300, "blue"), new Glint(0.63, 0.50, 1200, "purple"), new Glint(0.86, 0.62, 2100, "blue"),
            new Glint(0.08, 0.88, 1500, "blue"), new Glint(0.30, 0.90, 600, "purple"), new Glint(0.55, 0.86, 2400, "blue"),
            new Glint(0.80, 0.90, 150, "purple"));

    // 이펙트 하나를 내 화면 좌표로 바꾼 것. progress 0 → 1, team = 주인 색 폴더(blue/red)
    private record Fx(EffectKind kind, int owner, double x, double y, double x2, double y2, double size,
                      float progress, String team) {
    }

    private final int me;
    private final GameData data;
    private final Field field; // 동작 시계, 노바 공격 동작 맞추기
    private Game.Snapshot snap;

    Effects(int me, GameData data, Field field) {
        this.me = me;
        this.data = data;
        this.field = field;
    }

    // ground = 바닥(캐릭터 아래) 이펙트만 / 아니면 캐릭터 위 이펙트만
    void draw(Graphics2D g, Game.Snapshot s, boolean ground) {
        snap = s;
        for (Game.EffectView v : s.effects()) {
            if (v.kind().ground != ground) continue;
            Fx e = new Fx(v.kind(), v.owner(), Game.viewX(me, v.x()), Game.viewY(me, v.y()), Game.viewX(me, v.x2()),
                    Game.viewY(me, v.y2()), v.size(), v.progress(), v.owner() == me ? "blue" : "red");
            String character = v.kind().owner == null ? "card" : v.kind().owner;
            switch (character) {
                case "nova" -> nova(g, e);
                case "ryuheon" -> ryuheon(g, e);
                case "oscar_crucia" -> oscar(g, e);
                case "persephone" -> persephone(g, e);
                case "nazar" -> nazar(g, e);
                default -> card(g, e);
            }
        }
    }

    // 카드 투사체: 원래 크기, 그림 위쪽 = 날아가는 방향
    void projectile(Graphics2D g, Game.ProjectileView p) {
        GameData.Skill skill = data.skill(p.skillId());
        if (skill == null) return;
        BufferedImage img = looping(teamPath(skill.projectile(), p.owner() == me ? "blue" : "red"));
        int flip = me == 0 ? 1 : -1; // 슬롯 1 화면은 위아래·좌우가 뒤집힘
        if (img != null) drawRotated(g, img, Game.viewX(me, p.x()), Game.viewY(me, p.y()), img.getWidth(), p.vx() * flip, p.vy() * flip, 1);
    }

    private long now() {
        return field.clock();
    }

    // ===== 노바 =====

    private void nova(Graphics2D g, Fx e) {
        String dir = "characters/nova/fx/";
        double r = e.size();
        float t = e.progress();
        switch (e.kind()) {
            case NOVA_AIM -> {
                drawCentered(g, frame(e, dir + "aim.png", 1), e.x(), e.y(), 2.4 * r, 0.6 + 0.4 * t);
                syncNovaAttack(e);
            }
            case NOVA_BLAST -> drawCentered(g, frame(e, dir + "blast.png", 1), e.x(), e.y(), 2.6 * r, 1 - 0.7 * t);
            case NOVA_BLAST_EMPOWERED -> drawCentered(g, frame(e, dir + "blast_empowered.png", 1), e.x(), e.y(), 2.6 * r, 1 - 0.7 * t);
            default -> { // 레이저: 총구(발사 프레임 그림 안 좌표) → 조준선
                Point2D muzzle = ownerPoint(e, 45, 9, 13, 49);
                stretch(g, characterFx(e, "nova", "laser", 0), muzzle.getX(), muzzle.getY(), e.x2(), e.y2(), Sprites.CELL, 1 - t * t);
            }
        }
    }

    // 조준선이 남은 시간 = 공격 동작 시작부터 발사 프레임까지 걸리는 시간이 되면 동작 시작
    private void syncNovaAttack(Fx e) {
        String sheet = (e.owner() == me ? "back_" : "front_") + "attack";
        double lead = Sprites.fireLeadMs("nova", sheet);
        double remain = (1 - e.progress()) * data.skill("nova_basic").get("aimDelayMs");
        if (remain <= lead) field.syncNovaAttack(e.owner(), e.x() + "," + e.y(), now() - (long) (lead - remain));
    }

    // 노바 궁극기 오라: 두 장 번갈아 반투명(상대 정면은 좌우 반전)
    static void novaAura(Graphics2D g, long now, boolean mine, int left, int top) {
        BufferedImage aura = Sprites.cell("characters/nova/fx/aura.png", Sprites.CELL, (int) (now / 120 % 2));
        if (aura == null) return;
        if (!mine) aura = Sprites.flipped(aura);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f));
        g.drawImage(aura, left, top, null);
    }

    // ===== 류헌 =====

    private void ryuheon(Graphics2D g, Fx e) {
        String dir = "characters/ryuheon/fx/";
        float t = e.progress();
        double dx = e.x2() - e.x();
        double dy = e.y2() - e.y();
        switch (e.kind()) {
            case RYUHEON_LINE -> hitLine(g, e, e.x(), e.y(), e.x2(), e.y2(), 0.35 + 0.45 * t, false);
            case RYUHEON_STRIKE -> ultimateCell(g, e);
            case RYUHEON_STUCK -> drawRotated(g, frame(e, dir + "dagger_stuck.png", 1), e.x(), e.y(), 64, dx, dy, 1);
            case RYUHEON_SLASH -> drawRotated(g, frame(e, dir + "slash.png", 4), e.x(), e.y(), 64, dx, dy, 1);
            case RYUHEON_HIT -> drawCentered(g, frame(e, dir + "hit.png", 4), e.x(), e.y(), 48, 1);
            case RYUHEON_RETURN -> { // 남은 피격선 + 돌아오는 비도(벽 → 던진 자리)
                double cx = e.x() + dx * t;
                double cy = e.y() + dy * t;
                hitLine(g, e, cx, cy, e.x2(), e.y2(), 0.8, false);
                dagger(g, e, cx, cy, dx, dy);
            }
            default -> dagger(g, e, e.x(), e.y(), dx, dy); // 날아가는 비도
        }
    }

    // 비도 + 뒤 잔상(구운 그림 줄 60ms 반복), 칼끝 = 날아가는 방향
    private void dagger(Graphics2D g, Fx e, double cx, double cy, double dx, double dy) {
        BufferedImage[] frames = Sprites.cells(teamPath("characters/ryuheon/fx/dagger_trail.png", e.team()), 0);
        if (frames.length == 0 || Math.hypot(dx, dy) < 1e-6) return;
        drawRotated(g, frames[(int) (now() / 60 % frames.length)], cx, cy, Sprites.CELL + 28, dx, dy, 1);
    }

    // 궁극기 9칸 중 하나(행×3+열): 수리검(1·3·8) 오래 돎 / 단검(0·4·6) 꽂힘 / 베기(2·5·7)
    private void ultimateCell(Graphics2D g, Fx e) {
        double worldX = Game.viewX(me, e.x()); // viewX 를 한 번 더 하면 서버 좌표
        double worldY = Game.viewY(me, e.y());
        int col = Math.max(0, Math.min(2, (int) (worldX / (Game.FIELD_W / 3.0))));
        int row = Math.max(0, Math.min(2, (int) ((worldY % (Game.FIELD_H / 2.0)) / (Game.FIELD_H / 6.0))));
        int cell = row * 3 + col;
        double size = e.size() * 2.4;
        float t = e.progress();
        if (!Game.ryuheonStrikeLingers(cell)) {
            String name = cell == 0 || cell == 4 || cell == 6 ? "ult_dagger" : "ult_slash_" + cell;
            drawCentered(g, characterFx(e, "ryuheon", name, Math.min(5, (int) (t * 6))), e.x(), e.y(), size, 1);
            return;
        }
        BufferedImage shuriken = characterFx(e, "ryuheon", "ult_shuriken", (int) (now() / 60 % 4));
        if (shuriken == null) return;
        Graphics2D c = Screen.withAlpha(g, t < 0.75f ? 1 : (1 - t) / 0.25f);
        c.translate(e.x(), e.y());
        c.rotate(Math.toRadians(cell * 30) + t * Math.PI * 3); // 칸마다 다른 각도에서 1.5바퀴
        if (cell % 2 == 1) c.scale(-1, 1);
        c.drawImage(shuriken, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        c.dispose();
    }

    // ===== 오스카 =====

    private void oscar(Graphics2D g, Fx e) {
        String dir = "characters/oscar_crucia/fx/";
        switch (e.kind()) {
            case OSCAR_FIELD -> field(g, e);
            case OSCAR_HIT -> drawCentered(g, frame(e, dir + "shatter.png", 3), e.x(), e.y(), 56, holdThenFade(e, 1, 0.7, 0));
            case OSCAR_FIELD_HIT -> drawOnFeet(g, frame(e, dir + "eruption.png", 4), e.x(), e.y(), 56, holdThenFade(e, 1, 0.7, 0));
            default -> { // 레이저: 늘인 몸통 + 양 끝(발사구·착탄) 그림은 빔과 직각
                float alpha = 1 - e.progress() * e.progress();
                double normalX = e.y2() - e.y();
                double normalY = e.x() - e.x2();
                stretch(g, Sprites.cell(dir + "beam_body.png", Sprites.CELL, 0), e.x(), e.y(), e.x2(), e.y2(), Sprites.CELL, alpha);
                drawRotated(g, characterFx(e, "oscar_crucia", "beam", 0), e.x(), e.y(), 40, normalX, normalY, alpha);
                drawRotated(g, characterFx(e, "oscar_crucia", "beam", 3), e.x2(), e.y2(), 48, normalX, normalY, alpha);
            }
        }
    }

    // 역장: 남색 바닥 + 큰 마법진 둘이 천천히 돎 + 결정 조각이 시간차로 반짝임, 처음·끝은 서서히
    private void field(Graphics2D g, Fx e) {
        String dir = "characters/oscar_crucia/fx/";
        double left = Math.min(e.x(), e.x2());
        double top = Math.min(e.y(), e.y2());
        double w = Math.abs(e.x2() - e.x());
        double h = Math.abs(e.y2() - e.y());
        double cx = left + w / 2;
        double cy = top + h / 2;
        float t = e.progress();
        double fade = Math.min(1, Math.min(t / 0.06, (1 - t) / 0.1)); // 처음 6% 동안 나타나고 마지막 10% 동안 사라짐
        g.setPaint(new RadialGradientPaint((float) cx, (float) cy, (float) Math.max(w, h) * 0.7f, new float[]{0f, 1f},
                new Color[]{Assets.color("field_center", 90 * fade / 255.0), Assets.color("field_edge2", 150 * fade / 255.0)}));
        g.fillRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect((int) Math.round(left), (int) Math.round(top), (int) Math.round(w), (int) Math.round(h));
        double pulse = 0.5 + 0.5 * Math.sin(now() / 500.0);
        double size = Math.max(w, h) * 1.05;
        double spin = now() / 9000.0; // 9초에 1라디안
        BufferedImage purple = Assets.image(dir + "field_circle_purple.png"); // 큰 원: 천천히 돎
        BufferedImage blue = Assets.image(dir + "field_circle_blue.png"); // 작은 원: 반대로 1.6배 빠르게
        drawRotated(c, purple, cx, cy, size, Math.cos(spin), Math.sin(spin), (0.5 + 0.2 * pulse) * fade);
        drawRotated(c, blue, cx, cy, size * 0.55, Math.cos(-spin * 1.6), Math.sin(-spin * 1.6), (0.45 + 0.2 * (1 - pulse)) * fade);
        for (Glint glint : FIELD_GLINTS) {
            double phase = ((now() + glint.delayMs()) % 2700) / 2700.0; // 2.7초마다 떠올랐다 사라짐
            double alpha = Math.max(0, Math.sin(phase * Math.PI * 2)) * 0.85 * fade;
            if (alpha <= 0) continue;
            BufferedImage img = Assets.image(dir + "field_glint_" + glint.color() + ".png");
            drawCentered(c, img, left + w * glint.x(), top + h * glint.y() - phase * 10, 36, alpha);
        }
        c.dispose();
    }

    // ===== 페르세포네 =====

    private void persephone(Graphics2D g, Fx e) {
        String dir = "characters/persephone/fx/";
        float t = e.progress();
        switch (e.kind()) {
            case PERSEPHONE_BEAM -> {
                Point2D finger = ownerPoint(e, 43, 26, 12, 30);
                roseBeam(g, finger.getX(), finger.getY(), finger.getX(), e.y2(), 1 - t * t);
            }
            case PERSEPHONE_BURST -> drawTwice(g, frame(e, dir + "burst.png", 1), e.x(), e.y(), holdThenFade(e, 1, 0.6, 0));
            case PERSEPHONE_ROOT -> drawTwice(g, frame(e, dir + "root.png", 1), e.x(), e.y() + 4, holdThenFade(e, 1, 0.85, 0));
            case PERSEPHONE_NIGHT -> night(g, e);
            case PERSEPHONE_SLASH_WARN -> hitLine(g, e, e.x(), e.y(), e.x2(), e.y2(), 0.3 + 0.6 * t, true);
            case PERSEPHONE_SLASH -> slash(g, e);
            case PERSEPHONE_FINAL -> finalSlash(g, e);
            default -> {
                // 왕좌는 캐릭터 뒤(Field), 마지막 참격 예고는 밤이 밝아지는 것으로 보임
            }
        }
    }

    // 같은 그림을 두 번 겹쳐 진하게(64px)
    private static void drawTwice(Graphics2D g, BufferedImage img, double cx, double cy, double alpha) {
        drawCentered(g, img, cx, cy, 64, alpha);
        drawCentered(g, img, cx, cy, 64, alpha);
    }

    // 장미 빔: 꽃 = 손끝, 벽 쪽 = 가는 끝, 사이는 줄기 한 줄(그림 x 30)을 늘림. 그림은 1.5배로 그림
    private static void roseBeam(Graphics2D g, double x1, double y1, double x2, double y2, float alpha) {
        BufferedImage img = Assets.image("characters/persephone/fx/beam.png");
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) return;
        int h = 96;
        int tipW = 17; // 가는 끝(그림 x 1~11)
        int bloomW = 23; // 꽃(그림 x 49~63)
        int wall = (int) Math.round(-len);
        int stemEnd = -11; // 꽃 가운데(그림 x 56)가 손끝에 오도록
        Graphics2D c = Screen.withAlpha(g, alpha);
        c.translate(x1, y1); // 원점 = 손끝, -x 쪽 = 벽
        c.rotate(Math.atan2(y1 - y2, x1 - x2));
        c.drawImage(img.getSubimage(1, 0, 11, Sprites.CELL), wall, -h / 2, tipW, h, null);
        int stemW = stemEnd - wall - tipW;
        if (stemW > 0) c.drawImage(img.getSubimage(30, 0, 1, Sprites.CELL), wall + tipW, -h / 2, stemW, h, null);
        c.drawImage(img.getSubimage(49, 0, 15, Sprites.CELL), stemEnd, -h / 2, bloomW, h, null);
        c.dispose();
    }

    // 밤: 상대 진영을 덮고, 마지막 참격 예고 동안 밝아짐
    private void night(Graphics2D g, Fx e) {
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

    // 참격(slash_1~3: 나타남·가득·사라짐): 덩굴 띠(약 24px)를 판정 폭에 맞게 키우고 길이만큼 이어 붙임
    private void slash(Graphics2D g, Fx e) {
        float t = e.progress();
        int stage = 3; // 1 나타남(진행 20%까지) → 2 가득(65%까지) → 3 사라짐
        if (t < 0.65f) stage = 2;
        if (t < 0.2f) stage = 1;
        BufferedImage img = Assets.image("characters/persephone/fx/slash_" + stage + ".png");
        double len = Math.hypot(e.x2() - e.x(), e.y2() - e.y());
        if (img == null || len < 1) return;
        double scale = e.size() / 24;
        int w = (int) Math.round(img.getWidth() * scale);
        int h = (int) Math.round(img.getHeight() * scale);
        Graphics2D c = Screen.withAlpha(g, t < 0.8f ? 1 : (1 - t) / 0.2f);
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

    // 마지막 큰 참격: 구운 18장(한 장 = 전장 폭 × 220)
    private void finalSlash(Graphics2D g, Fx e) {
        BufferedImage strip = Assets.image(teamPath("characters/persephone/fx/final.png", e.team()));
        if (strip == null) return;
        int w = strip.getWidth() / 18;
        int index = Math.min(17, (int) (e.progress() * 18));
        double cy = (e.y() + e.y2()) / 2;
        g.drawImage(strip.getSubimage(index * w, 0, w, strip.getHeight()), 0, (int) Math.round(cy - 110), Game.FIELD_W, 220, null);
    }

    // ===== 나자르 =====

    private void nazar(Graphics2D g, Fx e) {
        float t = e.progress();
        int step = Math.min(3, (int) (t * 4));
        switch (e.kind()) {
            case NAZAR_TENTACLE_WARN -> { // 마법진 + 촉수가 솟음(그림 0~3)
                drawOnFeet(g, characterFx(e, "nazar", "circle", 0), e.x2(), e.y2(), 44, 0.4 + 0.4 * t);
                drawOnFeet(g, characterFx(e, "nazar", "tentacle", step), e.x2(), e.y2(), Sprites.CELL, 1);
            }
            case NAZAR_TENTACLE -> { // 벽부터 작은 촉수들 + 큰 촉수 내려침(그림 4~7)
                smallTentacles(g, e);
                drawOnFeet(g, characterFx(e, "nazar", "tentacle", 4 + step), e.x2(), e.y2(), Sprites.CELL, 1);
            }
            case NAZAR_MARK -> {
                BufferedImage circle = frame(e, "characters/nazar/fx/circle.png", 1);
                drawOnFeet(g, circle, e.x(), e.y(), 34, holdThenFade(e, 0.6, 0.85, 0));
            }
            default -> { // 실
                BufferedImage thread = Sprites.cell("characters/nazar/fx/beam_body.png", Sprites.CELL, 0);
                stretch(g, thread, e.x(), e.y(), e.x2(), e.y2(), 22, 0.5);
            }
        }
    }

    // 작은 촉수: 벽 쪽부터 30px 마다 차례로 솟았다 사라짐
    private void smallTentacles(Graphics2D g, Fx e) {
        double len = Math.hypot(e.x2() - e.x(), e.y2() - e.y());
        for (int i = 0; i < (int) (len / 30); i++) {
            double d = (i + 0.5) * 30;
            double local = (e.progress() - 0.35 * d / len) / 0.65; // 이 촉수의 진행도
            if (local < 0 || local >= 1) continue;
            double cx = e.x() + (e.x2() - e.x()) * d / len;
            double cy = e.y() + (e.y2() - e.y()) * d / len - Game.BODY_HALF_H;
            BufferedImage img = characterFx(e, "nazar", "tentacle", 4 + Math.min(3, (int) (local * 4)));
            drawOnFeet(g, img, cx, cy, 36, local < 0.7 ? 1 : (1 - local) / 0.3);
        }
    }

    // ===== 카드 =====

    private void card(Graphics2D g, Fx e) {
        String dir = "skills/fx/";
        double r = e.size();
        double feet = e.y() + Game.BODY_HALF_H;
        float t = e.progress();
        switch (e.kind()) {
            case EXPLODE -> drawCentered(g, frame(e, dir + "fireball_explode.png"), e.x(), e.y(), 2.6 * r, 1);
            case METEOR_WARN -> drawCentered(g, frame(e, dir + "meteor_warn.png"), e.x(), e.y(), 2.2 * r, 1);
            case METEOR_IMPACT -> drawCentered(g, frame(e, dir + "meteor_impact.png"), e.x(), e.y(), 2.6 * r, 1);
            case BARRIER -> {
                BufferedImage shield = looping(teamPath(dir + "barrier.png", e.team()));
                drawCentered(g, shield, e.x(), e.y(), 64, holdThenFade(e, 0.9, 0.8, 0.4));
            }
            case SLOWED -> drawCentered(g, looping(teamPath(dir + "slowed.png", e.team())), e.x(), feet - 4, 40, 1);
            case HASTE -> drawCentered(g, looping(teamPath(dir + "haste.png", e.team())), e.x(), feet - 6, 48, 1);
            case HEAL -> { // 회복 빛 + 떠오르는 회복량(size = 회복량)
                drawCentered(g, frame(e, dir + "heal.png"), e.x(), e.y(), 96, 1);
                int healed = (int) r;
                if (healed > 0) {
                    int y = (int) (e.y() - 4) - (int) (18 * t); // 떠오름
                    Screen.shadowText(g, "+" + healed, (int) e.x() + 14, y, new Color(data.skill("heal").color()), 13, 0);
                }
            }
            case BLINK -> { // 떠난 자리는 사라지고(그림 줄 앞 → 뒤), 나타난 자리는 생김(뒤 → 앞)
                BufferedImage[] frames = Sprites.cells(teamPath(dir + "blink.png", e.team()), 0);
                drawCentered(g, byProgress(frames, t, frames.length), e.x(), e.y(), Sprites.CELL, 1);
                drawCentered(g, byProgress(frames, 1 - t, frames.length), e.x2(), e.y2(), Sprites.CELL, 1);
            }
            default -> {
                // 나머지 카드 이펙트 없음
            }
        }
    }

    // ===== 그림 고르기 =====

    // "a/b.png" → "a/blue/b.png"
    private static String teamPath(String path, String team) {
        if (path == null) return null;
        int i = path.lastIndexOf('/') + 1;
        return path.substring(0, i) + team + "/" + path.substring(i);
    }

    private static String ownerColor(Fx e) {
        return e.team().equals("blue") ? "mine" : "enemy";
    }

    // 캐릭터 이펙트 그림 줄(characters/<id>/fx/<team>/<name>.png)의 index 번째 칸
    private static BufferedImage characterFx(Fx e, String character, String name, int index) {
        return Sprites.cell("characters/" + character + "/fx/" + e.team() + "/" + name + ".png", Sprites.CELL, index);
    }

    // 주인 색 그림 줄에서 진행도에 맞는 칸: 앞 count 칸을 진행도 0 → 1 동안 넘김
    private static BufferedImage frame(Fx e, String path, int count) {
        return byProgress(Sprites.cells(teamPath(path, e.team()), 0), e.progress(), count);
    }

    // 그림 줄 전체를 진행도 0 → 1 동안 넘김
    private static BufferedImage frame(Fx e, String path) {
        BufferedImage[] frames = Sprites.cells(teamPath(path, e.team()), 0);
        return byProgress(frames, e.progress(), frames.length);
    }

    private static BufferedImage byProgress(BufferedImage[] frames, double progress, int count) {
        if (frames.length == 0) return null;
        return frames[Math.max(0, Math.min(frames.length - 1, (int) (progress * count)))];
    }

    // 그림 줄을 80ms 마다 한 칸씩 계속 반복
    private BufferedImage looping(String path) {
        BufferedImage[] frames = Sprites.cells(path, 0);
        return frames.length == 0 ? null : frames[(int) (Math.floorMod(now(), 80L * frames.length) / 80)];
    }

    // 주인 그림 칸(64×64) 안의 한 점(총구·손끝)을 전장 좌표로: 뒷모습(back)·정면(front) 좌표가 다름
    // 주인이 안 보이면(숨음) 서버가 보낸 시작점
    private Point2D ownerPoint(Fx e, int backX, int backY, int frontX, int frontY) {
        Game.PlayerView p = snap.player(e.owner());
        if (p == null) return new Point2D.Double(e.x(), e.y());
        boolean back = e.owner() == me;
        double left = Game.viewX(me, p.x()) - Sprites.CELL / 2.0;
        double top = Game.viewY(me, p.y()) + Game.BODY_HALF_H - Sprites.FOOT_Y;
        return new Point2D.Double(left + (back ? backX : frontX), top + (back ? backY : frontY));
    }

    // 진행도 fadeStart 까지 alpha 를 유지하고, 그 뒤 끝까지 endAlpha 로 줄어듦
    private static double holdThenFade(Fx e, double alpha, double fadeStart, double endAlpha) {
        float t = e.progress();
        return t < fadeStart ? alpha : endAlpha + (alpha - endAlpha) * (1 - t) / (1 - fadeStart);
    }

    // ===== 그림 놓기 =====

    // 크기 size 정사각형으로 가운데 (cx, cy)
    private static void drawCentered(Graphics2D g, BufferedImage img, double cx, double cy, double size, double alpha) {
        drawRotated(g, img, cx, cy, size, 0, 0, alpha);
    }

    // 그림 위쪽이 (dx, dy) 방향을 보게 돌려서(0, 0 이면 안 돌림)
    private static void drawRotated(Graphics2D g, BufferedImage img, double cx, double cy, double size,
                                    double dx, double dy, double alpha) {
        if (img == null) return;
        Graphics2D c = Screen.withAlpha(g, alpha);
        c.translate(cx, cy);
        if (dx != 0 || dy != 0) c.rotate(Math.atan2(dy, dx) + Math.PI / 2);
        c.drawImage(img, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        c.dispose();
    }

    // 칸의 아래 발밑 자리를 대상의 발에 맞춰서(촉수·마법진)
    private static void drawOnFeet(Graphics2D g, BufferedImage img, double cx, double cy, double size, double alpha) {
        double feet = cy + Game.BODY_HALF_H;
        drawCentered(g, img, cx, feet - size * (Sprites.FOOT_Y - Sprites.CELL / 2.0) / Sprites.CELL, size, alpha);
    }

    // 그림을 두 점 사이 길이로 늘려 돌림(빔·실), thickness = 굵기
    private static void stretch(Graphics2D g, BufferedImage img, double x1, double y1, double x2, double y2, int thickness, double alpha) {
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (img == null || len < 1) return;
        Graphics2D c = Screen.withAlpha(g, alpha);
        c.translate((x1 + x2) / 2, (y1 + y2) / 2);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.drawImage(img, (int) (-len / 2), -thickness / 2, (int) Math.ceil(len), thickness, null);
        c.dispose();
    }

    // 판정 띠(류헌 피격선·페르세포네 참격 예고): 옅은 띠 + 위아래 주인 색 선 + 가운데 붉은 선(dashed = 점선)
    private static void hitLine(Graphics2D g, Fx e, double x1, double y1, double x2, double y2, double alpha, boolean dashed) {
        int len = (int) Math.round(Math.hypot(x2 - x1, y2 - y1));
        if (len < 1 || alpha <= 0) return;
        double a = Math.min(1, alpha);
        int half = (int) Math.round(e.size() / 2);
        Graphics2D c = (Graphics2D) g.create();
        c.translate(x1, y1);
        c.rotate(Math.atan2(y2 - y1, x2 - x1));
        c.setColor(Assets.color("band_fill", a / 3));
        c.fillRect(0, -half, len, half * 2);
        c.setColor(Assets.color(ownerColor(e), a * 2 / 3));
        c.fillRect(0, -half - 1, len, 1);
        c.fillRect(0, half, len, 1);
        c.setColor(Assets.color("ko_red", a));
        if (dashed) {
            for (int x = 0; x < len; x += 8) c.fillRect(x, -1, 5, 2); // 5px 선 + 3px 틈
        } else {
            c.fillRect(0, -1, len, 2);
        }
        c.dispose();
    }

    // 페르세포네 궁극기 중이면 캐릭터 뒤에 왕좌(칸의 1.25배, 발밑 맞춤)
    static void throne(Graphics2D g, List<Game.EffectView> effects, int slot, double cx, int top) {
        boolean on = effects.stream().anyMatch(v -> v.kind() == EffectKind.PERSEPHONE_THRONE && v.owner() == slot);
        BufferedImage img = Sprites.cell("characters/persephone/fx/throne.png", Sprites.CELL, 0);
        if (!on || img == null) return;
        int size = 80;
        g.drawImage(img, (int) Math.round(cx - size / 2.0), top + Sprites.CELL - size + 4, size, size, null);
    }
}
