package arena.client.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import javax.imageio.ImageIO;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;

// 그림·소리·색·글꼴 한 곳(그림은 assets/ 에서 한 번 읽고 기억)
public final class Assets {
    public static final Color TEXT;
    public static final Color SUB;
    public static final Color GOLD;
    public static final Color GREEN;
    public static final Color GREEN_BG;
    public static final Color GREEN_EDGE;
    public static final Color CHIP_BG;
    public static final Color CHIP_EDGE;
    public static final Color KEY_BG;
    public static final Color KEY_EDGE;
    public static final Color FIELD_BG;
    public static final Color FIELD_EDGE;
    private static final Properties COLORS = new Properties();
    private static final Map<String, BufferedImage> IMAGES = new HashMap<>();
    private static boolean muted;

    static {
        try (InputStream in = Assets.class.getResourceAsStream("/data/colors.properties")) {
            COLORS.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        TEXT = color("text");
        SUB = color("sub");
        GOLD = color("gold");
        GREEN = color("green");
        GREEN_BG = color("green_bg");
        GREEN_EDGE = color("green_edge");
        CHIP_BG = color("chip_bg");
        CHIP_EDGE = color("chip_edge");
        KEY_BG = color("key_bg");
        KEY_EDGE = color("key_edge");
        FIELD_BG = color("field_bg");
        FIELD_EDGE = color("field_edge");
    }

    private Assets() {
    }

    // colors.properties 의 이름으로, alpha 0~1
    public static Color color(String name, double alpha) {
        Color c = Color.decode(COLORS.getProperty(name));
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(255 * Math.max(0, Math.min(1, alpha))));
    }

    public static Color color(String name) {
        return color(name, 1);
    }

    // 없으면 null(그리는 쪽에서 건너뜀)
    public static synchronized BufferedImage image(String path) {
        return IMAGES.computeIfAbsent(path, k -> {
            try {
                return ImageIO.read(new File("assets", k));
            } catch (IOException e) {
                return null;
            }
        });
    }

    public static Font font(int size, boolean bold) {
        return new Font("Malgun Gothic", bold ? Font.BOLD : Font.PLAIN, size);
    }

    public static boolean muted() {
        return muted;
    }

    public static void setMuted(boolean on) {
        muted = on;
    }

    public static void play(String name) {
        play(name, 1f);
    }

    // assets/sounds/<name>.wav, volume 0~1
    public static void play(String name, float volume) {
        if (muted) return;
        try {
            Clip clip = AudioSystem.getClip();
            clip.open(AudioSystem.getAudioInputStream(new File("assets/sounds/" + name + ".wav")));
            if (volume < 1 && clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN); // 데시벨
                gain.setValue(Math.max(gain.getMinimum(), (float) (20 * Math.log10(volume))));
            }
            clip.addLineListener(e -> {
                if (e.getType() == LineEvent.Type.STOP) clip.close(); // 다 울리면 닫음
            });
            clip.start();
        } catch (Exception e) {
            // 소리 장치 없음
        }
    }
}
