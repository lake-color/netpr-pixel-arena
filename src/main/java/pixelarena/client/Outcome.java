package pixelarena.client;

import java.awt.Color;
import pixelarena.client.ui.Ui;

// 경기 결과(내 쪽에서 본 승리·패배·무승부)와 그에 딸린 문구·효과음·그림·색
// - endColor : 대전 화면 경기 끝 문구 색
// - light / mid / dark : 결과 화면 판 색(글자·테두리 / 중간 막대 / 바탕)
// - 색은 결과 그림(금색·남색·은보라)에 맞춘다
public enum Outcome {
    WIN("승리", "win", "ui/result_win.png", Ui.GOLD,
            new Color(255, 218, 120), new Color(226, 150, 34), new Color(58, 34, 6)),
    LOSE("패배", "lose", "ui/result_lose.png", new Color(124, 134, 255),
            new Color(176, 188, 255), new Color(96, 104, 230), new Color(16, 18, 52)),
    DRAW("무승부", "draw", "ui/result_draw.png", new Color(214, 204, 236),
            new Color(230, 222, 246), new Color(160, 146, 196), new Color(36, 30, 54));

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

    // winnerSlot -1 = 무승부.
    public static Outcome of(int winnerSlot, int mySlot) {
        return winnerSlot < 0 ? DRAW : winnerSlot == mySlot ? WIN : LOSE;
    }
}
