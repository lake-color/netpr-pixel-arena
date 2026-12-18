package arena.client.ui;

import java.awt.image.BufferedImage;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

// 가로로 이어 붙인 그림 줄 자르기 + 캐릭터 동작 그림
// - 동작 그림 = motion/<면>_<동작>.png (면 = back·front), 칸마다 시간 = motion/motion.properties
// - 맞았을 때 겹치는 붉은 실루엣 = motion/<면>_<동작>_silhouette.png
// - 캐릭터 칸 64, 발바닥 y 60
public final class Sprites {
    public static final int CELL = 64;
    public static final int FOOT_Y = 60;
    private static final Map<String, BufferedImage[]> CELLS = new HashMap<>();
    private static final Map<String, Properties> MOTIONS = new HashMap<>();

    private Sprites() {
    }

    // 그림 줄을 size 칸으로 나눔 (size 0 = 높이만큼 정사각형), 그림이 없으면 빈 배열
    public static BufferedImage[] cells(String path, int size) {
        return CELLS.computeIfAbsent(path + "@" + size, k -> {
            BufferedImage strip = Assets.image(path);
            if (strip == null) return new BufferedImage[0];
            int s = size == 0 ? strip.getHeight() : size;
            BufferedImage[] out = new BufferedImage[Math.max(1, strip.getWidth() / s)];
            for (int i = 0; i < out.length; i++) {
                out[i] = strip.getSubimage(i * s, 0, Math.min(s, strip.getWidth()), Math.min(s, strip.getHeight()));
            }
            return out;
        });
    }

    // i 번째 칸 (넘치면 끝 칸), 그림이 없으면 null
    public static BufferedImage cell(String path, int size, int i) {
        BufferedImage[] f = cells(path, size);
        return f.length == 0 ? null : f[Math.max(0, Math.min(f.length - 1, i))];
    }

    // 동작 그림에서 ms 지난 칸 (loop 아니면 끝 칸에 멈춤), silhouette = 붉은 실루엣
    public static BufferedImage frame(String character, String sheet, long ms, boolean loop, boolean silhouette) {
        String path = "characters/" + character + "/motion/" + sheet + (silhouette ? "_silhouette" : "") + ".png";
        return cell(path, CELL, frameIndex(character, sheet, ms, loop));
    }

    // 칸마다 머무는 시간이 달라서 앞 칸 시간을 빼 가며 찾음
    private static int frameIndex(String character, String sheet, long ms, boolean loop) {
        int[] d = durations(character, sheet);
        long t = loop ? ms % length(character, sheet) : Math.min(ms, length(character, sheet) - 1);
        int i = 0;
        while (i < d.length - 1 && t >= d[i]) {
            t -= d[i];
            i++;
        }
        return i;
    }

    // 동작 한 번 길이(ms)
    public static int length(String character, String sheet) {
        return Arrays.stream(durations(character, sheet)).sum();
    }

    // 공격 동작 시작부터 발사 칸까지 ms (노바 조준선과 동작 맞추기)
    public static int fireLeadMs(String character, String sheet) {
        int fire = Integer.parseInt(motion(character).getProperty("attack.fire"));
        return Arrays.stream(durations(character, sheet)).limit(fire).sum();
    }

    // "back_walk_left" → walk 줄의 시간들
    private static int[] durations(String character, String sheet) {
        String name = sheet.substring(sheet.indexOf('_') + 1);
        if (name.startsWith("walk")) name = "walk";
        return Arrays.stream(motion(character).getProperty(name).split(",")).mapToInt(Integer::parseInt).toArray();
    }

    private static Properties motion(String character) {
        return MOTIONS.computeIfAbsent(character, c -> {
            Properties p = new Properties();
            try (FileReader in = new FileReader("assets/characters/" + c + "/motion/motion.properties", StandardCharsets.UTF_8)) {
                p.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("동작 시간 파일이 없음: " + c, e);
            }
            return p;
        });
    }
}
