package pixelarena.client.screen;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import pixelarena.client.ClientMain;
import pixelarena.client.asset.Sprites;
import pixelarena.client.ui.Button;
import pixelarena.client.ui.Colors;
import pixelarena.client.ui.Ui;
import pixelarena.common.Game.Loadout;
import pixelarena.common.GameData;
import pixelarena.common.Net;

// 3번 탭: 방
// - 목록(rooms.png): 줄은 코드, 휠로 내림, 두 번 누르면 입장
// - 방 안(room.png): 두 사람 판·준비·나가기, 전장은 서버가 무작위
final class RoomTab extends Tab {
    private static final Rectangle LIST = new Rectangle(30, 130, 468, 728);
    private static final int ROW_H = 58;
    private static final int WHEEL_STEP = 48; // 휠 한 칸
    private static final Rectangle MEMBERS = new Rectangle(64, 383, 400, 150);

    private final List<Net.RoomInfo> list = new ArrayList<>();
    private int selectedId = -1; // 고른 방 번호
    private int scroll; // 목록 내린 px
    private boolean leaveRequested; // 직접 나감(경기 시작으로 비워질 땐 알림 안 띄움)
    private Net.RoomState room = Net.RoomState.NONE;
    private final Button refresh;
    private final Button create = new Button("create", 186, 872, 156, 44, this::createRoom);
    private final Button join = new Button("join", 348, 872, 156, 44, this::joinRoom);
    private final Button ready;
    private final Button leave;

    RoomTab(ClientMain app, MainScreen screen) {
        super(app, screen);
        refresh = new Button("refresh", 24, 872, 156, 44, () -> app.send(new Net.RoomListRequest()));
        ready = new Button("ready", 124, 547, 280, 46, () -> app.send(new Net.RoomReady(!myReady())));
        leave = new Button("leave", 124, 601, 280, 40, () -> {
            leaveRequested = true;
            app.send(new Net.RoomLeave());
        });
    }

    @Override
    List<Button> buttons() {
        if (inRoom()) {
            ready.name = myReady() ? "ready_cancel" : "ready";
            return List.of(ready, leave);
        }
        Net.RoomInfo r = selected();
        join.enabled = r != null && r.players() < 2; // 가득 찬 방 제외
        return List.of(refresh, create, join);
    }

    boolean inRoom() {
        return room.id() >= 0;
    }

    private boolean myReady() {
        for (Net.RoomMember m : room.members()) {
            if (m.nickname().equals(app.nickname)) return m.ready();
        }
        return false;
    }

    private Net.RoomInfo selected() {
        for (Net.RoomInfo r : list) {
            if (r.id() == selectedId) return r;
        }
        return null;
    }

    // ===== 목록 =====

    private int rowAt(int x, int y) {
        if (!LIST.contains(x, y)) return -1;
        int i = (y - LIST.y + scroll) / ROW_H;
        return i < list.size() ? i : -1;
    }

    @Override
    void press(int x, int y, int clicks) {
        if (inRoom()) return;
        int i = rowAt(x, y);
        if (i < 0) return;
        selectedId = list.get(i).id();
        if (clicks == 2) joinRoom();
    }

    @Override
    void wheel(int x, int y, int notches) {
        if (!inRoom() && LIST.contains(x, y)) scroll = clampScroll(scroll + notches * WHEEL_STEP);
    }

    private int clampScroll(int s) {
        return Math.max(0, Math.min(s, list.size() * ROW_H - LIST.height));
    }

    private void createRoom() {
        Loadout l = screen.readyLoadout();
        if (l == null) return;
        String name = Ui.prompt(screen, "방 만들기", "방 이름을 정하세요. (20자까지, 비우면 기본 이름)", app.nickname + "의 방");
        if (name != null) app.send(new Net.RoomCreate(name, l));
    }

    private void joinRoom() {
        Net.RoomInfo r = selected();
        if (r == null) {
            app.toast("입장할 방을 고르세요.", true);
            return;
        }
        Loadout l = screen.readyLoadout();
        if (l != null) app.send(new Net.RoomJoin(r.id(), l));
    }

    void onRoomList(List<Net.RoomInfo> rooms) {
        list.clear();
        list.addAll(rooms);
        if (selected() == null) selectedId = -1;
        scroll = clampScroll(scroll);
        screen.repaint();
    }

    // 새로 들어왔으면 true(메인이 이 탭을 보여 줌)
    boolean onRoomState(Net.RoomState state) {
        boolean wasInRoom = inRoom();
        room = state;
        if (!inRoom()) {
            if (wasInRoom && leaveRequested) app.toast("방에서 나왔습니다.", false);
            leaveRequested = false;
        }
        screen.repaint();
        return !wasInRoom && inRoom();
    }

    // ===== 그리기 =====

