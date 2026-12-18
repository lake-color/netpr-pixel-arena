package arena.client.battle;

import arena.client.Keys;
import arena.client.ui.Assets;
import arena.client.ui.Draw;
import arena.common.Game.Action;
import arena.common.Game;
import arena.common.GameData;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.geom.Arc2D;

// 아래 HUD(높이 96)와 위 상대 체력바: 틀은 구운 그림, 바뀌는 것만 그림
// - 기술 칸 순서: 카드 1~3, 궁극기, 기본 공격(AUTO)
final class Hud {
    private static final int HEIGHT = 96;
    private static final int PAD = 10;
    private static final int HP_Y = 9;
    private static final int HP_H = 18;
    private static final int TIME_W = 48;
    private static final Action[] KEYS = {Action.CARD_1, Action.CARD_2, Action.CARD_3, Action.ULTIMATE};

    private final GameData data;
    private final Keys keys;

    Hud(GameData data, Keys keys) {
        this.data = data;
        this.keys = keys;
    }

    // trail = 체력 막대 뒤 깎인 자리(비율), 마지막 30초는 시간 판이 붉은 그림
    void draw(Graphics2D g, Game.PlayerView me, int timeLeftMs, double trail) {
        int width = BattleScreen.W;
        long seconds = (long) Math.ceil(timeLeftMs / 1000.0);
        g.drawImage(Assets.image(seconds <= 30 ? "ui/battle/hud_warn.png" : "ui/battle/hud.png"), 0, 0, width, HEIGHT, null);
        clock(g, seconds, timeLeftMs);
        int hpW = width - PAD * 2 - TIME_W - 8;
        hpBar(g, me, PAD, hpW, trail);
        g.drawImage(Assets.image("ui/battle/hud_top.png"), 0, 0, width, HEIGHT, null);
        String hpText = me.hp() + " / " + me.maxHp() + (me.shield() > 0 ? "  +" + me.shield() : "");
        Draw.shadowText(g, hpText, PAD + hpW / 2, HP_Y + HP_H - 5, Assets.color("white"), 12, 0.5);

        // 기술 칸 5개
        int boxY = HP_Y + HP_H + 9;
        int boxH = HEIGHT - boxY - 7;
        int boxW = (width - PAD * 2 - 6 * 4) / 5;
        for (int i = 0; i < 5; i++) skillBox(g, me, i, PAD + i * (boxW + 6), boxY, boxW, boxH);
    }

    // 남은 시간: 30초부터 붉게, 10초부터는 초가 바뀐 직후 0.4초 동안 커졌다 돌아옴
    private static void clock(Graphics2D g, long seconds, int timeLeftMs) {
        int size = 14;
        if (seconds <= 10 && seconds > 0) {
            double pop = Math.max(0, (timeLeftMs % 1000) / 1000.0 - 0.6) / 0.4; // 바뀐 직후 1 → 0.4초 뒤 0
            size = (int) Math.round(14 + 4 * pop);
        }
        Color color = seconds <= 30 ? Assets.color("warn") : Assets.color("white");
        String text = String.format("%d:%02d", seconds / 60, seconds % 60);
        Draw.shadowText(g, text, BattleScreen.W - PAD - TIME_W / 2, HP_Y + HP_H - 3, color, size, 0.5);
    }

    // 깎인 자리 → 체력(초록 → 노랑 → 빨강) → 10 단위 눈금 → 보호막(흰 막대)
    private static void hpBar(Graphics2D g0, Game.PlayerView me, int x, int w, double trail) {
        double ratio = ratio(me.hp(), me.maxHp());
        Graphics2D g = (Graphics2D) g0.create();
        g.clip(Draw.chamfer(x, HP_Y, w, HP_H, 4));
        g.setColor(Assets.color("hp_trail"));
        g.fillRect(x, HP_Y, (int) (w * trail), HP_H);
        Color c = Assets.color(hpColor(ratio));
        Color top = Draw.mix(c, Color.WHITE, 0.25); // 위쪽은 흰색 쪽으로 1/4 밝게
        g.setPaint(new GradientPaint(0, HP_Y, top, 0, HP_Y + HP_H, c.darker()));
        g.fillRect(x, HP_Y, (int) (w * ratio), HP_H);
        g.setColor(Assets.color("white", 55 / 255.0));
        g.fillRect(x, HP_Y + 1, (int) (w * ratio), 2);
        g.setColor(Assets.color("black", 70 / 255.0));
        for (int v = 10; v < me.maxHp(); v += 10) {
            int lx = x + (int) (w * v / (double) me.maxHp());
            g.drawLine(lx, HP_Y + HP_H - 5, lx, HP_Y + HP_H);
        }
        if (me.shield() > 0) {
            g.setColor(Assets.color("pale", 230 / 255.0));
            g.fillRect(x, HP_Y + HP_H - 5, (int) (w * ratio(me.shield(), me.maxHp())), 5);
        }
        g.dispose();
    }

