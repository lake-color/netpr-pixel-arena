package pixelarena.client.asset;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

// 효과음을 코드로 만든다(44.1kHz 모노, float -1~1)
// - 재료: 사인 · 부드러운 톱니 · 종소리 배음 · 걸러 낸 잡음
// - 만드는 법: 짧은 시작 + 감쇠로 겹침 → 작은 잔향 → 정규화
// - assets/sounds/<이름>.wav 가 있으면 Sound 가 그것을 대신 쓴다
public final class SoundBank {
    static final int RATE = 44100;

    // 게임이 쓰는 소리: 이름 → 만드는 방법.
    private static final Map<String, Supplier<float[]>> SOUNDS = new LinkedHashMap<>();

    static {
        SOUNDS.put("click", SoundBank::click);
        SOUNDS.put("hit", SoundBank::hit);
        SOUNDS.put("hurt", SoundBank::hurt);
        SOUNDS.put("defeated", SoundBank::knockout);
        SOUNDS.put("ready", SoundBank::ready);
        SOUNDS.put("fight", SoundBank::fight);
        SOUNDS.put("match_start", SoundBank::matchFound);
        SOUNDS.put("win", SoundBank::win);
        SOUNDS.put("lose", SoundBank::lose);
        SOUNDS.put("draw", SoundBank::draw);
        SOUNDS.put("heal", SoundBank::heal);
        SOUNDS.put("ult", SoundBank::ultimate);
        SOUNDS.put("cast", SoundBank::cast);
        SOUNDS.put("meteor", SoundBank::meteor);
        SOUNDS.put("blink", SoundBank::blink);
        SOUNDS.put("barrier", SoundBank::barrier);
        SOUNDS.put("haste", SoundBank::haste);
        SOUNDS.put("tick", SoundBank::tick);
    }

    // 게임이 쓰는 소리 이름 전부(시작할 때 미리 만들어 둔다).
    public static final String[] NAMES = SOUNDS.keySet().toArray(new String[0]);

    private SoundBank() {
    }

    private enum Wave { SINE, TRI, SAW }

    // 이름 → 소리. 모르는 이름이면 null.
    static float[] make(String name) {
        Supplier<float[]> s = SOUNDS.get(name);
        return s == null ? null : s.get();
    }

    // ===== 소리 설계 =====

    // 버튼: 짧고 높은 '톡'
    private static float[] click() {
        float[] s = buf(40);
        add(s, tone(2200, 1500, 30, 0.5, 6, Wave.SINE), 0, 1.0);
        add(s, noise(12, 7000, 4000, 2000, 0.3, 2.5, 1), 0, 0.2);
        return finish(s, 0.32, 0, 0);
    }

    // 상대를 맞힘: 묵직한 저음 + 딱 소리 + 짧은 잡음
    private static float[] hit() {
        float[] s = buf(180);
        add(s, tone(190, 60, 150, 1, 45, Wave.SINE), 0, 1.0);
        add(s, tone(1150, 480, 60, 0.5, 14, Wave.TRI), 0, 0.45);
        add(s, noise(80, 4200, 1400, 400, 0.5, 18, 2), 0, 0.6);
        return finish(s, 0.62, 0.08, 0.35);
    }

    // 내가 맞음: 더 낮고 둔한 소리
    private static float[] hurt() {
        float[] s = buf(240);
        add(s, tone(130, 45, 220, 1, 70, Wave.SINE), 0, 1.0);
        add(s, noise(120, 1500, 400, 60, 1, 32, 3), 0, 0.9);
        add(s, tone(320, 210, 140, 2, 40, Wave.SAW), 0, 0.18);
        return finish(s, 0.7, 0.08, 0.35);
    }

    // 쓰러짐(K.O.): 큰 충격 + 길게 꺼지는 울림
    private static float[] knockout() {
        float[] s = buf(900);
        add(s, tone(120, 30, 850, 1, 240, Wave.SINE), 0, 1.0);
        add(s, noise(700, 2200, 200, 30, 1, 170, 4), 0, 0.85);
        add(s, tone(700, 170, 500, 3, 150, Wave.SAW), 0, 0.16);
        return finish(s, 0.9, 0.28, 1.1);
    }

    // 시작 연출 READY: 맑은 종소리 하나
    private static float[] ready() {
        float[] s = buf(700);
        add(s, bell(784, 650, 1.0), 0, 1.0);
        return finish(s, 0.45, 0.25, 0.9);
    }

