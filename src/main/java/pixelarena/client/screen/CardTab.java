package pixelarena.client.screen;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import pixelarena.client.ClientMain;
import pixelarena.client.ui.Button;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Draw;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;

// 1번 탭: 스킬 카드 덱
// - 위: 장착 3장(스킬 1·2·3) / 아래: 전체 12장 / 맨 아래: 설명
// - 카드 그림 = 구운 앞면: 목록 ui/cards/face/<id>.png, 덱 칸 ui/cards/deck/<id>.png
// - 상태 덮개: 장착 중(어둡게) / 고름(금색) / 마우스(옅은 테두리)
// - 목록 카드 + 덱 칸(순서 무관) → 그 칸 교체, 덱 칸끼리 → 자리 바꿈
public final class CardTab extends Tab {
    private static final Action[] SLOT_KEYS = {Action.SKILL_1, Action.SKILL_2, Action.SKILL_3};
    private static final int CARD_W = 115; // 목록 카드
    private static final int CARD_H = 149;
    private static final int[] SLOT_X = {23, 187, 351}; // 덱 칸 154×136
    private static final int SLOT_W = 154;
    private static final int SLOT_H = 136;
    private static final int DECK_Y = 122;
    private static final int KEY_Y = 260; // 칸 이름 + 키캡
    private static final int GRID_X = 22;
    private static final int GRID_Y = 350;
    private static final int GRID_STEP_X = 123;
    private static final int GRID_STEP_Y = 157;
    private static final Rectangle DETAIL = new Rectangle(22, 847, 484, 71);

    private final String[] deck = new String[3];
    private final List<String> all = new ArrayList<>(); // 목록 순서
    private int hoverView = -1; // 마우스 올린 칸: 0~2 덱, 3~ 목록
    private int pickedSlot = -1; // 먼저 누른 덱 칸
    private String pickedCard; // 먼저 누른 목록 카드
    private boolean locked;

    CardTab(ClientMain app, MainScreen screen) {
        super(app, screen);
        List<GameData.Card> cards = app.data.cards();
        cards.forEach(c -> all.add(c.id()));
        for (int i = 0; i < 3; i++) {
            deck[i] = all.get(Math.min(i, all.size() - 1)); // 기본: 앞의 3장
        }
        String[] saved = app.settings.get("deck", "").split(","); // 지난번 덱(서로 다른 3장일 때만)
        if (saved.length == 3 && app.data.validate(new Loadout(app.data.characters().get(0).id(), List.of(saved))) == null) {
            System.arraycopy(saved, 0, deck, 0, 3);
        }
    }

    List<String> cardIds() {
        return List.of(deck);
    }

    @Override
    List<Button> buttons() {
        return List.of();
    }

    // 매칭·방 안에서는 잠금
    void setLocked(boolean locked) {
        this.locked = locked;
        pickedSlot = -1;
        pickedCard = null;
        refresh();
    }

    // 덱 저장 + 다시 그림(키 설정 바뀌어도)
    public void refresh() {
        app.settings.put("deck", String.join(",", deck));
        screen.repaint();
    }

    // ----- 칸 자리 -----

    private static Rectangle deckRect(int slot) {
        return new Rectangle(SLOT_X[slot], DECK_Y, SLOT_W, SLOT_H);
    }

    private static Rectangle gridRect(int i) {
        return new Rectangle(GRID_X + i % 4 * GRID_STEP_X, GRID_Y + i / 4 * GRID_STEP_Y, CARD_W, CARD_H);
    }

    private int viewAt(int x, int y) {
        for (int i = 0; i < 3; i++) {
            if (deckRect(i).contains(x, y)) return i;
        }
        for (int i = 0; i < all.size(); i++) {
            if (gridRect(i).contains(x, y)) return 3 + i;
        }
        return -1;
    }

    // ----- 마우스 -----

    @Override
    boolean move(int x, int y) {
        hoverView = viewAt(x, y);
        return hoverView >= 0;
    }

