package pixelarena.client;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.image.BufferedImage;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.GameData;

// 대전 화면 아래 HUD(96px): 내 체력·보호막, 남은 시간, 기술 칸 5개(쿨타임·이름·키).
final class Hud {
    private final ClientMain app;

    Hud(ClientMain app) {
        this.app = app;
    }

    // ===== HUD: 체력바 + 남은 시간(위) → 스킬 쿨타임(아래) =====

    void draw(Graphics2D g, Game.PlayerView me, int timeLeftMs, int x, int top, int width) {
        g.setColor(new Color(22, 24, 30));
        g.fillRect(x, top, width, BattleScreen.HUD_HEIGHT);
        int pad = 10;
        int hpY = top + 10;
        int hpH = 18;
        int timeW = 40;
        int hpW = width - pad * 2 - timeW - 6;
        long leftSec = Math.max(0, (long) Math.ceil(timeLeftMs / 1000.0)); // 궁극기 정지 중에는 줄지 않는다
        text(g, String.format("%d:%02d", leftSec / 60, leftSec % 60), x + width - pad - timeW / 2, hpY + hpH - 3,
                leftSec <= 30 ? new Color(255, 120, 110) : Color.WHITE, 15);
        g.setColor(new Color(60, 20, 20));
        g.fillRoundRect(x + pad, hpY, hpW, hpH, 8, 8);
        g.setColor(new Color(90, 210, 110));
        g.fillRoundRect(x + pad, hpY, (int) (hpW * hpRatio(me)), hpH, 8, 8);
        if (me.shield() > 0) { // 보호막: 체력바 아래쪽에 흰 막대
            g.setColor(new Color(240, 240, 255, 220));
            g.fillRoundRect(x + pad, hpY + hpH - 6, (int) (hpW * shieldRatio(me)), 6, 6, 6);
        }
        g.setColor(Color.WHITE);
        g.drawRoundRect(x + pad, hpY, hpW, hpH, 8, 8);
        String hpText = "HP " + me.hp() + " / " + me.maxHp() + (me.shield() > 0 ? "  +" + me.shield() : "");
        text(g, hpText, x + pad + hpW / 2, hpY + hpH - 4, Color.WHITE, 12);

        Ability[] order = {Ability.SKILL_1, Ability.SKILL_2, Ability.SKILL_3, Ability.ULTIMATE, Ability.BASIC};
        int gap = 6;
        int boxY = hpY + hpH + 10;
        int boxH = top + BattleScreen.HUD_HEIGHT - boxY - 8;
        int boxW = (width - pad * 2 - gap * (order.length - 1)) / order.length;
        for (int i = 0; i < order.length; i++) {
            drawAbility(g, me, order[i], x + pad + i * (boxW + gap), boxY, boxW, boxH);
        }
    }

    private void drawAbility(Graphics2D g, Game.PlayerView me, Ability a, int x, int y, int w, int h) {
        GameData.Skill skill = app.data.findSkill(me.abilityIds().get(a.ordinal()));
        boolean ult = a == Ability.ULTIMATE;
        g.setColor(ult ? new Color(70, 50, 20) : new Color(40, 44, 56));
        g.fillRoundRect(x, y, w, h, 10, 10);
        BufferedImage icon = skill != null ? app.image(skill.icon()) : null;
        if (icon != null) {
            g.drawImage(icon, x + 4, y + 4, w - 8, h - 8, null);
        } else if (skill != null && app.data.card(skill.id()) != null) { // 아이콘이 없는 카드: 카드 문양을 옅게
            Graphics2D e = (Graphics2D) g.create();
            e.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            e.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f));
            CardArt.emblem(e, skill.id(), x + w / 2.0, y + h / 2.0 - 2, Math.min(w, h) * 0.55);
            e.dispose();
        }
        int left = me.cooldownLeftMs().get(a.ordinal());
        int total = Math.max(1, me.cooldownTotalMs().get(a.ordinal()));
        if (left > 0) {
            g.setColor(new Color(0, 0, 0, 170));
            Graphics2D clip = (Graphics2D) g.create(x, y, w, h);
            clip.fill(new Arc2D.Double(-w * 0.2, -h * 0.2, w * 1.4, h * 1.4, 90, Math.min(1.0, left / (double) total) * 360,
                    Arc2D.PIE));
            clip.dispose();
            text(g, String.format("%.1f", left / 1000.0), x + w / 2, y + h / 2 + 6, Color.WHITE, 15);
        }
        g.setColor(left == 0 ? (ult ? new Color(255, 200, 80) : new Color(140, 220, 255)) : Color.GRAY);
        g.drawRoundRect(x, y, w, h, 10, 10);
        text(g, a.label, x + w / 2, y + 13, Color.WHITE, 11);
        if (skill != null) {
            drawSkillName(g, skill.name(), x + w / 2, y + h - 18, w - 6);
        }
        String key = a.action == null ? "자동" : app.keys.label(a.action);
        text(g, "[" + key + "]", x + w / 2, y + h - 5, new Color(170, 170, 170), 10);
    }

    // 기술 이름을 칸 너비(maxW) 안에 맞춘다. 한 줄로 들어가면 글자를 조금까지만 줄이고,
    // 그래도 넘치면 가운데에 가까운 띄어쓰기에서 두 줄로 나눈다(두 번째 줄 기준선 = baseline).
    private static void drawSkillName(Graphics2D g, String name, int cx, int baseline, int maxW) {
        Color color = new Color(220, 220, 220);
        for (int size = 10; size >= 8; size--) {
            if (width(g, name, size) <= maxW) {
                text(g, name, cx, baseline, color, size);
                return;
            }
        }
        int split = name.indexOf(' ');
        for (int i = name.indexOf(' '); i >= 0; i = name.indexOf(' ', i + 1)) {
            if (Math.abs(i - name.length() / 2) < Math.abs(split - name.length() / 2)) {
                split = i;
            }
        }
        if (split < 0) { // 띄어쓰기가 없으면 한 줄로 최대한 줄인다
            text(g, name, cx, baseline, color, fitSize(g, maxW, 10, name));
            return;
        }
        String first = name.substring(0, split);
        String second = name.substring(split + 1);
        int size = fitSize(g, maxW, 9, first, second);
        text(g, first, cx, baseline - size - 1, color, size);
        text(g, second, cx, baseline, color, size);
    }

    // lines 가 모두 maxW 안에 들어가는 가장 큰 글자 크기(start 이하, 최소 6).
    private static int fitSize(Graphics2D g, int maxW, int start, String... lines) {
        for (int size = start; size > 6; size--) {
            boolean fits = true;
            for (String l : lines) {
                fits &= width(g, l, size) <= maxW;
            }
            if (fits) {
                return size;
            }
        }
        return 6;
    }

    private static int width(Graphics2D g, String s, int size) {
        return g.getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, size)).stringWidth(s);
    }

    static double hpRatio(Game.PlayerView p) {
        return p.maxHp() <= 0 ? 0 : Math.max(0, Math.min(1, p.hp() / (double) p.maxHp()));
    }

    // 보호막 막대 길이: 최대 체력 기준.
    static double shieldRatio(Game.PlayerView p) {
        return p.maxHp() <= 0 ? 0 : Math.max(0, Math.min(1, p.shield() / (double) p.maxHp()));
    }

    static void text(Graphics2D g, String s, int cx, int baseline, Color color, int size) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(new Color(0, 0, 0, 160));
        g.drawString(s, cx - fm.stringWidth(s) / 2 + 1, baseline + 1);
        g.setColor(color);
        g.drawString(s, cx - fm.stringWidth(s) / 2, baseline);
    }
}