    // FIGHT!: 밝은 화음 + 충격
    private static float[] fight() {
        float[] s = buf(1000);
        for (double f : new double[]{523.25, 659.25, 783.99, 1046.5}) {
            add(s, tone(f * 0.97, f, 900, 4, 320, Wave.SAW), 0, 0.3);
        }
        add(s, tone(95, 42, 400, 1, 120, Wave.SINE), 0, 0.9);
        add(s, noise(260, 4500, 700, 120, 1, 60, 5), 0, 0.5);
        return finish(s, 0.85, 0.3, 1.0);
    }

    // 매칭 잡힘: 올라가는 종소리 세 개
    private static float[] matchFound() {
        float[] s = buf(900);
        double[] notes = {659.25, 987.77, 1318.5};
        for (int i = 0; i < notes.length; i++) {
            add(s, bell(notes[i], 700, 1.0), i * 90, 0.8);
        }
        return finish(s, 0.55, 0.28, 1.0);
    }

    // 승리: 플럭 아르페지오 → 길게 울리는 화음
    private static float[] win() {
        float[] s = buf(2000);
        double[] arp = {523.25, 659.25, 783.99, 1046.5};
        for (int i = 0; i < arp.length; i++) {
            add(s, pluck(arp[i], 450), i * 110, 0.8);
        }
        for (double f : new double[]{523.25, 659.25, 783.99, 1046.5, 1318.5}) {
            add(s, bell(f, 1500, 1.4), 440, 0.35);
            add(s, tone(f, f, 1500, 20, 600, Wave.TRI), 440, 0.12);
        }
        return finish(s, 0.8, 0.3, 1.4);
    }

    // 패배: 내려가는 단조, 부드러운 소리
    private static float[] lose() {
        float[] s = buf(1700);
        double[] notes = {440, 349.23, 293.66};
        for (int i = 0; i < notes.length; i++) {
            add(s, tone(notes[i], notes[i] * 0.995, 900, 25, 380, Wave.TRI), i * 260, 0.7);
            add(s, tone(notes[i] / 2, notes[i] / 2, 900, 25, 380, Wave.SINE), i * 260, 0.35);
        }
        return finish(s, 0.6, 0.3, 1.3);
    }

    // 무승부: 두 음, 가운데 느낌
    private static float[] draw() {
        float[] s = buf(1300);
        add(s, bell(392, 1000, 1.2), 0, 0.8);
        add(s, bell(587.33, 1000, 1.2), 200, 0.8);
        return finish(s, 0.55, 0.3, 1.1);
    }

    // 회복: 반짝이며 올라가는 소리
    private static float[] heal() {
        float[] s = buf(800);
        double[] notes = {1046.5, 1318.5, 1568, 2093};
        for (int i = 0; i < notes.length; i++) {
            add(s, bell(notes[i], 500, 0.8), i * 60, 0.55);
        }
        add(s, noise(500, 12000, 8000, 5000, 40, 160, 6), 0, 0.05);
        return finish(s, 0.5, 0.3, 1.0);
    }

    // 궁극기: 빨려 드는 바람 → 쿵
    private static float[] ultimate() {
        float[] s = buf(1200);
        float[] whoosh = sweepNoise(480, 250, 4000, 380, 7);
        add(s, whoosh, 0, 0.6);
        add(s, tone(95, 32, 650, 1, 200, Wave.SINE), 450, 1.0);
        add(s, noise(500, 1800, 180, 30, 1, 140, 8), 450, 0.7);
        add(s, tone(220, 440, 450, 300, 400, Wave.SAW), 0, 0.1);
        return finish(s, 0.85, 0.28, 1.2);
    }

    // 투사체 카드: 짧은 '슉'
    private static float[] cast() {
        float[] s = buf(220);
        add(s, noise(180, 3800, 1000, 400, 8, 55, 9), 0, 0.6);
        add(s, tone(520, 1150, 110, 2, 35, Wave.TRI), 0, 0.3);
        return finish(s, 0.42, 0.1, 0.4);
    }

    // 메테오: 떨어지는 휘파람 + 낮은 울림
    private static float[] meteor() {
        float[] s = buf(800);
        add(s, tone(1500, 480, 700, 30, 420, Wave.SINE), 0, 0.45);
        add(s, noise(750, 500, 300, 30, 80, 300, 10), 0, 0.8);
        return finish(s, 0.48, 0.2, 0.7);
    }

    // 블링크: 위로 튀는 소리 + 반짝
    private static float[] blink() {
        float[] s = buf(350);
        add(s, tone(380, 2400, 130, 2, 60, Wave.TRI), 0, 0.6);
        add(s, bell(1760, 250, 0.6), 60, 0.35);
        return finish(s, 0.42, 0.25, 0.6);
    }

