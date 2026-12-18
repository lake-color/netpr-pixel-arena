package arena.client.screen;

import arena.client.App;
import arena.client.ui.Assets;
import arena.client.ui.Draw;
import arena.common.Game.Action;
import arena.common.Game;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;

// 덱 3장 + 카드 12장: 두 번 눌러 바꿈(덱↔덱 = 자리 바꿈, 덱↔목록 = 넣기), 올리거나 누른 카드 설명을 아래에
// - 칸 번호: 0~2 덱, 3~14 목록
public final class CardScreen extends Screen {
    private static final int SLOTS = Game.CARD_SLOTS;
    private static final int COLUMNS = 4;

    private int hovered = -1;
    private int picked = -1;

    public CardScreen(App app) {
        super(app, 0);
    }

    // 칸 번호 → 화면 자리 (덱 3칸은 위 한 줄, 목록은 4열)
    private static Rectangle cardBounds(int i) {
        if (i < SLOTS) return new Rectangle(23 + i * 164, 122, 154, 136);
        int k = i - SLOTS;
        return new Rectangle(22 + k % COLUMNS * 123, 350 + k / COLUMNS * 157, 115, 149);
    }

    private int cardCount() {
        return SLOTS + app.data().cardIds().size();
    }

    private String cardAt(int i) {
        return i < SLOTS ? app.settings().deck().get(i) : app.data().cardIds().get(i - SLOTS);
    }

    // 마우스 아래 카드
    @Override
    protected void mouseMoved(Point p) {
        hovered = -1;
        for (int i = 0; i < cardCount(); i++) {
            if (cardBounds(i).contains(p)) hovered = i;
        }
    }

    // 카드 두 번 눌러 바꾸기
    @Override
    protected void mouseClicked(Point p) {
        if (app.busy()) return; // 대기열·방에서는 덱 못 바꿈
        boolean bothInList = picked >= SLOTS && hovered >= SLOTS; // 목록끼리는 바꿀 게 없으니 고른 것만 옮김
        if (hovered < 0 || hovered == picked) {
            picked = -1; // 빈 곳이나 같은 카드: 취소
        } else if (picked < 0 || bothInList) {
            picked = hovered;
        } else {
            swap(picked, hovered);
            picked = -1;
        }
    }

    // 덱끼리 = 자리 바꿈, 덱과 목록 = 목록 카드를 그 칸에(이미 덱에 있으면 두 칸을 바꿈)
    private void swap(int a, int b) {
        List<String> deck = app.settings().deck();
        int slot = Math.min(a, b);
        int other = Math.max(a, b);
        String card = cardAt(other);
        int from = other < SLOTS ? other : deck.indexOf(card);
        if (from >= 0) deck.set(from, deck.get(slot));
        deck.set(slot, card);
        app.settings().saveDeck();
    }

    // 덱·목록 카드 + 아래 설명
    @Override
    protected void draw(Graphics2D g) {
        Draw.image(g, "ui/main/cards.png", PANEL);
        for (int i = 0; i < cardCount(); i++) {
            Rectangle r = cardBounds(i);
            String id = cardAt(i);
            boolean deck = i < SLOTS;
            Draw.image(g, "ui/cards/" + (deck ? "deck/" : "face/") + id + ".png", r);
            String kind = deck ? "deck" : "card";
            if (!deck && app.settings().deck().contains(id)) Draw.image(g, "ui/main/card_equipped.png", r);
            if (i == picked) Draw.image(g, "ui/main/" + kind + "_picked.png", r);
            else if (i == hovered) Draw.image(g, "ui/main/" + kind + "_hover.png", r);
            if (deck) drawKey(g, i, r);
        }

        // 아래 설명 (올린 카드, 없으면 고른 카드)
        int shown = hovered >= 0 ? hovered : picked;
        if (shown < 0) {
            Draw.text(g, "카드를 누르거나 마우스를 올리면 설명이 나옵니다.", 26, 870, Assets.font(13, false), Assets.color("sub"), Draw.LEFT);
            return;
        }
        String id = cardAt(shown);
        Draw.image(g, "ui/cards/detail/" + id + ".png", 22, 847, 484, 22);
        String[] lines = app.data().skill(id).description().split("\n");
        Draw.text(g, lines[0], 26, 886, Assets.font(13, false), Assets.color("text"), Draw.LEFT);
        if (lines.length > 1) Draw.text(g, lines[1], 26, 909, Assets.font(12, false), Assets.color("sub"), Draw.LEFT);
    }

    // 덱 칸 아래 "스킬 n [키]" 글자
    private void drawKey(Graphics2D g, int slot, Rectangle r) {
        String label = "스킬 " + (slot + 1);
        String key = app.keys().keyName(Action.CARDS.get(slot));
        int labelW = g.getFontMetrics(Assets.font(11, false)).stringWidth(label);
        int chipW = g.getFontMetrics(Assets.font(12, true)).stringWidth(key) + 10;
        double x = r.getCenterX() - (labelW + 6 + chipW) / 2.0;
        Draw.text(g, label, x, 277, Assets.font(11, false), Assets.color("sub"), Draw.LEFT);
        Draw.chip(g, key, x + labelW + 6 + chipW / 2.0, 272, Assets.font(12, true), Assets.color("text"), Assets.color("key_bg"), Assets.color("key_edge"));
    }
}
