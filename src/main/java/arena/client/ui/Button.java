package arena.client.ui;

import java.awt.Rectangle;

// 그림 버튼 하나: ui/main/button/<name>.png, 상태 그림은 <name>_hover·_down·_disabled·_on.png
// - 마우스 처리와 그리기는 Screen 이 버튼 목록을 돌며 함
public final class Button {
    private static final String DIR = "ui/main/button/";

    public final Rectangle bounds;
    public final Runnable action;
    public String name;
    public boolean visible = true;
    public boolean enabled = true;
    public boolean on; // 고른 탭처럼 눌린 채로 있는 버튼 (다시 눌러도 안 됨)
    public boolean hover;
    public boolean down;

    public Button(Rectangle bounds, String name, Runnable action) {
        this.bounds = bounds;
        this.name = name;
        this.action = action;
    }

    // 누르고 뗀 자리가 둘 다 버튼 위
    public boolean clicked() {
        return down && hover && visible && enabled && !on;
    }

    // 지금 상태 그림, 그 상태 그림이 없으면 기본 그림
    public String image() {
        String path = DIR + name + state() + ".png";
        return Assets.image(path) != null ? path : DIR + name + ".png";
    }

    private String state() {
        if (!enabled) return "_disabled";
        if (on) return "_on";
        if (down && hover) return "_down";
        if (hover) return "_hover";
        return "";
    }
}