    // 수호 결계: 맑은 화음이 감싸는 느낌
    private static float[] barrier() {
        float[] s = buf(700);
        for (double f : new double[]{523.25, 783.99, 1046.5}) {
            add(s, tone(f * 0.98, f, 600, 30, 250, Wave.TRI), 0, 0.35);
        }
        add(s, noise(400, 9000, 5000, 2500, 30, 120, 11), 0, 0.05);
        return finish(s, 0.45, 0.25, 0.8);
    }

    // 질풍: 올라가는 바람
    private static float[] haste() {
        float[] s = buf(400);
        add(s, sweepNoise(320, 500, 3800, 150, 12), 0, 0.8);
        add(s, tone(480, 980, 250, 20, 120, Wave.TRI), 0, 0.22);
        return finish(s, 0.42, 0.12, 0.5);
    }

    // 남은 시간 초읽기
    private static float[] tick() {
        float[] s = buf(90);
        add(s, tone(1250, 1250, 80, 0.5, 18, Wave.SINE), 0, 1.0);
        add(s, tone(2500, 2500, 50, 0.5, 9, Wave.SINE), 0, 0.2);
        return finish(s, 0.3, 0, 0);
    }

    // ===== 재료 =====

    private static float[] buf(double ms) {
        return new float[(int) (RATE * ms / 1000)];
    }

    private static void add(float[] dst, float[] src, double atMs, double gain) {
        int off = (int) (RATE * atMs / 1000);
        for (int i = 0; i < src.length && off + i < dst.length; i++) {
            dst[off + i] += (float) (src[i] * gain);
        }
    }

    // 시작(attackMs) 뒤 지수 감쇠(tauMs), 끝 4ms 는 0으로 모아 '딱' 소리가 안 나게.
    private static double env(int i, int n, double attackMs, double tauMs) {
        double t = i * 1000.0 / RATE;
        double a = t < attackMs ? 0.5 - 0.5 * Math.cos(Math.PI * t / attackMs) : 1;
        double d = Math.exp(-Math.max(0, t - attackMs) / tauMs);
        int tail = (int) (RATE * 0.004);
        double end = n - i < tail ? (n - i) / (double) tail : 1;
        return a * d * end;
    }

