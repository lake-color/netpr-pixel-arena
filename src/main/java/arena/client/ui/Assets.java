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
    private static final Properties COLORS = new Properties();
    private static final Map<String, BufferedImage> IMAGES = new HashMap<>();
    private static boolean muted;

    static {
        try (InputStream in = Assets.class.getResourceAsStream("/data/colors.properties")) {
            COLORS.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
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

    // a 에서 b 쪽으로 t(0~1)만큼 섞은 색
    public static Color mix(Color a, Color b, double t) {
        int red = (int) (a.getRed() + (b.getRed() - a.getRed()) * t);
        int green = (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int blue = (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return new Color(red, green, blue);
    }

    // 없으면 null (컷인 장 수를 알아볼 때 씀)
    public static synchronized BufferedImage image(String path) {
        return IMAGES.computeIfAbsent(path, k -> {
            try {
                return ImageIO.read(new File("assets", k));
            } catch (IOException e) {
                return null;
            }
        });
    }

    // 맑은 고딕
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
                gain.setValue((float) (20 * Math.log10(volume)));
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
