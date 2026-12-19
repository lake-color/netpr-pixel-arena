package arena.client.screen;

import arena.client.App;
import arena.client.ui.Assets;
import arena.client.ui.Button;
import arena.client.ui.DrawImage;
import arena.client.ui.DrawText;
import arena.client.ui.TextBox;
import arena.common.Net;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

// 방 목록(새로고침·만들기·입장) ↔ 방 안(두 사람 일러스트, 준비·나가기)
// - 방 만들기: 한 번 누르면 이름 칸이 열리고, 다시 누르거나 Enter = 만들기, Esc = 취소
public final class RoomScreen extends Screen {
    private static final int ROW_X = 30;
    private static final int ROW_Y = 130;
    private static final int ROW_W = 468;
    private static final int ROW_H = 62;

    private final Button refresh;
    private final Button create;
    private final Button join;
    private final Button ready;
    private final Button leave;
    private final TextBox nameField = new TextBox(new Rectangle(24, 820, 480, 38));
    private List<Net.RoomSummary> rooms = List.of();
    private Net.RoomState inside; // null = 목록
    private int selectedId = -1;

    public RoomScreen(App app) {
        super(app, 2);
        refresh = button(new Rectangle(24, 872, 156, 44), "refresh", app::refreshRooms);
        create = button(new Rectangle(186, 872, 156, 44), "create", this::createRoom);
        join = button(new Rectangle(348, 872, 156, 44), "join", () -> app.joinRoom(selectedId));
        ready = button(new Rectangle(30, 760, 468, 62), "ready", () -> app.setReady(!isReady()));
        leave = button(new Rectangle(30, 834, 468, 52), "leave", app::leaveRoom);
        nameField.setVisible(false);
        nameField.addActionListener(e -> createRoom()); // Enter
        nameField.registerKeyboardAction(e -> nameField.setVisible(false), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_FOCUSED);
        add(nameField);
    }

    // 방 만들기 버튼: 처음엔 이름 칸 열기, 다시 누르면 만들기
    private void createRoom() {
        if (!nameField.isVisible()) {
            nameField.setText(app.settings().nickname() + "의 방");
            nameField.setVisible(true);
            nameField.requestFocusInWindow();
            nameField.selectAll();
            return;
        }
        nameField.setVisible(false);
        app.createRoom(nameField.getText());
    }

    // 방 목록 받음 (고른 방이 없어졌으면 선택 해제)
    public void onRoomList(List<Net.RoomSummary> list) {
        rooms = list;
        if (list.stream().noneMatch(r -> r.id() == selectedId)) selectedId = -1;
    }

    // 방 상태 받음 (null = 방에서 나옴)
    public void onRoomState(Net.RoomState state) {
        inside = state;
    }

    public boolean inRoom() {
        return inside != null;
    }

    // 방 안에서 내 준비 상태
    private boolean isReady() {
        return inside != null && inside.players().stream().anyMatch(p -> p.nickname().equals(app.settings().nickname()) && p.ready());
    }

    // 목록에서 방 고르기
    @Override
    protected void clickAt(Point p) {
        if (inside != null) return;
        int row = Math.floorDiv(p.y - ROW_Y, ROW_H);
        boolean onRow = p.x >= ROW_X && p.x < ROW_X + ROW_W && row >= 0 && row < rooms.size();
        if (onRow) selectedId = rooms.get(row).id();
    }

    // 목록·방 안에 따라 버튼 보이기
    @Override
    public void tick() {
        super.tick();
        boolean list = inside == null;
        if (!list) nameField.setVisible(false);
        refresh.visible = list;
        create.visible = list;
        join.visible = list;
        join.enabled = rooms.stream().anyMatch(r -> r.id() == selectedId && r.players() < 2);
        ready.visible = !list;
        leave.visible = !list;
        ready.name = isReady() ? "ready_cancel" : "ready";
    }

    // 방 목록 (방 안이면 drawInside)
    @Override
    protected void draw(Graphics2D g) {
        DrawImage.at(g, inside == null ? "ui/main/rooms.png" : "ui/main/room.png", PANEL);
        if (inside != null) {
            drawInside(g);
            return;
        }
        if (nameField.isVisible()) DrawText.plain(g, "방 이름 (Enter: 만들기, Esc: 취소)", 26, 812, Assets.font(12, true), Assets.color("gold"), DrawText.LEFT);
        DrawText.plain(g, "방 " + rooms.size() + "개", 502, 110, Assets.font(11, false), Assets.color("sub"), DrawText.RIGHT);
        for (int i = 0; i < rooms.size(); i++) {
            Net.RoomSummary r = rooms.get(i);
            int y = ROW_Y + i * ROW_H;
            DrawImage.at(g, "ui/main/" + (r.id() == selectedId ? "room_row_selected" : "room_row") + ".png", ROW_X, y, ROW_W, 58);
            DrawText.plain(g, "#" + r.id(), 44, y + 34, Assets.font(11, true), Assets.color("sub"), DrawText.LEFT);
            DrawText.plain(g, r.name(), 72, y + 26, Assets.font(15, true), Assets.color("text"), DrawText.LEFT);
            DrawText.plain(g, "방장 " + r.host(), 72, y + 45, Assets.font(11, false), Assets.color("sub"), DrawText.LEFT);
            DrawImage.at(g, "ui/main/" + (r.players() >= 2 ? "room_seats_full" : "room_seats_open") + ".png", 451, y + 22, 30, 14);
        }
    }

    // 방 이름, 두 사람 일러스트·닉네임·준비 칩, 빈자리
    private void drawInside(Graphics2D g) {
        DrawText.plain(g, "#" + inside.id() + "  " + inside.name(), W / 2.0, 186, Assets.font(18, true), Assets.color("text"), DrawText.CENTER);
        for (int i = 0; i < 2; i++) {
            int x = 30 + i * 244;
            int cx = x + 112;
            if (i >= inside.players().size()) {
                DrawImage.at(g, "ui/main/room_empty.png", x, 215, 224, 280);
                DrawText.plain(g, "상대를 기다리는 중...", cx, 355, Assets.font(13, false), Assets.color("sub"), DrawText.CENTER);
                continue;
            }
            Net.RoomPlayer p = inside.players().get(i);
            boolean me = p.nickname().equals(app.settings().nickname());
            DrawImage.at(g, "characters/" + p.characterId() + "/illust.png", x, 215, 224, 280);
            DrawText.plain(g, p.nickname(), cx, 527, Assets.font(17, true), me ? Assets.color("gold") : Assets.color("text"), DrawText.CENTER);
            String role = (i == 0 ? "방장 · " : "") + app.data().character(p.characterId()).name();
            DrawText.plain(g, role, cx, 549, Assets.font(12, false), Assets.color("sub"), DrawText.CENTER);
            if (p.ready()) DrawText.chip(g, "준비 완료", cx, 568, Assets.font(11, false), Assets.color("green"), Assets.color("green_bg"), Assets.color("green_edge"));
            else DrawText.chip(g, "준비 중", cx, 568, Assets.font(11, false), Assets.color("sub"), Assets.color("chip_bg"), Assets.color("chip_edge"));
        }
        DrawImage.at(g, "ui/battle/vs.png", 243, 341, 43, 29); // 대전 화면용 VS 그림을 작게
    }
}
