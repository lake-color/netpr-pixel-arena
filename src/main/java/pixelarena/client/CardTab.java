package pixelarena.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import pixelarena.common.Game.Action;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;

// 1번 탭: 스킬 카드 덱. 위에 장착한 카드 3장, 아래에 전체 카드 목록.
// 목록의 카드를 누른 뒤 덱 칸을 누르면(순서는 반대여도 됨) 그 칸의 카드가 바뀐다. 덱 칸끼리 누르면 자리를 바꾼다.
// 덱 1·2·3번 칸 = 스킬 1·2·3 키.
final class CardTab extends JPanel {
    private static final Action[] SLOT_KEYS = {Action.SKILL_1, Action.SKILL_2, Action.SKILL_3};

    private final ClientMain app;
    private final String[] deck = new String[3];
    private final CardView[] deckViews = new CardView[3];
    private final JLabel[] slotKeys = new JLabel[3];
    private final List<CardView> collection = new ArrayList<>();
    private final JLabel hint = Ui.muted(" ");
    private final Detail detail = new Detail();
    private final JPanel deckBox;
    private static final int DETAIL_MIN = 96;
    private String hovered;          // 마우스가 올라간 카드(설명 칸에 먼저 보인다)
    private int pickedSlot = -1;     // 먼저 누른 덱 칸
    private String pickedCard;       // 먼저 누른 목록 카드(덱에 없는 것)
    private boolean locked;