    // 체력 50% 초과 초록, 25% 초과 노랑, 그 아래 빨강
    private static String hpColor(double ratio) {
        if (ratio > 0.5) return "hp_high";
        if (ratio > 0.25) return "hp_mid";
        return "hp_low";
    }

    // 기술 칸: 아이콘 + 왼쪽 위 키 + 아래 이름(구운 그림), 쿨타임 중엔 시계 방향 그림자 + 남은 초
    private void skillBox(Graphics2D g, Game.PlayerView me, int i, int x, int y, int w, int h) {
        String id = me.skills().get(i);
        boolean ult = i == 3;
        boolean basic = i == 4;
        int left = me.cooldownLeft().get(i);
        int total = me.cooldownTotal().get(i);
        boolean ready = left == 0;

        // 아이콘 (쿨타임 중엔 흐리게)
        Polygon shape = Draw.chamfer(x, y, w, h, 5);
        Graphics2D art = (Graphics2D) g.create();
        art.clip(shape);
        art.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ready ? 0.95f : 0.35f));
        Draw.fit(art, data.skill(id).icon(), x + 2, y + 2, w - 4, h - 15);
        art.dispose();
        if (!ready) { // 남은 비율만큼 12시부터 덮은 그림자
            Graphics2D c = (Graphics2D) g.create();
            c.clip(shape);
            c.setColor(Assets.color("black", 120 / 255.0));
            double degrees = left / (double) total * 360;
            c.fill(new Arc2D.Double(x - w * 0.2, y - h * 0.2, w * 1.4, h * 1.4, 90, degrees, Arc2D.PIE));
            c.dispose();
            String s = left >= 10_000 ? String.valueOf(left / 1000) : String.format("%.1f", left / 1000.0);
            Draw.shadowText(g, s, x + w / 2, y + h / 2 + 6, Assets.color("white"), 16, 0.5);
        } else {
            Draw.fit(g, "ui/battle/skill_name/" + id + ".png", x + 1, y + h - 13, w - 2, 12);
        }

        // 테두리 + 키 딱지
        g.setColor(ready ? accent(id, ult, basic) : Assets.color("cooling"));
        g.setStroke(new BasicStroke(ready ? 1.5f : 1f));
        g.draw(Draw.chamfer(x, y, w - 1, h - 1, 5));
        g.setStroke(new BasicStroke(1f));
        keyTag(g, basic ? "AUTO" : keys.shortName(KEYS[i]), x + 2, y + 2, ult);
    }

    // 칸 테두리 색: 궁극기 금색, 기본 공격 전용 색, 카드는 카드 색
    private Color accent(String id, boolean ult, boolean basic) {
        if (ult) return Assets.color("gold");
        if (basic) return Assets.color("basic_skill");
        return new Color(data.skill(id).color());
    }

    // 칸 왼쪽 위 키 이름 딱지
    private static void keyTag(Graphics2D g, String key, int x, int y, boolean ult) {
        g.setFont(Assets.font(9, true));
        int textW = g.getFontMetrics().stringWidth(key);
        int w = Math.max(13, textW + 6);
        g.setColor(Assets.color("key_back", 220 / 255.0));
        g.fillRect(x, y, w, 12);
        g.setColor(ult ? Assets.color("gold") : Assets.color("key_text"));
        g.drawString(key, x + (w - textW) / 2, y + 9);
    }

    // 위 가운데 상대 체력(판·막대 바탕 = 구운 foe_bar.png), foe = null 이면 숨음
    static void foeBar(Graphics2D g, String name, Game.PlayerView foe, double trail) {
        int bw = 220;
        int bx = (BattleScreen.W - bw) / 2;
        int barY = 17;
        int barH = 8;
        Draw.fit(g, "ui/battle/foe_bar.png", bx - 7, 3, bw + 14, 28);
        g.setFont(Assets.font(9, true));
        g.setColor(Assets.color("text"));
        g.drawString(name, bx, 14);
        g.setColor(Assets.color("muted"));
        String hp = foe == null ? "???" : foe.hp() + " / " + foe.maxHp();
        g.drawString(hp, bx + bw - g.getFontMetrics().stringWidth(hp), 14);

        // 막대 (숨었으면 없음)
        if (foe == null) return;
        g.setColor(Assets.color("foe_trail"));
        g.fillRect(bx, barY, (int) (bw * trail), barH);
        g.setPaint(new GradientPaint(0, barY, Assets.color("foe_hp_top"), 0, barY + barH, Assets.color("foe_hp_bottom")));
        g.fillRect(bx, barY, (int) (bw * ratio(foe.hp(), foe.maxHp())), barH);
        if (foe.shield() > 0) {
            g.setColor(Assets.color("foe_shield"));
            g.fillRect(bx, barY, (int) (bw * ratio(foe.shield(), foe.maxHp())), 2);
        }
        g.setColor(Assets.color("black", 140 / 255.0));
        g.drawRect(bx, barY, bw - 1, barH - 1);
    }

    // v / max 를 0~1 로
    static double ratio(int v, int max) {
        return Math.max(0, Math.min(1, v / (double) max));
    }
}
