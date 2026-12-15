package pixelarena.client;

import java.awt.Color;
import pixelarena.client.ui.Colors;

// 경기 결과(내 쪽 기준)와 문구·효과음·그림·색
// - endColor: 대전 화면 끝 문구 색
// - light / mid / dark: 결과 판 색(글자·테두리 / 막대 / 바탕)
public enum Outcome {
    WIN("승리", "win", "ui/result_win.png", Colors.GOLD, Colors.WIN_LIGHT, Colors.WIN_MID, Colors.WIN_DARK),
    LOSE("패배", "lose", "ui/result_lose.png", Colors.LOSE, Colors.LOSE_LIGHT, Colors.LOSE_MID, Colors.LOSE_DARK),
    DRAW("무승부", "draw", "ui/result_draw.png", Colors.DRAW, Colors.DRAW_LIGHT, Colors.DRAW_MID, Colors.DRAW_DARK);

    public final String label;
    final String sound;
    public final String image;
    public final Color endColor;
    public final Color light;
    public final Color mid;
    public final Color dark;

    Outcome(String label, String sound, String image, Color endColor, Color light, Color mid, Color dark) {
        this.label = label;
        this.sound = sound;
        this.image = image;
        this.endColor = endColor;
        this.light = light;
        this.mid = mid;
        this.dark = dark;
    }

    // winnerSlot -1 = 무승부
    public static Outcome of(int winnerSlot, int mySlot) {
        return winnerSlot < 0 ? DRAW : winnerSlot == mySlot ? WIN : LOSE;
    }
}