    CardTab(ClientMain app) {
        this.app = app;
        List<GameData.Card> cards = app.data.cards();
        for (int i = 0; i < 3; i++) {
            deck[i] = cards.get(Math.min(i, cards.size() - 1)).id(); // 기본으로 앞의 3장
        }
        String[] saved = app.settings.get("deck", "").split(","); // 지난번 덱(서로 다른 카드 3장일 때만)
        if (saved.length == 3 && app.data.validate(new Loadout(app.data.characters().get(0).id(), List.of(saved))) == null) {
            System.arraycopy(saved, 0, deck, 0, 3);
        }
        setOpaque(false);
        setLayout(new BorderLayout(0, 10));

        // ----- 위: 내 덱 3장 -----
        deckBox = Ui.framed(new JPanel(new BorderLayout(0, 8)), 10);
        JPanel deckHead = new JPanel(new BorderLayout());
        deckHead.setOpaque(false);
        deckHead.add(Ui.heading("내 덱"), BorderLayout.WEST);
        deckHead.add(hint, BorderLayout.EAST);
        deckBox.add(deckHead, BorderLayout.NORTH);
        JPanel slots = new JPanel(new GridLayout(1, 3, 10, 0));
        slots.setOpaque(false);
        for (int i = 0; i < 3; i++) {
            int slot = i;
            JPanel cell = new JPanel(new BorderLayout(0, 2));
            cell.setOpaque(false);
            deckViews[i] = new CardView(true);
            deckViews[i].setPreferredSize(new Dimension(108, 136));
            deckViews[i].onClick(() -> clickSlot(slot));
            cell.add(deckViews[i], BorderLayout.CENTER);
            slotKeys[i] = keyCap();
            cell.add(slotKeys[i], BorderLayout.SOUTH);
            slots.add(cell);
        }
        deckBox.add(slots, BorderLayout.CENTER);
        add(deckBox, BorderLayout.NORTH);

        // ----- 아래: 전체 카드 목록 -----
        JPanel listBox = Ui.framed(new JPanel(new BorderLayout(0, 8)), 10);
        listBox.add(Ui.heading("카드 목록  " + cards.size() + "장"), BorderLayout.NORTH);
        // 카드 비율(3:4)을 지키도록 칸 너비에 맞춰 높이를 정한다(창이 넓으면 카드도 커진다)
        JPanel grid = new JPanel(new GridLayout(0, 4, 8, 8)) {
            @Override
            public Dimension getPreferredSize() {
                Container parent = getParent();
                int w = parent == null ? 0 : parent.getWidth() - parent.getInsets().left - parent.getInsets().right;
                if (w <= 0) {
                    return super.getPreferredSize();
                }
                int rows = (cards.size() + 3) / 4;
                // 설명 칸(최소 DETAIL_MIN)을 남기고 들어가는 높이까지
                int avail = CardTab.this.getHeight() - deckBox.getHeight() - DETAIL_MIN - 70;
                int cardH = Math.min(150, (int) ((w - 3 * 8) / 4 * 1.3));
                if (CardTab.this.getHeight() > 0 && deckBox.getHeight() > 0) {
                    cardH = Math.max(70, Math.min(cardH, (avail - (rows - 1) * 8) / rows));
                }
                return new Dimension(w, rows * cardH + (rows - 1) * 8);
            }
        };
        grid.setOpaque(false);
        for (GameData.Card c : cards) {
            CardView v = new CardView(false);
            v.cardId = c.id();
            v.setPreferredSize(new Dimension(84, 112));
            v.onClick(() -> clickCard(c.id()));
            collection.add(v);
            grid.add(v);
        }
        listBox.add(grid, BorderLayout.CENTER);
        ComponentAdapter relayout = new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                grid.revalidate(); // 탭 크기가 바뀌면 카드 크기를 다시 정한다
            }
        };
        addComponentListener(relayout);
        listBox.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                grid.revalidate(); // 너비가 바뀌면 카드 높이를 다시 정한다
            }
        });

        // ----- 목록 바로 아래: 고른(또는 마우스가 올라간) 카드 설명. 남는 높이는 설명 칸이 갖는다 -----
        JPanel rest = new JPanel(new BorderLayout(0, 10));
        rest.setOpaque(false);
        rest.add(listBox, BorderLayout.NORTH);
        rest.add(Ui.boxed(detail, 10), BorderLayout.CENTER);
        add(rest, BorderLayout.CENTER);

        refresh();
    }

    List<String> cardIds() {
        return List.of(deck);
    }

    // 매칭 대기·방에 있는 동안은 들고 들어간 덱이 바뀌지 않게 잠근다.
    void setLocked(boolean locked) {
        this.locked = locked;
        pickedSlot = -1;
        pickedCard = null;
        refresh();
    }

    // 키 설정이 바뀌면 칸 아래 키 이름을 다시 쓴다.
    void refresh() {
        app.settings.put("deck", String.join(",", deck));
        for (int i = 0; i < 3; i++) {
            deckViews[i].cardId = deck[i];
            deckViews[i].picked = pickedSlot == i;
            slotKeys[i].setText("스킬 " + (i + 1) + "|" + app.keys.label(SLOT_KEYS[i]));
        }
        List<String> inDeck = List.of(deck);
        for (CardView v : collection) {
            v.equipped = inDeck.contains(v.cardId);
            v.picked = v.cardId.equals(pickedCard) || (pickedSlot >= 0 && v.cardId.equals(deck[pickedSlot]));
        }
        if (locked) {
            hint.setForeground(Ui.WARN);
            hint.setText("매칭 대기·방 안에서는 바꿀 수 없음");
        } else {
            hint.setForeground(Ui.ACCENT);
            hint.setText(pickedCard != null ? "넣을 덱 칸을 고르세요"
                    : pickedSlot >= 0 ? "바꿀 카드나 다른 칸을 고르세요" : " ");
        }
        repaint();
    }

    // 설명 칸에 보일 카드: 마우스가 올라간 카드 → 고른 카드 → 고른 덱 칸.
    private String shownCard() {
        return hovered != null ? hovered : pickedCard != null ? pickedCard : pickedSlot >= 0 ? deck[pickedSlot] : null;
    }

    // 덱 칸 아래 키 표시(키캡 모양).
    private static JLabel keyCap() {
        JLabel l = new JLabel(" ", JLabel.CENTER) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = Ui.smooth(g0);
                String[] parts = getText().split("\\|", 2);
                g.setFont(getFont());
                FontMetrics fm = g.getFontMetrics();
                String label = parts[0];
                String key = parts.length > 1 ? parts[1] : "";
                int kw = Math.max(22, fm.stringWidth(key) + 12);
                int total = fm.stringWidth(label) + 6 + kw;
                int x = (getWidth() - total) / 2;
                int cy = getHeight() / 2;
                g.setColor(Ui.MUTED);
                g.drawString(label, x, cy + fm.getAscent() / 2 - 1);
                int kx = x + fm.stringWidth(label) + 6;
                g.setColor(Ui.INK);
                g.fill(Ui.chamfer(kx, cy - 10, kw, 21, 3));
                g.setColor(Ui.mix(Ui.LINE, Ui.TEXT, 0.25));
                g.draw(Ui.chamfer(kx, cy - 11, kw - 1, 20, 3));
                g.setColor(Ui.TEXT);
                g.drawString(key, kx + (kw - fm.stringWidth(key)) / 2, cy + fm.getAscent() / 2 - 2);
                g.dispose();
            }
        };
        l.setFont(Ui.font(Font.BOLD, 12));
        l.setPreferredSize(new Dimension(100, 26));
        return l;
    }

    private void clickSlot(int slot) {
        if (locked) {
            return;
        }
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
        if (locked) {
            return;
        }
        int inDeck = List.of(deck).indexOf(id);
        if (inDeck >= 0) {
            pickedCard = null;
            clickSlot(inDeck); // 이미 장착한 카드는 그 덱 칸을 누른 것과 같다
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

    // 카드 한 장(CardArt 가 그린다). 마우스를 올리면 설명 칸에 먼저 보인다.
    private final class CardView extends JComponent {
        private final boolean big;
        String cardId;
        boolean picked;
        boolean equipped;
        private boolean hover;

        CardView(boolean big) {
            this.big = big;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void onClick(Runnable r) {
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    r.run();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    hovered = cardId;
                    CardTab.this.repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    if (cardId.equals(hovered)) {
                        hovered = null;
                    }
                    CardTab.this.repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.smooth(g0);
            CardArt.paintCard(g, app, app.data.card(cardId), getWidth(), getHeight(), !big && equipped, picked,
                    hover && !locked);
            g.dispose();
        }
    }

    // 설명 칸: 카드 이름·종류, 설명, 수치 표(피해·쿨타임·사거리/범위).
    private final class Detail extends JComponent {
        Detail() {
            setPreferredSize(new Dimension(100, 92));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = Ui.smooth(g0);
            String id = shownCard();
            if (id == null) {
                g.setFont(Ui.font(Font.PLAIN, 13));
                g.setColor(Ui.MUTED);
                String t = locked ? "매칭 대기·방 안에서는 덱을 바꿀 수 없습니다." : "카드를 누르거나 마우스를 올리면 설명이 나옵니다.";
                g.drawString(t, 4, 18);
                g.dispose();
                return;
            }
            GameData.Card card = app.data.card(id);
            GameData.Skill s = app.data.skill(card.skillId());
            Color c = app.cardColor(id);
            g.setFont(Ui.font(Font.BOLD, 16));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(c);
            g.drawString(card.name(), 4, fm.getAscent());
            int x = 4 + fm.stringWidth(card.name()) + 8;
            Ui.paintChip(g, CardArt.kindLabel(card), x, 2, c, 11);
            g.setFont(Ui.font(Font.PLAIN, 13));
            fm = g.getFontMetrics();
            g.setColor(Ui.TEXT);
            int ty = 24 + fm.getAscent();
            for (String line : wrap(s.description(), fm, getWidth() - 8)) {
                g.drawString(line, 4, ty);
                ty += fm.getHeight();
            }
            int cx = 4;
            int chipY = Math.min(getHeight() - 20, ty - fm.getAscent() + 8);
            for (String stat : stats(card, s)) {
                Ui.paintChip(g, stat, cx, chipY, Ui.MUTED, 11);
                cx += Ui.chipWidth(g, stat, 11) + 6;
            }
            g.dispose();
        }
    }

    // 띄어쓰기 단위로 maxW 안에 들어가게 줄을 나눈다.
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
        if (s.damage() > 0) {
            out.add("피해 " + s.damage() + (s.count() > 1 ? " × " + s.count() : ""));
        }
        out.add("쿨타임 " + CardArt.trim(s.cooldownMs() / 1000.0) + "초");
        switch (card.kind()) {
            case "meteor" -> out.add("범위 " + (int) s.radius());
            case "blink" -> out.add("거리 " + (int) s.range());
            case "barrier" -> out.add("보호막 " + (int) s.param("shield"));
            case "heal" -> out.add("회복 " + (int) s.param("heal"));
            case "haste" -> out.add("이동 +" + (int) s.param("speedPercent") + "% " + CardArt.trim(s.param("durationMs") / 1000) + "초");
            default -> out.add("사거리 " + (int) s.range());
        }
        return out;
    }
}
