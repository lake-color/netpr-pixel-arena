package pixelarena.client.ui;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import pixelarena.client.asset.Assets;

// 캔버스 위 버튼: 구운 그림(assets/ui/main/button/)을 상태별로 골라 그림
// - <name>.png / _hover / _down(누름) / _disabled / _on(고른 탭), 없는 상태는 기본 그림
// - 글자·색이 바뀌는 버튼은 name 을 바꿈(소리 켜짐 ↔ 꺼짐)
public final class Button {
    private static final String DIR = "ui/main/button/";

    public final Rectangle bounds;
    public String name;
    public boolean enabled = true;
    public boolean selected;
    private final Runnable action;
    boolean hover;
    boolean down;

    public Button(String name, int x, int y, int w, int h, Runnable action) {
        this.name = name;
        this.bounds = new Rectangle(x, y, w, h);
        this.action = action;
    }

    public void draw(Graphics2D g, Assets assets) {
        String state = selected ? "_on" : !enabled ? "_disabled" : down ? "_down" : hover ? "_hover" : "";
        BufferedImage img = assets.image(DIR + name + state + ".png");
        if (img == null) img = assets.image(DIR + name + ".png");
        if (img != null) Ui.drawImage(g, img, bounds.x, bounds.y, bounds.width, bounds.height, false);
    }

    // ===== 마우스(캔버스 좌표) =====

    // 올린 버튼 표시, 켜진 버튼 위면 true
    public static boolean hover(List<Button> buttons, int x, int y) {
        boolean any = false;
        for (Button b : buttons) {
            b.hover = b.bounds.contains(x, y);
            if (b.hover && b.enabled && !b.selected) any = true;
        }
        return any;
    }

    // 버튼 위면 true(누른 표시만, 실행은 뗄 때)
    public static boolean press(List<Button> buttons, int x, int y) {
        for (Button b : buttons) {
            if (b.bounds.contains(x, y)) {
                b.down = b.enabled && !b.selected;
                return true;
            }
        }
        return false;
    }

    // 누른 버튼 위에서 떼면 실행
    public static void release(List<Button> buttons, int x, int y) {
        Button hit = null;
        for (Button b : buttons) {
            if (b.down && b.bounds.contains(x, y)) hit = b;
            b.down = false;
        }
        if (hit != null) {
            Ui.clickSound.run();
            hit.action.run();
        }
    }
}
