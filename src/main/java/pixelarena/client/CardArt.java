package pixelarena.client;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RadialGradientPaint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Map;
import pixelarena.common.GameData;

// 스킬 카드 앞면 그리기(카드 탭)와 카드 문양(그림이 없을 때 카드·HUD 칸에 대신 그림).
// 카드 그림(cards.properties 의 image)이 있으면 그림을, 없으면 카드 색 빛 + 문양을 그린다.
final class CardArt {
    private CardArt() {
    }

    // 카드마다 테두리·빛 색. 목록에 없는 카드는 회색.
    private static final Map<String, Color> COLORS = Map.ofEntries(
            Map.entry("vine_snare", new Color(96, 190, 96)),
            Map.entry("homing_orb", new Color(80, 220, 210)),
            Map.entry("heal", new Color(150, 240, 150)),
            Map.entry("haste", new Color(120, 230, 255)),
            Map.entry("fireball", new Color(240, 118, 52)),
            Map.entry("ice_shard", new Color(110, 200, 245)),
            Map.entry("triple_shot", new Color(205, 215, 110)),
            Map.entry("lance", new Color(238, 222, 150)),
            Map.entry("spark", new Color(160, 130, 255)),
            Map.entry("meteor", new Color(222, 72, 52)),
            Map.entry("blink", new Color(200, 120, 240)),
            Map.entry("barrier", new Color(245, 196, 90)));

    static Color color(String cardId) {
        return COLORS.getOrDefault(cardId, new Color(170, 170, 185));
    }

    // 카드 종류(kind) → 카드 오른쪽 위 작은 표.
    static String kindLabel(GameData.Card card) {
        return switch (card.kind()) {
            case "meteor" -> "낙하";
            case "blink" -> "이동";
            case "barrier" -> "방어";
            case "heal" -> "회복";
            case "haste" -> "강화";
            default -> "투사체";
        };
    }

    // 카드 앞면. state: 덱에 있음(목록에서 어둡게), 고름(금색 테두리).
    static void paintCard(Graphics2D g, ClientMain app, GameData.Card card, int w, int h, boolean dim,
                          boolean picked, boolean hover) {
        GameData.Skill s = app.data.skill(card.skillId());
        Color c = color(card.id());
        int bannerH = Math.max(22, h / 6);

        // 바깥 틀: 카드 색 테두리 2겹
        Polygon outer = Ui.chamfer(0, 0, w, h, 7);
        g.setColor(Ui.mix(c, Ui.BG, 0.55));
        g.fill(outer);
        Polygon inner = Ui.chamfer(3, 3, w - 6, h - 6, 5);
        g.setColor(Ui.PANEL_DEEP);
        g.fill(inner);

        // 그림 칸
        int ax = 6;
        int ay = 6;
        int aw = w - 12;
        int ah = h - 12 - bannerH;
        BufferedImage art = app.image(card.image());
        Graphics2D a = (Graphics2D) g.create();
        a.clip(Ui.chamfer(ax, ay, aw, ah, 4));
        if (art != null) {
            Ui.drawImage(a, art, ax, ay, aw, ah, true);
        } else {
            a.setPaint(new RadialGradientPaint(ax + aw / 2f, ay + ah * 0.45f, Math.max(aw, ah) * 0.75f,
                    new float[]{0f, 1f}, new Color[]{Ui.alpha(c, 120), Ui.alpha(Ui.PANEL_DEEP, 255)}));
            a.fillRect(ax, ay, aw, ah);
            emblem(a, card.id(), ax + aw / 2.0, ay + ah * 0.48, Math.min(aw, ah) * 0.62);
        }
        a.dispose();

        // 이름 띠
        int by = h - 6 - bannerH;
        g.setColor(Ui.mix(c, Ui.BG, 0.72));
        g.fillRect(6, by, w - 12, bannerH);
        g.setColor(Ui.alpha(c, 160));
        g.drawLine(6, by, w - 7, by);
        int nameSize = Math.max(10, Math.min(15, w / 8));
        g.setFont(Ui.font(Font.BOLD, nameSize));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Ui.TEXT);
        g.drawString(card.name(), (w - fm.stringWidth(card.name())) / 2, by + (bannerH - fm.getHeight()) / 2 + fm.getAscent());

