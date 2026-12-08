package pixelarena.client;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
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

    // trail = 체력 막대 뒤 '깎인 자리'(비율, BattleOverlay.trail).
    void draw(Graphics2D g, Game.PlayerView me, int timeLeftMs, int x, int top, int width, double trail) {
        g.setPaint(new GradientPaint(0, top, new Color(26, 28, 42), 0, top + BattleScreen.HUD_HEIGHT,
                new Color(14, 15, 24)));
        g.fillRect(x, top, width, BattleScreen.HUD_HEIGHT);
        g.setColor(new Color(90, 96, 130));
        g.drawLine(x, top, x + width, top);
        g.setColor(new Color(255, 255, 255, 18));
        g.drawLine(x, top + 1, x + width, top + 1);
        int pad = 10;
        int hpY = top + 9;
        int hpH = 18;
        int timeW = 48;
        int hpX = x + pad;
        int hpW = width - pad * 2 - timeW - 8;

        // 남은 시간: 작은 판. 마지막 30초는 붉게, 10초부터는 커졌다 작아진다
        long leftSec = Math.max(0, (long) Math.ceil(timeLeftMs / 1000.0)); // 궁극기 정지 중에는 줄지 않는다
        int tx = x + width - pad - timeW;
        java.awt.Polygon badge = Ui.chamfer(tx, hpY - 2, timeW, hpH + 4, 4);
        g.setColor(new Color(10, 11, 18));
        g.fill(badge);
        g.setColor(leftSec <= 30 ? new Color(200, 70, 60) : new Color(80, 86, 120));
        g.draw(badge);
        int size = 14;
        if (leftSec <= 10 && leftSec > 0) {
            double frac = (timeLeftMs % 1000) / 1000.0; // 초가 바뀔 때 커진다
            size = (int) Math.round(14 + 4 * Math.max(0, frac - 0.6) / 0.4);
        }
        text(g, String.format("%d:%02d", leftSec / 60, leftSec % 60), tx + timeW / 2, hpY + hpH - 3,
                leftSec <= 30 ? new Color(255, 120, 110) : Color.WHITE, size);

        // 체력: 어두운 칸 → 깎인 자리(밝은 색) → 체력(색은 남은 비율에 따라 초록 → 노랑 → 빨강) → 10 단위 눈금
        double ratio = hpRatio(me);
        java.awt.Polygon frame = Ui.chamfer(hpX, hpY, hpW, hpH, 4);
        g.setColor(new Color(44, 16, 18));
        g.fill(frame);
        Graphics2D bar = (Graphics2D) g.create();
        bar.clip(frame);
        bar.setColor(new Color(255, 236, 200));
        bar.fillRect(hpX, hpY, (int) (hpW * Math.max(trail, ratio)), hpH);
        Color hpColor = ratio > 0.5 ? new Color(90, 210, 110) : ratio > 0.25 ? new Color(235, 200, 70)
                : new Color(235, 80, 70);
        bar.setPaint(new GradientPaint(0, hpY, Ui.mix(hpColor, Color.WHITE, 0.25), 0, hpY + hpH, hpColor.darker()));
        bar.fillRect(hpX, hpY, (int) (hpW * ratio), hpH);
        bar.setColor(new Color(255, 255, 255, 55));
        bar.fillRect(hpX, hpY + 1, (int) (hpW * ratio), 2);
        bar.setColor(new Color(0, 0, 0, 70));
        for (int v = 10; v < me.maxHp(); v += 10) {
            int lx = hpX + (int) (hpW * v / (double) me.maxHp());
            bar.drawLine(lx, hpY + hpH - 5, lx, hpY + hpH);
        }
        if (me.shield() > 0) { // 보호막: 체력바 아래쪽에 흰 막대
            bar.setColor(new Color(240, 240, 255, 230));
            bar.fillRect(hpX, hpY + hpH - 5, (int) (hpW * shieldRatio(me)), 5);
        }
        bar.dispose();
        g.setColor(new Color(200, 205, 230, 160));
        g.draw(Ui.chamfer(hpX, hpY, hpW - 1, hpH - 1, 4));
        String hpText = me.hp() + " / " + me.maxHp() + (me.shield() > 0 ? "  +" + me.shield() : "");
        text(g, hpText, hpX + hpW / 2, hpY + hpH - 5, Color.WHITE, 12);

        Ability[] order = {Ability.SKILL_1, Ability.SKILL_2, Ability.SKILL_3, Ability.ULTIMATE, Ability.BASIC};
        int gap = 6;
        int boxY = hpY + hpH + 9;
        int boxH = top + BattleScreen.HUD_HEIGHT - boxY - 7;
        int boxW = (width - pad * 2 - gap * (order.length - 1)) / order.length;
        for (int i = 0; i < order.length; i++) {
            drawAbility(g, me, order[i], x + pad + i * (boxW + gap), boxY, boxW, boxH);
        }
    }

    // 기술 칸 하나: 그림(아이콘 → 카드 문양 → 캐릭터 얼굴) 위에 왼쪽 위 키, 아래 이름.
    // 쿨타임 중에는 이름 대신 가운데에 남은 초만 크게(글자가 겹치지 않게).
    private void drawAbility(Graphics2D g, Game.PlayerView me, Ability a, int x, int y, int w, int h) {
        GameData.Skill skill = app.data.findSkill(me.abilityIds().get(a.ordinal()));
        boolean ult = a == Ability.ULTIMATE;
        boolean card = skill != null && app.data.card(skill.id()) != null;
        int left = me.cooldownLeftMs().get(a.ordinal());
        int total = Math.max(1, me.cooldownTotalMs().get(a.ordinal()));
        boolean ready = left == 0;
        Color accent = ult ? Ui.GOLD : card ? CardArt.color(skill.id()) : new Color(150, 170, 210);

        java.awt.Polygon box = Ui.chamfer(x, y, w, h, 5);
        g.setColor(ult ? new Color(58, 42, 20) : new Color(30, 33, 46));
        g.fill(box);
        Graphics2D art = (Graphics2D) g.create();
        art.clip(box);
        art.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ready ? 0.95f : 0.35f));
        int artH = h - 13; // 아래 이름 줄을 뺀 높이
        BufferedImage icon = skill != null ? app.image(skill.icon()) : null;
        if (icon != null) {
            Ui.drawImage(art, icon, x + 2, y + 2, w - 4, artH - 2, false);
        } else if (card) {
            art.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            CardArt.emblem(art, skill.id(), x + w / 2.0, y + artH / 2.0 + 1, Math.min(w, artH) * 0.72);
        } else {
            portrait(art, me.characterId(), x + w / 2, y + artH / 2 + 1, artH - 2, accent);
        }
        art.dispose();

        if (!ready) { // 시계 방향으로 걷히는 그림자 + 남은 초
            Graphics2D clip = (Graphics2D) g.create();
            clip.clip(box);
            clip.setColor(new Color(0, 0, 0, 120));
            clip.fill(new Arc2D.Double(x - w * 0.2, y - h * 0.2, w * 1.4, h * 1.4, 90,
                    Math.min(1.0, left / (double) total) * 360, Arc2D.PIE));
            clip.dispose();
            String sec = left >= 10_000 ? String.valueOf(left / 1000) : String.format("%.1f", left / 1000.0);
            text(g, sec, x + w / 2, y + h / 2 + 6, Color.WHITE, 16);
        } else if (skill != null) {
            g.setColor(new Color(0, 0, 0, 150)); // 이름 줄 바탕
            g.fillRect(x + 1, y + h - 13, w - 2, 12);
            drawSkillName(g, skill.name(), x + w / 2, y + h - 3, w - 6);
        }
        g.setColor(ready ? accent : new Color(90, 94, 110));
        g.setStroke(new java.awt.BasicStroke(ready ? 1.5f : 1f));
        g.draw(Ui.chamfer(x, y, w - 1, h - 1, 5));
        g.setStroke(new java.awt.BasicStroke(1f));

        // 키(왼쪽 위 작은 표). 기본 공격은 자동이라 표 대신 'AUTO'
        String key = a.action == null ? "AUTO" : app.keys.shortLabel(a.action);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
        FontMetrics fm = g.getFontMetrics();
        int kw = Math.max(13, fm.stringWidth(key) + 6);
        g.setColor(new Color(10, 12, 18, 220));
        g.fillRect(x + 2, y + 2, kw, 12);
        g.setColor(ult ? Ui.GOLD : new Color(225, 228, 240));
        g.drawString(key, x + 2 + (kw - fm.stringWidth(key)) / 2, y + 11);
    }

    // 아이콘이 없는 캐릭터 기술(기본 공격·궁극기): 캐릭터 정면 그림의 얼굴 쪽을 잘라 원 안에.
    private void portrait(Graphics2D g, String characterId, int cx, int cy, int size, Color ring) {
        Sprites sprites = app.sprites(characterId);
        Ellipse2D circle = new Ellipse2D.Double(cx - size / 2.0, cy - size / 2.0, size, size);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Ui.alpha(ring, 50));
        g.fill(circle);
        if (sprites != null) {
            Graphics2D c = (Graphics2D) g.create();
            c.clip(circle);
            c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            BufferedImage f = sprites.frame("front_idle", 0, true);
            // 64칸의 위쪽 가운데(머리) 36×36 을 원 크기로
            int s = size * 64 / 36;
            c.drawImage(f, cx - s / 2, cy - size / 2 - s * 6 / 64, s, s, null);
            c.dispose();
        }
        g.setColor(ring);
        g.draw(circle);
    }

    // 기술 이름을 한 줄로 칸 너비(maxW) 안에: 글자를 9 → 7까지 줄이고, 그래도 넘치면 뒤를 '…'로 자른다.
    private static void drawSkillName(Graphics2D g, String name, int cx, int baseline, int maxW) {
        Color color = new Color(230, 230, 236);
        for (int size = 9; size >= 7; size--) {
            if (width(g, name, size) <= maxW) {
                text(g, name, cx, baseline, color, size);
                return;
            }
        }
        String s = name;
        while (s.length() > 1 && width(g, s + "…", 7) > maxW) {
            s = s.substring(0, s.length() - 1);
        }
        text(g, s.strip() + "…", cx, baseline, color, 7);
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
