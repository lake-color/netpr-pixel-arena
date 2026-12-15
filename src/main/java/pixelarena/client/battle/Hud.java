package pixelarena.client.battle;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.geom.Arc2D;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Draw;
import pixelarena.common.Game;
import pixelarena.common.Game.Ability;
import pixelarena.common.GameData;

// 대전 화면 아래 HUD(96px)
// - 내 체력·보호막, 남은 시간
// - 기술 칸 5개(쿨타임·이름·키)
final class Hud {
    private final ClientMain app;

    Hud(ClientMain app) {
        this.app = app;
    }

    // HUD 좌표에 그림, trail = 체력 막대 뒤 깎인 자리(비율)
    // - 틀(바탕·칸·시간 판) = 구운 그림, 마지막 30초는 시간 판이 붉은 그림
    void draw(Graphics2D g, Game.PlayerView me, int timeLeftMs, double trail) {
        int width = BattleScreen.VIEW_W;
        long leftSec = Math.max(0, (long) Math.ceil(timeLeftMs / 1000.0)); // 궁극기 정지 중엔 안 줄어듦
        Draw.drawImage(g, app.assets.image(leftSec <= 30 ? "ui/battle/hud_warn.png" : "ui/battle/hud.png"), 0, 0, width,
                BattleScreen.HUD_HEIGHT, false);
        int pad = 10;
        int hpY = 9;
        int hpH = 18;
        int timeW = 48;
        int hpX = pad;
        int hpW = width - pad * 2 - timeW - 8;

        // 남은 시간: 마지막 30초 붉게, 10초부터 맥박
        int tx = width - pad - timeW;
        int size = 14;
        if (leftSec <= 10 && leftSec > 0) {
            double frac = (timeLeftMs % 1000) / 1000.0; // 초가 바뀔 때 커짐
            size = (int) Math.round(14 + 4 * Math.max(0, frac - 0.6) / 0.4);
        }
        Draw.shadowText(g, String.format("%d:%02d", leftSec / 60, leftSec % 60), tx + timeW / 2, hpY + hpH - 3,
                leftSec <= 30 ? Colors.WARN : Color.WHITE, size);

        // 체력: 깎인 자리 → 체력(초록 → 노랑 → 빨강) → 10 단위 눈금 → 테두리(구운 그림)
        double ratio = hpRatio(me);
        Graphics2D bar = (Graphics2D) g.create();
        bar.clip(Draw.chamfer(hpX, hpY, hpW, hpH, 4));
        bar.setColor(Colors.HP_TRAIL);
        bar.fillRect(hpX, hpY, (int) (hpW * Math.max(trail, ratio)), hpH);
        Color hpColor = ratio > 0.5 ? Colors.HP_HIGH : ratio > 0.25 ? Colors.HP_MID : Colors.HP_LOW;
        bar.setPaint(new GradientPaint(0, hpY, Draw.mix(hpColor, Color.WHITE, 0.25), 0, hpY + hpH, hpColor.darker()));
        bar.fillRect(hpX, hpY, (int) (hpW * ratio), hpH);
        bar.setColor(Draw.white(55));
        bar.fillRect(hpX, hpY + 1, (int) (hpW * ratio), 2);
        bar.setColor(Draw.black(70));
        for (int v = 10; v < me.maxHp(); v += 10) {
            int lx = hpX + (int) (hpW * v / (double) me.maxHp());
            bar.drawLine(lx, hpY + hpH - 5, lx, hpY + hpH);
        }
        if (me.shield() > 0) { // 보호막: 흰 막대
            bar.setColor(Draw.alpha(Colors.PALE, 230));
            bar.fillRect(hpX, hpY + hpH - 5, (int) (hpW * shieldRatio(me)), 5);
        }
        bar.dispose();
        Draw.drawImage(g, app.assets.image("ui/battle/hud_top.png"), 0, 0, width, BattleScreen.HUD_HEIGHT, false);
        String hpText = me.hp() + " / " + me.maxHp() + (me.shield() > 0 ? "  +" + me.shield() : "");
        Draw.shadowText(g, hpText, hpX + hpW / 2, hpY + hpH - 5, Color.WHITE, 12);

        Ability[] order = {Ability.SKILL_1, Ability.SKILL_2, Ability.SKILL_3, Ability.ULTIMATE, Ability.BASIC};
        int gap = 6;
        int boxY = hpY + hpH + 9;
        int boxH = BattleScreen.HUD_HEIGHT - boxY - 7;
        int boxW = (width - pad * 2 - gap * (order.length - 1)) / order.length;
        for (int i = 0; i < order.length; i++) {
            drawAbility(g, me, order[i], pad + i * (boxW + gap), boxY, boxW, boxH);
        }
    }

