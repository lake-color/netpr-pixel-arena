package pixelarena.client.asset;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

// 효과음 재생
// - 소리 = assets/sounds/<이름>.wav (44.1kHz 모노 16비트). 없으면 소리 없음
// - 출력 줄 하나에 여러 소리를 섞는다(겹쳐도 끊기거나 '딱' 소리가 나지 않게)
// - 소리 장치를 못 열면 조용히 끈다(게임은 그대로 진행)
public final class Sound {
    private static final int RATE = 44100;
    private static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);
    private static final int BLOCK = 512;          // 한 번에 섞는 샘플 수(약 12ms)
    private static final int MAX_VOICES = 16;      // 동시에 나는 소리 수
    private static final long REPEAT_NANOS = 35_000_000L; // 같은 소리가 이보다 빨리 겹치면 하나만
    private static final float MASTER = 0.9f;

    private record Voice(float[] data, float gain, int[] pos) {
    }

    private final File assetDir;
    private final Map<String, float[]> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> lastPlayed = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Voice> pending = new ConcurrentLinkedQueue<>();
    private volatile boolean broken;
    private Thread mixer;

    public Sound(File assetDir) {
        this.assetDir = assetDir;
    }

    public void play(String name, float gain) {
        if (broken) {
            return;
        }
        long now = System.nanoTime();
        Long last = lastPlayed.put(name, now);
        if (last != null && now - last < REPEAT_NANOS) {
            return;
        }
        float[] data = cache.computeIfAbsent(name, this::load);
        if (data.length == 0) {
            return;
        }
        pending.add(new Voice(data, gain, new int[1]));
        start();
        LockSupport.unpark(mixer);
    }

    // assets/sounds/ 의 소리를 모두 미리 읽어 둔다(처음 재생 때 멈칫하지 않게).
    public void preload() {
        File[] files = new File(assetDir, "sounds").listFiles((d, n) -> n.endsWith(".wav"));
        for (File f : files == null ? new File[0] : files) {
            cache.computeIfAbsent(f.getName().replace(".wav", ""), this::load);
        }
    }

    private synchronized void start() {
        if (mixer == null) {
            mixer = new Thread(this::run, "sound");
            mixer.setDaemon(true);
            mixer.start();
        }
    }

    private void run() {
        SourceDataLine line;
        try {
            line = AudioSystem.getSourceDataLine(FORMAT);
            line.open(FORMAT, BLOCK * 2 * 6);
            line.start();
        } catch (Exception | LinkageError e) {
            broken = true; // 소리 장치 없음
            return;
        }
        List<Voice> voices = new ArrayList<>();
        float[] mix = new float[BLOCK];
        byte[] out = new byte[BLOCK * 2];
        int idle = 0;
        while (true) {
            Voice v;
            while ((v = pending.poll()) != null) {
                voices.add(v);
                if (voices.size() > MAX_VOICES) {
                    voices.remove(0); // 가장 오래된 소리부터 뺀다
                }
            }
            if (voices.isEmpty()) {
                if (++idle > RATE / BLOCK) { // 1초 넘게 조용하면 다음 소리까지 쉰다
                    idle = 0;
                    if (pending.isEmpty()) {
                        LockSupport.park(this);
                    }
                    continue;
                }
            } else {
                idle = 0;
            }
            Arrays.fill(mix, 0f);
            for (int k = voices.size() - 1; k >= 0; k--) {
                Voice voice = voices.get(k);
                int p = voice.pos()[0];
                int n = Math.min(BLOCK, voice.data().length - p);
                for (int i = 0; i < n; i++) {
                    mix[i] += voice.data()[p + i] * voice.gain();
                }
                voice.pos()[0] = p + n;
                if (p + n >= voice.data().length) {
                    voices.remove(k);
                }
            }
            for (int i = 0; i < BLOCK; i++) {
                float x = mix[i] * MASTER;
                // 여러 소리가 겹쳐 커져도 찢어지지 않게 부드럽게 누른다
                float y = Math.abs(x) < 0.7f ? x : (float) Math.copySign(0.7 + 0.3 * Math.tanh((Math.abs(x) - 0.7) / 0.3), x);
                short s = (short) (y * Short.MAX_VALUE);
                out[i * 2] = (byte) s;
                out[i * 2 + 1] = (byte) (s >> 8);
            }
            line.write(out, 0, out.length);
        }
    }

    // wav → float(-1~1). 없거나 못 읽으면 빈 소리.
    private float[] load(String name) {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new File(assetDir, "sounds/" + name + ".wav"))) {
            byte[] b = in.readAllBytes();
            float[] out = new float[b.length / 2];
            for (int i = 0; i < out.length; i++) {
                out[i] = (short) ((b[i * 2] & 0xff) | (b[i * 2 + 1] << 8)) / 32768f;
            }
            return out;
        } catch (Exception | LinkageError e) {
            return new float[0];
        }
    }
}
