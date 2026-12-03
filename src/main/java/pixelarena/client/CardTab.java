package pixelarena.client;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import pixelarena.common.Game.Action;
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
    private final JLabel info = Ui.muted(" ");
    private int pickedSlot = -1;     // 먼저 누른 덱 칸
    private String pickedCard;       // 먼저 누른 목록 카드(덱에 없는 것)
    private boolean locked;

    CardTab(ClientMain app) {
        this.app = app;
        List<GameData.Card> cards = app.data.cards();
        for (int i = 0; i < 3; i++) {
            deck[i] = cards.get(Math.min(i, cards.size() - 1)).id(); // 기본으로 앞의 3장
        }
        setOpaque(false);
        setLayout(new BorderLayout(0, 10));

        // ----- 위: 내 덱 3장 -----
        JPanel deckBox = Ui.framed(new JPanel(new BorderLayout(0, 6)), 10);
        deckBox.setBackground(Ui.PANEL);
        JPanel deckHead = new JPanel(new BorderLayout());
        deckHead.setOpaque(false);
        deckHead.add(Ui.title("내 덱", 18), BorderLayout.WEST);
        deckHead.add(hint, BorderLayout.EAST);
        deckBox.add(deckHead, BorderLayout.NORTH);
        JPanel slots = new JPanel(new GridLayout(1, 3, 10, 0));
        slots.setOpaque(false);
        for (int i = 0; i < 3; i++) {
            int slot = i;
            JPanel cell = new JPanel(new BorderLayout(0, 2));
            cell.setOpaque(false);
            deckViews[i] = new CardView(true);
            deckViews[i].setPreferredSize(new Dimension(110, 158));
            deckViews[i].onClick(() -> clickSlot(slot));
            cell.add(deckViews[i], BorderLayout.CENTER);
            slotKeys[i] = Ui.title(" ", 13);
            slotKeys[i].setForeground(Ui.MUTED);
            cell.add(slotKeys[i], BorderLayout.SOUTH);
            slots.add(cell);
        }
        deckBox.add(slots, BorderLayout.CENTER);
        add(deckBox, BorderLayout.NORTH);

        // ----- 아래: 전체 카드 목록 -----
        JPanel listBox = Ui.framed(new JPanel(new BorderLayout(0, 6)), 10);
        listBox.setBackground(Ui.PANEL);
        listBox.add(Ui.title("카드 목록", 16), BorderLayout.NORTH);
        JPanel grid = new JPanel(new GridLayout(0, 4, 8, 8));
        grid.setOpaque(false);
        for (GameData.Card c : cards) {
            CardView v = new CardView(false);
            v.cardId = c.id();
            v.setPreferredSize(new Dimension(90, 128));
            v.onClick(() -> clickCard(c.id()));
            collection.add(v);
            grid.add(v);
        }
        JPanel top = new JPanel(new BorderLayout()); // 줄 높이가 늘어나지 않게 위로 붙인다
        top.setOpaque(false);
        top.add(grid, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(top);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        listBox.add(scroll, BorderLayout.CENTER);
        add(listBox, BorderLayout.CENTER);

        JPanel south = new JPanel();
        south.setOpaque(false);
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        south.add(info);
        south.add(Box.createVerticalStrut(2));
        add(south, BorderLayout.SOUTH);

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
        for (int i = 0; i < 3; i++) {
            deckViews[i].cardId = deck[i];
            deckViews[i].picked = pickedSlot == i;
            slotKeys[i].setText("스킬 " + (i + 1) + " · " + app.keys.label(SLOT_KEYS[i]));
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
        String shown = pickedCard != null ? pickedCard : pickedSlot >= 0 ? deck[pickedSlot] : null;
        info.setText(shown == null ? "카드를 누르면 설명이 나옵니다." : describe(shown));
        repaint();
    }

    private String describe(String cardId) {
        GameData.Card card = app.data.card(cardId);
        GameData.Skill s = app.data.skill(card.skillId());
        return "<html><b>" + Ui.escape(card.name()) + "</b> - " + Ui.escape(s.description()) + "<br>피해 " + s.damage()
                + (s.count() > 1 ? " × " + s.count() : "") + " · 쿨타임 " + s.cooldownMs() / 1000.0 + "초"
                + " · 사거리 " + (int) s.range() + "</html>";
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

    // 카드 한 장. 그림(cards.properties 의 image)이 없으면 자리 표시 상자로 그린다.
    private final class CardView extends JComponent {
        private final boolean big;
        String cardId;
        boolean picked;
        boolean equipped;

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
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            GameData.Card card = app.data.card(cardId);
            GameData.Skill s = app.data.skill(card.skillId());
            int w = getWidth();
            int h = getHeight();
            int textH = big ? 36 : 32;
            int artH = h - textH;

            BufferedImage art = app.image(card.image());
            if (art != null) {
                g.setColor(Ui.BG);
                g.fillRoundRect(0, 0, w, artH, 10, 10);
                Ui.drawImage(g, art, 0, 0, w, artH, true);
            } else {
                Ui.drawPlaceholder(g, 0, 0, w, artH, tint(card), card.name());
            }
            if (!big && equipped) {
                g.setColor(new Color(0, 0, 0, 140)); // 덱에 있는 카드는 어둡게
                g.fillRoundRect(0, 0, w, artH, 10, 10);
                g.setColor(Ui.GOLD);
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
                g.drawString("장착 중", 6, 15);
            }

            g.setColor(Ui.TEXT);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, big ? 14 : 12));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(card.name(), (w - fm.stringWidth(card.name())) / 2, artH + fm.getAscent() + 2);
            g.setColor(Ui.MUTED);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            fm = g.getFontMetrics();
            String stat = "피해 " + s.damage() + (s.count() > 1 ? "×" + s.count() : "") + " · " + s.cooldownMs() / 1000.0 + "초";
            g.drawString(stat, (w - fm.stringWidth(stat)) / 2, h - 3);

            if (picked) {
                g.setColor(Ui.GOLD);
                g.setStroke(new BasicStroke(3));
                g.drawRoundRect(1, 1, w - 3, artH - 3, 10, 10);
            }
            g.dispose();
        }
    }

    // 카드마다 다른 자리 표시 색(목록 순서대로 색상환을 나눈다)
    private Color tint(GameData.Card card) {
        List<GameData.Card> all = app.data.cards();
        return Color.getHSBColor(all.indexOf(card) / (float) all.size(), 0.55f, 0.95f);
    }
}