    // 기술 칸(바탕은 구운 그림): 아이콘 + 왼쪽 위 키 + 아래 이름
    // - 쿨타임 중엔 이름 대신 남은 초
    private void drawAbility(Graphics2D g, Game.PlayerView me, Ability a, int x, int y, int w, int h) {
        GameData.Skill skill = app.data.findSkill(me.abilityIds().get(a.ordinal()));
        boolean ult = a == Ability.ULTIMATE;
        boolean card = app.data.card(skill.id()) != null;
        int left = me.cooldownLeftMs().get(a.ordinal());
        int total = Math.max(1, me.cooldownTotalMs().get(a.ordinal()));
        boolean ready = left == 0;
        Color accent = ult ? Colors.GOLD : card ? app.assets.cardColor(skill.id()) : Colors.BASIC_SKILL;

        Polygon box = Draw.chamfer(x, y, w, h, 5);
        Graphics2D art = (Graphics2D) g.create();
        art.clip(box);
        art.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ready ? 0.95f : 0.35f));
        int artH = h - 13; // 이름 줄 뺀 높이
        Draw.drawImage(art, app.assets.image(skill.icon()), x + 2, y + 2, w - 4, artH - 2, false);
        art.dispose();

        if (!ready) { // 시계 방향 그림자 + 남은 초
            Graphics2D clip = (Graphics2D) g.create();
            clip.clip(box);
            clip.setColor(Draw.black(120));
            clip.fill(new Arc2D.Double(x - w * 0.2, y - h * 0.2, w * 1.4, h * 1.4, 90,
                    Math.min(1.0, left / (double) total) * 360, Arc2D.PIE));
            clip.dispose();
            String sec = left >= 10_000 ? String.valueOf(left / 1000) : String.format("%.1f", left / 1000.0);
            Draw.shadowText(g, sec, x + w / 2, y + h / 2 + 6, Color.WHITE, 16);
        } else {
            g.setColor(Draw.black(150)); // 이름 줄 바탕
            g.fillRect(x + 1, y + h - 13, w - 2, 12);
            drawSkillName(g, skill.name(), x + w / 2, y + h - 3, w - 6);
        }
        g.setColor(ready ? accent : Colors.COOLING);
        g.setStroke(new BasicStroke(ready ? 1.5f : 1f));
        g.draw(Draw.chamfer(x, y, w - 1, h - 1, 5));
        g.setStroke(new BasicStroke(1f));

        // 키 표(기본 공격은 'AUTO')
        String key = a.action == null ? "AUTO" : app.keys.shortLabel(a.action);
        g.setFont(Draw.font(Font.BOLD, 9));
        FontMetrics fm = g.getFontMetrics();
        int kw = Math.max(13, fm.stringWidth(key) + 6);
        g.setColor(Colors.KEY_BG);
        g.fillRect(x + 2, y + 2, kw, 12);
        g.setColor(ult ? Colors.GOLD : Colors.KEY_TEXT);
        Draw.centered(g, key, x + 2, kw, y + 11);
    }

    // 칸 너비 안에 이름 한 줄: 9 → 7 크기, 넘치면 '…'
    private static void drawSkillName(Graphics2D g, String name, int cx, int baseline, int maxW) {
        Color color = Colors.SKILL_NAME;
        for (int size = 9; size >= 7; size--) {
            if (Draw.textWidth(g, name, size) <= maxW) {
                Draw.shadowText(g, name, cx, baseline, color, size);
                return;
            }
        }
        Draw.shadowText(g, Draw.ellipsize(g.getFontMetrics(Draw.font(Font.BOLD, 7)), name, maxW), cx, baseline, color, 7);
    }

    static double hpRatio(Game.PlayerView p) {
        return p.maxHp() <= 0 ? 0 : Draw.clamp01(p.hp() / (double) p.maxHp());
    }

    // 최대 체력 기준
    static double shieldRatio(Game.PlayerView p) {
        return p.maxHp() <= 0 ? 0 : Draw.clamp01(p.shield() / (double) p.maxHp());
    }
}