    // 높이가 f0 → f1 로 (지수적으로) 바뀌는 음.
    private static float[] tone(double f0, double f1, double ms, double attackMs, double tauMs, Wave wave) {
        int n = (int) (RATE * ms / 1000);
        float[] out = new float[n];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double f = f0 * Math.pow(f1 / f0, i / (double) n);
            phase += f / RATE;
            double p = phase - Math.floor(phase);
            double v = switch (wave) {
                case SINE -> Math.sin(2 * Math.PI * p);
                case TRI -> 1 - 4 * Math.abs(p - 0.5);
                case SAW -> { // 배음을 나이퀴스트 아래 8개까지만: 거칠지 않은 톱니
                    double sum = 0;
                    int harmonics = (int) Math.min(8, RATE / 2.0 / f);
                    for (int k = 1; k <= harmonics; k++) {
                        sum += Math.sin(2 * Math.PI * p * k) / k;
                    }
                    yield sum * 0.6;
                }
            };
            out[i] = (float) (v * env(i, n, attackMs, tauMs));
        }
        return out;
    }

    // 종소리: 배음마다 다른 속도로 사라진다.
    private static float[] bell(double f, double ms, double length) {
        int n = (int) (RATE * ms / 1000);
        float[] out = new float[n];
        double[] ratio = {1, 2.0, 3.01, 4.2, 5.43};
        double[] amp = {1, 0.45, 0.22, 0.12, 0.06};
        double[] tau = {260, 160, 90, 60, 40};
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double v = 0;
            for (int k = 0; k < ratio.length; k++) {
                if (f * ratio[k] < RATE / 2.0) {
                    v += amp[k] * Math.sin(2 * Math.PI * f * ratio[k] * t) * Math.exp(-t * 1000 / (tau[k] * length));
                }
            }
            out[i] = (float) (v * 0.55 * env(i, n, 1.5, 1e9));
        }
        return out;
    }

    // 플럭: 처음엔 밝고 금방 둥글어지는 신스 줄 소리.
    private static float[] pluck(double f, double ms) {
        int n = (int) (RATE * ms / 1000);
        float[] out = new float[n];
        int harmonics = (int) Math.min(10, RATE / 2.0 / f);
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double v = 0;
            for (int k = 1; k <= harmonics; k++) {
                v += Math.sin(2 * Math.PI * f * k * t) / k * Math.exp(-t * (6 + 14 * k));
            }
            out[i] = (float) (v * 0.6 * env(i, n, 2, 1e9));
        }
        return out;
    }

    // 걸러 낸 잡음: 저역 통과 lpFrom → lpTo(Hz), 고역 통과 hp(Hz).
    private static float[] noise(double ms, double lpFrom, double lpTo, double hp, double attackMs, double tauMs,
                                 long seed) {
        int n = (int) (RATE * ms / 1000);
        float[] out = new float[n];
        Random r = new Random(seed);
        double lp = 0;
        double lp2 = 0;
        double hpState = 0;
        double hpPrev = 0;
        double hpA = Math.exp(-2 * Math.PI * hp / RATE);
        for (int i = 0; i < n; i++) {
            double cut = lpFrom * Math.pow(lpTo / lpFrom, i / (double) n);
            double a = 1 - Math.exp(-2 * Math.PI * cut / RATE);
            lp += a * (r.nextDouble() * 2 - 1 - lp);
            lp2 += a * (lp - lp2); // 두 번 걸러 높은 쉿 소리를 줄인다
            hpState = hpA * (hpState + lp2 - hpPrev);
            hpPrev = lp2;
            out[i] = (float) (hpState * 2.4 * env(i, n, attackMs, tauMs));
        }
        return out;
    }

    // 바람 소리: 저역 통과가 점점 열리며 커졌다가 끝에서 사라진다.
    private static float[] sweepNoise(double ms, double lpFrom, double lpTo, double riseMs, long seed) {
        int n = (int) (RATE * ms / 1000);
        float[] out = new float[n];
        Random r = new Random(seed);
        double lp = 0;
        double lp2 = 0;
        int rise = (int) (RATE * riseMs / 1000);
        for (int i = 0; i < n; i++) {
            double cut = lpFrom * Math.pow(lpTo / lpFrom, Math.min(1, i / (double) rise));
            double a = 1 - Math.exp(-2 * Math.PI * cut / RATE);
            lp += a * (r.nextDouble() * 2 - 1 - lp);
            lp2 += a * (lp - lp2);
            double g = i < rise ? Math.pow(i / (double) rise, 2) : Math.exp(-(i - rise) / (RATE * 0.05));
            out[i] = (float) (lp2 * 2.6 * g * env(i, n, 0, 1e9));
        }
        return out;
    }

    // 작은 방 잔향(Schroeder: 빗살 4개 + 전역 통과 2개). roomSec 만큼 꼬리를 늘린다.
    private static float[] reverb(float[] in, double wet, double roomSec) {
        int n = in.length + (int) (RATE * roomSec);
        float[] dry = new float[n];
        System.arraycopy(in, 0, dry, 0, in.length);
        float[] wetSig = new float[n];
        int[] combs = {1309, 1637, 1811, 1931};
        double fb = Math.min(0.84, 0.7 + roomSec * 0.1);
        for (int d : combs) {
            float[] line = new float[d];
            int p = 0;
            double damp = 0;
            for (int i = 0; i < n; i++) {
                double y = line[p];
                damp = y * 0.6 + damp * 0.4; // 높은 소리는 빨리 사라지게
                line[p] = (float) (dry[i] + damp * fb);
                wetSig[i] += (float) (y / combs.length);
                p = (p + 1) % d;
            }
        }
        for (int d : new int[]{225, 556}) {
            float[] line = new float[d];
            int p = 0;
            for (int i = 0; i < n; i++) {
                double buf = line[p];
                double y = -wetSig[i] * 0.5 + buf;
                line[p] = (float) (wetSig[i] + buf * 0.5);
                wetSig[i] = (float) y;
                p = (p + 1) % d;
            }
        }
        for (int i = 0; i < n; i++) {
            dry[i] += (float) (wetSig[i] * wet);
        }
        return dry;
    }

    // 잔향 → 꼬리 정리(뒤쪽 무음 자르고 끝 페이드) → 최고 크기를 peak 로.
    private static float[] finish(float[] s, double peak, double wet, double roomSec) {
        float[] out = wet > 0 ? reverb(s, wet, roomSec) : s;
        int end = out.length;
        while (end > 1 && Math.abs(out[end - 1]) < 1e-4) {
            end--;
        }
        if (end < out.length) {
            out = Arrays.copyOf(out, end);
        }
        int fade = Math.min(out.length, (int) (RATE * 0.03));
        for (int i = 0; i < fade; i++) {
            out[out.length - 1 - i] *= (float) (i / (double) fade);
        }
        float max = 1e-6f;
        for (float v : out) {
            max = Math.max(max, Math.abs(v));
        }
        float k = (float) (peak / max);
        for (int i = 0; i < out.length; i++) {
            out[i] *= k;
        }
        return out;
    }
}