    @Override
    void press(int x, int y, int clicks) {
        int v = viewAt(x, y);
        if (v < 0 || locked) return;
        if (v < 3) {
            clickSlot(v);
        } else {
            clickCard(all.get(v - 3));
        }
    }

    private void clickSlot(int slot) {
        if (pickedCard != null) {
            deck[slot] = pickedCard;
            pickedCard = null;
        } else if (pickedSlot == slot) {
            pickedSlot = -1;
        } else if (pickedSlot >= 0) {
            String t = deck[slot];
            deck[slot] = deck[pickedSlot];
            deck[pickedSlot] = t;
            pickedSlot = -1;
        } else {
            pickedSlot = slot;
        }
        refresh();
    }

    private void clickCard(String id) {
        int inDeck = List.of(deck).indexOf(id);
        if (inDeck >= 0) {
            pickedCard = null;
            clickSlot(inDeck); // 이미 장착한 카드 = 그 덱 칸 누름
            return;
        }
        if (pickedSlot >= 0) {
            deck[pickedSlot] = id;
            pickedSlot = -1;
        } else {
            pickedCard = id.equals(pickedCard) ? null : id;
        }
        refresh();
    }

    // ----- 그리기 -----

    @Override
    void draw(Graphics2D g) {
        background(g, "cards");
        List<String> inDeck = List.of(deck);
        for (int i = 0; i < 3; i++) {
            drawCard(g, "deck", deck[i], deckRect(i), false, pickedSlot == i, hoverView == i);
            drawSlotKey(g, "스킬 " + (i + 1), app.keys.label(SLOT_KEYS[i]), SLOT_X[i], KEY_Y, SLOT_W, 26);
        }
        for (int i = 0; i < all.size(); i++) {
            String id = all.get(i);
            boolean picked = id.equals(pickedCard) || (pickedSlot >= 0 && id.equals(deck[pickedSlot]));
            drawCard(g, "face", id, gridRect(i), inDeck.contains(id), picked, hoverView == 3 + i);
        }
        drawHint(g);
        drawDetail(g);
    }

    // 앞면 + 상태 덮개, kind = face(목록) / deck(덱 칸)
    private void drawCard(Graphics2D g, String kind, String id, Rectangle r, boolean equipped, boolean picked,
                          boolean hover) {
        String prefix = kind.equals("deck") ? "ui/main/deck_" : "ui/main/card_";
        image(g, "ui/cards/" + kind + "/" + id + ".png", r);
        if (equipped) image(g, prefix + "equipped.png", r);
        if (picked) {
            image(g, prefix + "picked.png", r);
        } else if (hover && !locked) {
            image(g, prefix + "hover.png", r);
        }
    }

    private void image(Graphics2D g, String path, Rectangle r) {
        Draw.drawImage(g, app.assets.image(path), r.x, r.y, r.width, r.height, false);
    }

    // 덱 칸 아래: 칸 이름 + 키캡
    private static void drawSlotKey(Graphics2D g, String label, String key, int x0, int y0, int w, int h) {
        g.setFont(Draw.font(Font.BOLD, 12));
        FontMetrics fm = g.getFontMetrics();
        int kw = Math.max(22, fm.stringWidth(key) + 12);
        int total = fm.stringWidth(label) + 6 + kw;
        int x = x0 + (w - total) / 2;
        int cy = y0 + h / 2;
        g.setColor(Colors.MUTED);
        g.drawString(label, x, cy + fm.getAscent() / 2 - 1);
        int kx = x + fm.stringWidth(label) + 6;
        g.setColor(Colors.INK);
        g.fill(Draw.chamfer(kx, cy - 10, kw, 21, 3));
        g.setColor(Draw.mix(Colors.LINE, Colors.TEXT, 0.25));
        g.draw(Draw.chamfer(kx, cy - 11, kw - 1, 20, 3));
        g.setColor(Colors.TEXT);
        Draw.centered(g, key, kx, kw, cy + fm.getAscent() / 2 - 2);
    }