        // 왼쪽 위: 쿨타임 보석, 오른쪽 위: 종류 표
        int tag = Math.max(9, Math.min(11, w / 10));
        String cd = trim(s.cooldownMs() / 1000.0) + "s";
        g.setFont(Ui.font(Font.BOLD, tag));
        fm = g.getFontMetrics();
        int gw = fm.stringWidth(cd) + 10;
        int gh = fm.getHeight() + 2;
        g.setColor(new Color(12, 14, 22, 210));
        g.fill(Ui.chamfer(8, 8, gw, gh, 3));
        g.setColor(Ui.ACCENT);
        g.drawString(cd, 13, 9 + fm.getAscent());
        String kind = kindLabel(card);
        int kw = fm.stringWidth(kind) + 10;
        g.setColor(new Color(12, 14, 22, 210));
        g.fill(Ui.chamfer(w - 8 - kw, 8, kw, gh, 3));
        g.setColor(c);
        g.drawString(kind, w - 3 - kw, 9 + fm.getAscent());

        if (dim) {
            g.setColor(new Color(8, 9, 14, 150));
            g.fill(outer);
            String eq = "장착 중";
            g.setFont(Ui.font(Font.BOLD, tag + 1));
            fm = g.getFontMetrics();
            g.setColor(Ui.GOLD);
            g.drawString(eq, (w - fm.stringWidth(eq)) / 2, ay + ah / 2 + fm.getAscent() / 2);
        }
        if (picked || hover) {
            g.setColor(picked ? Ui.GOLD : Ui.alpha(Ui.TEXT, 120));
            g.setStroke(new BasicStroke(picked ? 3f : 1.5f));
            g.draw(Ui.chamfer(1, 1, w - 3, h - 3, 7));
            g.setStroke(new BasicStroke(1f));
        }
    }

    static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((int) v) : String.valueOf(v);
    }

    // 카드 문양: (cx, cy) 중심, 대략 size 크기. 카드 그림·아이콘이 없을 때 쓴다.
    static void emblem(Graphics2D g, String id, double cx, double cy, double size) {
        Graphics2D e = (Graphics2D) g.create();
        e.translate(cx, cy);
        double r = size / 2;
        Color c = color(id);
        Color light = Ui.mix(c, Color.WHITE, 0.55);
        e.setStroke(new BasicStroke((float) Math.max(1.5, size / 22), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (id) {
            case "fireball" -> {
                Path2D.Double f = new Path2D.Double(); // 불꽃
                f.moveTo(0, -r);
                f.curveTo(r * 0.55, -r * 0.35, r * 0.85, r * 0.1, r * 0.6, r * 0.55);
                f.curveTo(r * 0.4, r * 0.95, -r * 0.4, r * 0.95, -r * 0.6, r * 0.55);
                f.curveTo(-r * 0.85, r * 0.1, -r * 0.3, -r * 0.2, 0, -r);
                e.setColor(c);
                e.fill(f);
                e.setColor(light);
                e.fill(new Ellipse2D.Double(-r * 0.3, r * 0.05, r * 0.6, r * 0.6));
            }
            case "ice_shard" -> {
                for (int k = 0; k < 3; k++) { // 얼음 결정 세 개
                    AffineTransform t = e.getTransform();
                    e.rotate(Math.toRadians(-30 + k * 30));
                    Path2D.Double d = new Path2D.Double();
                    double len = k == 1 ? r : r * 0.72;
                    d.moveTo(0, -len);
                    d.lineTo(r * 0.2, 0);
                    d.lineTo(0, r * 0.35);
                    d.lineTo(-r * 0.2, 0);
                    d.closePath();
                    e.setColor(k == 1 ? light : c);
                    e.fill(d);
                    e.setTransform(t);
                }
            }
            case "triple_shot" -> {
                for (int k = -1; k <= 1; k++) { // 부채꼴 화살 셋
                    AffineTransform t = e.getTransform();
                    e.rotate(Math.toRadians(k * 22));
                    e.setColor(k == 0 ? light : c);
                    e.draw(new Line2D.Double(0, r * 0.7, 0, -r * 0.6));
                    Path2D.Double tip = new Path2D.Double();
                    tip.moveTo(0, -r * 0.95);
                    tip.lineTo(r * 0.18, -r * 0.55);
                    tip.lineTo(-r * 0.18, -r * 0.55);
                    tip.closePath();
                    e.fill(tip);
                    e.setTransform(t);
                }
            }
            case "lance" -> {
                e.rotate(Math.toRadians(35)); // 비스듬한 창
                e.setColor(c);
                e.fill(new Rectangle2D.Double(-r * 0.06, -r * 0.55, r * 0.12, r * 1.5));
                Path2D.Double tip = new Path2D.Double();
                tip.moveTo(0, -r);
                tip.lineTo(r * 0.22, -r * 0.5);
                tip.lineTo(0, -r * 0.4);
                tip.lineTo(-r * 0.22, -r * 0.5);
                tip.closePath();
                e.setColor(light);
                e.fill(tip);
            }
            case "spark" -> {
                Path2D.Double bolt = new Path2D.Double(); // 번개
                bolt.moveTo(r * 0.2, -r);
                bolt.lineTo(-r * 0.45, r * 0.08);
                bolt.lineTo(-r * 0.02, r * 0.08);
                bolt.lineTo(-r * 0.25, r);
                bolt.lineTo(r * 0.5, -r * 0.15);
                bolt.lineTo(r * 0.05, -r * 0.15);
                bolt.closePath();
                e.setColor(Ui.alpha(c, 90));
                e.fill(new Ellipse2D.Double(-r * 0.8, -r * 0.8, r * 1.6, r * 1.6));
                e.setColor(light);
                e.fill(bolt);
            }
            case "meteor" -> {
                e.setColor(Ui.alpha(c, 110)); // 꼬리
                e.setStroke(new BasicStroke((float) (r * 0.35), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                e.draw(new Line2D.Double(r * 0.75, -r * 0.75, r * 0.1, -r * 0.1));
                e.setColor(c);
                e.fill(new Ellipse2D.Double(-r * 0.55, -r * 0.2, r * 0.75, r * 0.75));
                e.setColor(light);
                e.fill(new Ellipse2D.Double(-r * 0.4, -r * 0.05, r * 0.3, r * 0.3));
                e.setStroke(new BasicStroke((float) Math.max(1.5, size / 22)));
                e.setColor(Ui.alpha(c, 170));
                e.draw(new Ellipse2D.Double(-r * 0.95, r * 0.45, r * 1.5, r * 0.45)); // 떨어질 자리
            }
            case "blink" -> {
                e.setColor(Ui.alpha(c, 150)); // 남은 자리(점선 원) → 나타난 자리
                e.setStroke(new BasicStroke((float) Math.max(1.5, size / 22), BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND, 1, new float[]{3, 4}, 0));
                e.draw(new Ellipse2D.Double(-r * 0.95, -r * 0.05, r * 0.8, r * 0.8));
                e.setStroke(new BasicStroke((float) Math.max(1.5, size / 22), BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                e.draw(new Line2D.Double(-r * 0.25, r * 0.1, r * 0.25, -r * 0.3));
                e.setColor(light);
                e.fill(new Ellipse2D.Double(r * 0.1, -r * 0.85, r * 0.8, r * 0.8));
            }
            case "barrier" -> {
                Path2D.Double shield = new Path2D.Double(); // 방패
                shield.moveTo(0, -r * 0.9);
                shield.lineTo(r * 0.75, -r * 0.6);
                shield.curveTo(r * 0.75, r * 0.2, r * 0.4, r * 0.7, 0, r * 0.95);
                shield.curveTo(-r * 0.4, r * 0.7, -r * 0.75, r * 0.2, -r * 0.75, -r * 0.6);
                shield.closePath();
                e.setColor(Ui.alpha(c, 120));
                e.fill(shield);
                e.setColor(light);
                e.draw(shield);
                e.draw(new Line2D.Double(0, -r * 0.5, 0, r * 0.5));
            }
            case "vine_snare" -> {
                e.setColor(c); // 휘감는 덩굴 두 줄 + 잎
                for (int k = -1; k <= 1; k += 2) {
                    Path2D.Double v = new Path2D.Double();
                    v.moveTo(k * r * 0.1, r * 0.95);
                    v.curveTo(k * r * 0.9, r * 0.4, -k * r * 0.9, -r * 0.2, k * r * 0.2, -r * 0.9);
                    e.draw(v);
                }
                e.setColor(light);
                for (double[] leaf : new double[][]{{0.45, 0.25, 30}, {-0.45, -0.25, -30}, {0.1, -0.7, 10}}) {
                    AffineTransform t = e.getTransform();
                    e.translate(leaf[0] * r, leaf[1] * r);
                    e.rotate(Math.toRadians(leaf[2]));
                    e.fill(new Ellipse2D.Double(-r * 0.12, -r * 0.24, r * 0.24, r * 0.48));
                    e.setTransform(t);
                }
            }
            case "homing_orb" -> {
                e.setColor(Ui.alpha(c, 120)); // 휘어 오는 궤적 + 구체
                e.setStroke(new BasicStroke((float) Math.max(1.5, size / 22), BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND, 1, new float[]{3, 4}, 0));
                Path2D.Double arc = new Path2D.Double();
                arc.moveTo(-r * 0.9, r * 0.9);
                arc.curveTo(-r * 0.9, -r * 0.1, r * 0.1, r * 0.2, r * 0.3, -r * 0.3);
                e.draw(arc);
                e.setColor(c);
                e.fill(new Ellipse2D.Double(r * 0.05, -r * 0.85, r * 0.8, r * 0.8));
                e.setColor(light);
                e.fill(new Ellipse2D.Double(r * 0.2, -r * 0.7, r * 0.3, r * 0.3));
            }
            case "heal" -> {
                e.setColor(Ui.alpha(c, 70)); // 빛 + 십자
                e.fill(new Ellipse2D.Double(-r * 0.9, -r * 0.9, r * 1.8, r * 1.8));
                e.setColor(light);
                e.fill(new Rectangle2D.Double(-r * 0.2, -r * 0.65, r * 0.4, r * 1.3));
                e.fill(new Rectangle2D.Double(-r * 0.65, -r * 0.2, r * 1.3, r * 0.4));
            }
            case "haste" -> {
                e.setColor(c); // 바람 줄기 셋 + 날개 끝
                for (int k = 0; k < 3; k++) {
                    double yy = -r * 0.5 + k * r * 0.5;
                    double len = k == 1 ? 1.6 : 1.1;
                    Path2D.Double w = new Path2D.Double();
                    w.moveTo(-r * 0.8, yy);
                    w.lineTo(-r * 0.8 + r * len * 0.7, yy);
                    w.quadTo(-r * 0.8 + r * len, yy, -r * 0.8 + r * len, yy - r * 0.3);
                    e.draw(w);
                }
                e.setColor(light);
                Path2D.Double tip = new Path2D.Double();
                tip.moveTo(r * 0.95, 0);
                tip.lineTo(r * 0.45, -r * 0.25);
                tip.lineTo(r * 0.45, r * 0.25);
                tip.closePath();
                e.fill(tip);
            }
            default -> {
                e.setColor(c);
                e.fill(new Ellipse2D.Double(-r * 0.5, -r * 0.5, r, r));
            }
        }
        e.dispose();
    }
}
