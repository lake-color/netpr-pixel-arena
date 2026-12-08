package pixelarena.client;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;

// 효과음. assets/sounds/<이름>.wav 가 있으면 그것을, 없으면 코드로 만든 짧은 소리를 낸다.
// 소리 장치가 없거나 열 수 없으면 조용히 끈다(게임은 그대로 진행).
final class Sound {
    private static final float RATE = 22050f;
    private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);

    private final File assetDir;
    private final Map<String, Clip> clips = new HashMap<>(); // 재생 스레드에서만 만진다
    private final ExecutorService player = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sound");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean broken;

    Sound(File assetDir) {
        this.assetDir = assetDir;
    }

    void play(String name) {
        if (broken) {
            return;
        }
        player.execute(() -> {
            try {
                Clip c = clips.get(name);
                if (c == null) {
                    c = open(name);
                    if (c == null) {
                        return;
                    }
                    clips.put(name, c);
                }
                c.stop();
                c.setFramePosition(0);
                c.start();
            } catch (Exception | LinkageError e) {
                broken = true; // 소리 장치 없음
            }
        });
    }

    private Clip open(String name) throws Exception {
        File wav = new File(assetDir, "sounds/" + name + ".wav");
        Clip clip = AudioSystem.getClip();
        if (wav.isFile()) {
            try (AudioInputStream in = AudioSystem.getAudioInputStream(wav)) {
                clip.open(in);
            }
            return clip;
        }
        byte[] pcm = synth(name);
        if (pcm == null) {
            return null;
        }
        clip.open(FORMAT, pcm, 0, pcm.length);
        return clip;
    }

    // 코드로 만든 소리: 음 높이(Hz)·길이(ms) 조각을 이어 붙인다. 이름이 없으면 null.
    static byte[] synth(String name) {
        return switch (name) {
            case "hit" -> tones(0.35, new double[][]{{520, 30, 1}, {260, 50, 2}});
            case "defeated" -> tones(0.45, new double[][]{{300, 120, 2}, {200, 160, 2}, {120, 320, 2}});
            case "match_start" -> tones(0.35, new double[][]{{523, 90, 0}, {659, 90, 0}, {784, 180, 0}});
            case "win" -> tones(0.35, new double[][]{{523, 110, 0}, {659, 110, 0}, {784, 110, 0}, {1047, 320, 0}});
            case "lose" -> tones(0.35, new double[][]{{392, 160, 0}, {330, 160, 0}, {262, 380, 0}});
            case "click" -> tones(0.25, new double[][]{{900, 25, 0}});
            case "ready" -> tones(0.3, new double[][]{{440, 140, 0}});
            case "fight" -> tones(0.4, new double[][]{{660, 60, 0}, {880, 220, 0}});
            case "heal" -> tones(0.3, new double[][]{{660, 70, 0}, {990, 120, 0}});
            default -> null;
        };
    }

    // 조각 = {주파수, 길이 ms, 파형(0 사각, 1 잡음 섞인 사각, 2 톱니)}. 조각마다 짧게 사라진다.
    private static byte[] tones(double volume, double[][] parts) {
        int total = 0;
        for (double[] p : parts) {
            total += (int) (RATE * p[1] / 1000);
        }
        byte[] out = new byte[total * 2];
        int i = 0;
        long seed = 12345;
        for (double[] p : parts) {
            int n = (int) (RATE * p[1] / 1000);
            for (int k = 0; k < n; k++, i++) {
                double t = k / RATE;
                double phase = (t * p[0]) % 1.0;
                double v = switch ((int) p[2]) {
                    case 1 -> {
                        seed = seed * 6364136223846793005L + 1442695040888963407L;
                        yield (phase < 0.5 ? 1 : -1) * 0.6 + ((seed >>> 40) / (double) (1L << 24) - 0.5) * 0.8;
                    }
                    case 2 -> phase * 2 - 1;
                    default -> phase < 0.5 ? 1 : -1;
                };
                double env = Math.min(1, k / (RATE * 0.004)) * (1 - k / (double) n); // 짧은 시작 + 사라짐
                short s = (short) (v * env * volume * Short.MAX_VALUE);
                out[i * 2] = (byte) s;
                out[i * 2 + 1] = (byte) (s >> 8);
            }
        }
        return out;
    }
}