    @Override
    void draw(Graphics2D g) {
        if (inRoom()) {
            drawInside(g);
            return;
        }
        background(g, "rooms");
        String count = "방 " + list.size() + "개";
        g.setFont(Ui.font(Font.PLAIN, 12));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Colors.MUTED);
        g.drawString(count, 504 - fm.stringWidth(count), 94 + (22 - fm.getHeight()) / 2 + fm.getAscent());
        Graphics2D c = (Graphics2D) g.create();
        c.clip(LIST);
        if (list.isEmpty()) {
            String s = "열린 방이 없습니다. 방을 만들어 보세요.";
            c.setFont(Ui.font(Font.PLAIN, 14));
            c.drawString(s, LIST.x + (LIST.width - c.getFontMetrics().stringWidth(s)) / 2, LIST.y + 40);
        }
        for (int i = 0; i < list.size(); i++) {
            drawRow(c, list.get(i), list.get(i).id() == selectedId, LIST.x, LIST.y + i * ROW_H - scroll, LIST.width, ROW_H);
        }
        c.dispose();
        int content = list.size() * ROW_H;
        if (content > LIST.height) { // 스크롤 막대
            int barH = Math.max(20, LIST.height * LIST.height / content);
            int barY = LIST.y + (LIST.height - barH) * scroll / (content - LIST.height);
            g.setColor(Colors.LINE);
            g.fillRect(LIST.x + LIST.width - 6, barY, 4, barH);
        }
    }

    // 목록 한 줄: 번호, 이름, 방장, 인원(●○)
    private static void drawRow(Graphics2D g, Net.RoomInfo r, boolean selected, int x, int y, int w, int h) {
        boolean full = r.players() >= 2;
        g.setColor(selected ? Colors.ROW_SELECTED : Colors.PANEL);
        g.fill(Ui.chamfer(x + 2, y + 3, w - 4, h - 6, 4));
        if (selected) {
            g.setColor(Colors.GOLD);
            g.fillRect(x + 2, y + 9, 3, h - 18);
        }
        String no = "#" + r.id();
        g.setFont(Ui.font(Font.BOLD, 12));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Colors.MUTED);
        g.drawString(no, x + 14, y + h / 2 + fm.getAscent() / 2 - 1);
        int tx = x + 14 + Math.max(28, fm.stringWidth(no) + 10);
        g.setFont(Ui.font(Font.BOLD, 15));
        g.setColor(full ? Colors.MUTED : Colors.TEXT);
        g.drawString(r.name(), tx, y + h / 2 - 3);
        g.setFont(Ui.font(Font.PLAIN, 12));
        g.setColor(Colors.MUTED);
        g.drawString("방장 " + r.host() + (full ? "  ·  가득 참" : ""), tx, y + h / 2 + 15);
        for (int i = 0; i < 2; i++) {
            int cx = x + w - 40 + i * 16;
            int cy = y + h / 2;
            g.setColor(i < r.players() ? (full ? Colors.MUTED : Colors.GOOD) : Colors.LINE);
            if (i < r.players()) {
                g.fillOval(cx - 5, cy - 5, 10, 10);
            } else {
                g.drawOval(cx - 5, cy - 5, 10, 10);
            }
        }
    }

    // 방 안: 제목, 방장 | VS | 상대
    private void drawInside(Graphics2D g) {
        background(g, "room");
        String title = "#" + room.id() + "  " + room.name();
        g.setFont(Ui.font(Font.BOLD, 20));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(Colors.TEXT);
        g.drawString(title, 264 - fm.stringWidth(title) / 2, 343 + (28 - fm.getHeight()) / 2 + fm.getAscent());
        int plateW = Math.min(170, (MEMBERS.width - 50) / 2);
        int gap = MEMBERS.width - plateW * 2;
        for (int i = 0; i < 2; i++) {
            int x = MEMBERS.x + (i == 0 ? 0 : plateW + gap);
            memberPlate(g, i < room.members().size() ? room.members().get(i) : null, i == 0, x, MEMBERS.y, plateW,
                    MEMBERS.height);
        }
        g.setFont(Ui.font(Font.BOLD, 22));
        fm = g.getFontMetrics();
        g.setColor(Colors.GOLD);
        g.drawString("VS", MEMBERS.x + (MEMBERS.width - fm.stringWidth("VS")) / 2,
                MEMBERS.y + MEMBERS.height / 2 + fm.getAscent() / 2 - 2);
    }

    private void memberPlate(Graphics2D g, Net.RoomMember m, boolean host, int x, int y, int w, int h) {
        Ui.paintFrame(g, x, y, w, h, Colors.PANEL_DEEP);
        if (m == null) {
            g.setFont(Ui.font(Font.PLAIN, 13));
            FontMetrics fm = g.getFontMetrics();
            String t = "상대를 기다리는 중…";
            g.setColor(Colors.MUTED);
            g.drawString(t, x + (w - fm.stringWidth(t)) / 2, y + h / 2);
            return;
        }
        GameData.Character ch = app.data.character(m.characterId());
        Sprites sprites = app.assets.sprites(ch.id());
        Graphics2D s = (Graphics2D) g.create();
        s.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        s.drawImage(sprites.frame("front_idle", 0, true), x + (w - 80) / 2, y + 4, 80, 80, null);
        s.dispose();
        g.setFont(Ui.font(Font.BOLD, 15));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(m.nickname().equals(app.nickname) ? Colors.GOLD : Colors.TEXT);
        g.drawString(m.nickname(), x + (w - fm.stringWidth(m.nickname())) / 2, y + 100);
        String sub = (host ? "방장 · " : "") + ch.name();
        g.setFont(Ui.font(Font.PLAIN, 12));
        fm = g.getFontMetrics();
        g.setColor(Colors.MUTED);
        g.drawString(sub, x + (w - fm.stringWidth(sub)) / 2, y + 117);
        String state = m.ready() ? "준비 완료" : "준비 중";
        int cw = Ui.chipWidth(g, state, 11);
        Ui.paintChip(g, state, x + (w - cw) / 2, y + 124, m.ready() ? Colors.GOOD : Colors.MUTED, 11);
    }
}
