package pixelarena.client;

import java.io.ByteArrayOutputStream;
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

// 효과음. assets/sounds/<이름>.wav 가 있으면 그것을, 없으면 SoundBank 가 만든 소리를 낸다.
// 출력 줄 하나에 여러 소리를 섞어 보낸다(겹쳐도 끊기거나 '딱' 소리가 나지 않게).
// 소리 장치가 없거나 열 수 없으면 조용히 끈다(게임은 그대로 진행).
final class Sound {
    private static final int RATE = SoundBank.RATE;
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

    Sound(File assetDir) {
        this.assetDir = assetDir;
    }

    void play(String name) {
        play(name, 1f);
    }

    void play(String name, float gain) {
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

    // 그 이름의 소리를 미리 만들어 둔다(처음 재생 때 멈칫하지 않게).
    void preload(String... names) {
        for (String n : names) {
            cache.computeIfAbsent(n, this::load);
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

    private float[] load(String name) {
        File wav = new File(assetDir, "sounds/" + name + ".wav");
        if (wav.isFile()) {
            try {
                return readWav(wav);
            } catch (Exception | LinkageError e) {
                // 읽지 못하면 만든 소리로
            }
        }
        float[] s = synth(name);
        return s == null ? new float[0] : s;
    }

    // 코드로 만든 소리. 이름이 없으면 null.
    static float[] synth(String name) {
        return SoundBank.make(name);
    }

    // wav → 44.1kHz 모노 float. 채널은 평균, 샘플 빈도가 다르면 선형 보간.
    private static float[] readWav(File f) throws Exception {
        try (AudioInputStream src = AudioSystem.getAudioInputStream(f)) {
            AudioFormat sf = src.getFormat();
            AudioFormat pcm = new AudioFormat(sf.getSampleRate(), 16, sf.getChannels(), true, false);
            try (AudioInputStream in = AudioSystem.getAudioInputStream(pcm, src)) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                in.transferTo(bytes);
                byte[] b = bytes.toByteArray();
                int ch = pcm.getChannels();
                int frames = b.length / (2 * ch);
                float[] mono = new float[frames];
                for (int i = 0; i < frames; i++) {
                    float sum = 0;
                    for (int c = 0; c < ch; c++) {
                        int o = (i * ch + c) * 2;
                        sum += (short) ((b[o] & 0xff) | (b[o + 1] << 8)) / 32768f;
                    }
                    mono[i] = sum / ch;
                }
                double ratio = sf.getSampleRate() / RATE;
                if (Math.abs(ratio - 1) < 1e-6) {
                    return mono;
                }
                float[] out = new float[(int) (frames / ratio)];
                for (int i = 0; i < out.length; i++) {
                    double x = i * ratio;
                    int a = (int) x;
                    int c = Math.min(frames - 1, a + 1);
                    out[i] = (float) (mono[a] + (mono[c] - mono[a]) * (x - a));
                }
                return out;
            }
        }
    }
}