    // '내 덱' 오른쪽 안내(오른쪽 끝 x 506, 줄 y 92~114)
    private void drawHint(Graphics2D g) {
        String text = locked ? "매칭 대기·방 안에서는 바꿀 수 없음"
                : pickedCard != null ? "넣을 덱 칸을 고르세요"
                : pickedSlot >= 0 ? "바꿀 카드나 다른 칸을 고르세요" : "";
        g.setFont(Draw.font(Font.PLAIN, 12));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(locked ? Colors.WARN : Colors.ACCENT);
        Draw.text(g, text, 506, Draw.middle(g, 92, 22), Draw.RIGHT);
    }

    // 설명할 카드: 마우스 → 고른 카드 → 고른 덱 칸
    private String shownCard() {
        if (hoverView >= 3) return all.get(hoverView - 3);
        if (hoverView >= 0) return deck[hoverView];
        return pickedCard != null ? pickedCard : pickedSlot >= 0 ? deck[pickedSlot] : null;
    }

    // 설명 칸: 이름·종류, 설명, 수치 표
    private void drawDetail(Graphics2D g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(DETAIL.x, DETAIL.y);
        String id = shownCard();
        if (id == null) {
            g.setFont(Draw.font(Font.PLAIN, 13));
            g.setColor(Colors.MUTED);
            g.drawString(locked ? "매칭 대기·방 안에서는 덱을 바꿀 수 없습니다." : "카드를 누르거나 마우스를 올리면 설명이 나옵니다.", 4, 18);
            g.dispose();
            return;
        }
        GameData.Card card = app.data.card(id);
        GameData.Skill s = app.data.skill(card.skillId());
        Color c = app.assets.cardColor(id);
        g.setFont(Draw.font(Font.BOLD, 16));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(c);
        g.drawString(card.name(), 4, fm.getAscent());
        Draw.paintChip(g, kindLabel(card), 4 + fm.stringWidth(card.name()) + 8, 2, c, 11);
        g.setFont(Draw.font(Font.PLAIN, 13));
        fm = g.getFontMetrics();
        g.setColor(Colors.TEXT);
        int ty = 24 + fm.getAscent();
        for (String line : wrap(s.description(), fm, DETAIL.width - 8)) {
            g.drawString(line, 4, ty);
            ty += fm.getHeight();
        }
        int cx = 4;
        int chipY = Math.min(DETAIL.height - 20, ty - fm.getAscent() + 8);
        for (String stat : stats(card, s)) {
            Draw.paintChip(g, stat, cx, chipY, Colors.MUTED, 11);
            cx += Draw.chipWidth(g, stat, 11) + 6;
        }
        g.dispose();
    }

    // kind → 표 글자
    private static String kindLabel(GameData.Card card) {
        return switch (card.kind()) {
            case "meteor" -> "낙하";
            case "blink" -> "이동";
            case "barrier" -> "방어";
            case "heal" -> "회복";
            case "haste" -> "강화";
            default -> "투사체";
        };
    }

    // 띄어쓰기 단위 줄바꿈
    private static List<String> wrap(String text, FontMetrics fm, int maxW) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (fm.stringWidth(next) > maxW && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        lines.add(line.toString());
        return lines;
    }

    private static List<String> stats(GameData.Card card, GameData.Skill s) {
        List<String> out = new ArrayList<>();
        if (s.damage() > 0) out.add("피해 " + s.damage() + (s.count() > 1 ? " × " + s.count() : ""));
        out.add("쿨타임 " + trim(s.cooldownMs() / 1000.0) + "초");
        switch (card.kind()) {
            case "meteor" -> out.add("범위 " + (int) s.radius());
            case "blink" -> out.add("거리 " + (int) s.range());
            case "barrier" -> out.add("보호막 " + (int) s.param("shield"));
            case "heal" -> out.add("회복 " + (int) s.param("heal"));
            case "haste" -> out.add("이동 +" + (int) s.param("speedPercent") + "% " + trim(s.param("durationMs") / 1000) + "초");
            default -> out.add("사거리 " + (int) s.range());
        }
        return out;
    }

    // 2.0 → "2", 1.5 → "1.5"
    static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((int) v) : String.valueOf(v);
    }
}
