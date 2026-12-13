package pixelarena.client.screen;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Ui;
import pixelarena.common.GameData;

// 스킬 카드 앞면 그리기(카드 탭)
// - 카드 색 틀 + 카드 그림(assets/ui/cards/<id>.png) + 이름 띠 + 쿨타임·종류 표
final class CardArt {
    private CardArt() {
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
        Color c = app.assets.cardColor(card.id());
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
        BufferedImage art = app.assets.image(card.image());
        Graphics2D a = (Graphics2D) g.create();
        a.clip(Ui.chamfer(ax, ay, aw, ah, 4));
        if (art != null) {
            Ui.drawImage(a, art, ax, ay, aw, ah, true);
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
        g.setColor(Ui.alpha(Ui.INK, 210));
        g.fill(Ui.chamfer(8, 8, gw, gh, 3));
        g.setColor(Ui.ACCENT);
        g.drawString(cd, 13, 9 + fm.getAscent());
        String kind = kindLabel(card);
        int kw = fm.stringWidth(kind) + 10;
        g.setColor(Ui.alpha(Ui.INK, 210));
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
}
