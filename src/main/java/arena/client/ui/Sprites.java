package arena.client.ui;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 가로로 이어 붙인 그림 줄 자르기 + 캐릭터 동작(motion/<면>_<동작>.png, motion.json)
// - 캐릭터 칸 64, 발바닥 y 60
// - nova·persephone·ryuheon 은 정면 그림을 좌우 반전(무기 손), 그러면 왼쪽·오른쪽 걷기도 바뀜
// - 피격 붉은 실루엣 = motion/hit/<같은 이름>.png(구운 그림)
public final class Sprites {
    public static final int CELL = 64;
    public static final int FOOT_Y = 60;
    private static final Set<String> MIRROR_FRONT = Set.of("nova", "persephone", "ryuheon");
    private static final Map<String, Integer> DEFAULT_MS = Map.of(
            "idle", 180, "walk_left", 120, "walk_right", 120, "attack", 80, "hit", 90, "down", 100);
    private static final Map<String, BufferedImage[]> CELLS = new HashMap<>();
    private static final Map<String, String> JSON = new HashMap<>();
    private static final Map<BufferedImage, BufferedImage> FLIPPED = new HashMap<>();

    private Sprites() {
    }

    // 줄을 size 칸으로 나눔(size 0 = 높이), 없으면 빈 배열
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

    // i 번째 칸(넘치면 끝 칸), 없으면 null
    public static BufferedImage cell(String path, int size, int i) {
        BufferedImage[] f = cells(path, size);
        return f.length == 0 ? null : f[Math.max(0, Math.min(f.length - 1, i))];
    }

    public static BufferedImage flipped(BufferedImage src) {
        return FLIPPED.computeIfAbsent(src, s -> {
            BufferedImage out = new BufferedImage(s.getWidth(), s.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < s.getHeight(); y++) {
                for (int x = 0; x < s.getWidth(); x++) out.setRGB(s.getWidth() - 1 - x, y, s.getRGB(x, y));
            }
            return out;
        });
    }

    private static boolean mirrored(String character, String sheet) {
        return sheet.startsWith("front_") && MIRROR_FRONT.contains(character);
    }

    // 반전된 정면이면 왼쪽 걷기 = 원래 오른쪽 그림
    private static String file(String character, String sheet) {
        if (!mirrored(character, sheet)) return sheet;
        if (sheet.endsWith("walk_left")) return sheet.replace("walk_left", "walk_right");
        if (sheet.endsWith("walk_right")) return sheet.replace("walk_right", "walk_left");
        return sheet;
    }

    // ===== 동작 =====

    // ms 지난 칸 그림(loop 아니면 끝 칸에 멈춤), red = 피격 실루엣
    public static BufferedImage frame(String character, String sheet, long ms, boolean loop, boolean red) {
        String dir = "characters/" + character + "/motion/" + (red ? "hit/" : "");
        BufferedImage img = cell(dir + file(character, sheet) + ".png", CELL, frameIndex(character, sheet, ms, loop));
        return img != null && mirrored(character, sheet) ? flipped(img) : img;
    }

    // ms 지난 때 몇 번째 칸인지(칸마다 머무는 시간이 다름)
    private static int frameIndex(String character, String sheet, long ms, boolean loop) {
        int[] d = durations(character, sheet);
        long t = loop ? Math.floorMod(ms, totalMs(d)) : Math.min(ms, totalMs(d) - 1);
        int i = 0;
        while (i < d.length - 1 && t >= d[i]) { // 이 칸 시간을 넘겼으면 다음 칸
            t -= d[i];
            i++;
        }
        return i;
    }

    // 동작 한 번 길이(ms)
    public static int length(String character, String sheet) {
        return totalMs(durations(character, sheet));
    }

    private static int totalMs(int[] d) {
        int t = 0;
        for (int v : d) t += v;
        return Math.max(1, t);
    }

    // 발사 프레임 시작까지 ms(노바 조준선 맞추기)
    public static int fireLeadMs(String character, String sheet) {
        Matcher m = Pattern.compile("\"" + file(character, sheet) + "\"\\s*:\\s*\\{[^{}]*\"fire_frame\"\\s*:\\s*(\\d+)")
                .matcher(json(character));
        if (!m.find()) return 0;
        int fireFrame = Integer.parseInt(m.group(1));
        int[] d = durations(character, sheet);
        int t = 0;
        for (int i = 0; i < fireFrame && i < d.length; i++) t += d[i];
        return t;
    }

    // motion.json 의 durations_ms, 없거나 칸 수가 다르면 기본 시간
    private static int[] durations(String character, String sheet) {
        String name = file(character, sheet);
        int count = cells("characters/" + character + "/motion/" + name + ".png", CELL).length;
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\\{[^{}]*?\"durations_ms\"\\s*:\\s*\\[([^\\]]*)\\]")
                .matcher(json(character));
        if (m.find()) {
            String[] parts = m.group(1).split(",");
            if (parts.length == count) {
                int[] out = new int[count];
                for (int i = 0; i < count; i++) out[i] = Integer.parseInt(parts[i].strip());
                return out;
            }
        }
        int[] out = new int[Math.max(1, count)];
        Arrays.fill(out, DEFAULT_MS.getOrDefault(sheet.substring(sheet.indexOf('_') + 1), 150));
        return out;
    }

    private static String json(String character) {
        return JSON.computeIfAbsent(character, c -> {
            try {
                return Files.readString(Path.of("assets/characters", c, "motion/motion.json"));
            } catch (IOException e) {
                return "";
            }
        });
    }
}
