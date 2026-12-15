package pixelarena.client.asset;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

// 캐릭터 그림 한 벌: assets/characters/<id>/
// - motion/<facing>_<motion>.png: 동작 한 줄(64칸 이음), facing = back(나) / front(상대)
// - motion/hit/<같은 이름>.png: 피격 때 겹치는 붉은 실루엣(구운 그림)
// - motion/motion.json: durations_ms, fire_frame
// - fx/<name>.png: 이펙트 한 줄(64칸)
// - 없으면 기본 시간 · null(안 그림)
public final class Sprites {
    public static final int CELL = 64;
    public static final int FOOT_Y = 60; // 칸 안 발바닥 y

    // JSON 없을 때 기본 프레임 시간
    private static final Map<String, Integer> DEFAULT_MS = Map.of(
            "idle", 180, "walk_left", 120, "walk_right", 120, "attack", 80, "hit", 90, "down", 100);

    // 발사 프레임, 없으면 -1
    private record Anim(BufferedImage[] frames, int[] durations, int fireFrame) {
        int total() {
            int t = 0;
            for (int d : durations) {
                t += d;
            }
            return t;
        }
    }

    // 정면 그림을 좌우 반전하는 캐릭터(시트 정면의 무기 손이 반대)
    // - 반전하면 왼쪽/오른쪽 걷기도 바뀜
    private static final Set<String> MIRROR_FRONT = Set.of("nova", "persephone", "ryuheon");

    private final File dir;
    private final boolean mirrorFront;
    private final Map<String, Anim> anims = new HashMap<>();
    private final Map<String, Optional<BufferedImage[]>> fx = new HashMap<>();
    private final Map<BufferedImage, BufferedImage> hit = new IdentityHashMap<>(); // 동작 칸 → 붉은 실루엣

    private Sprites(File dir) {
        this.dir = dir;
        this.mirrorFront = MIRROR_FRONT.contains(dir.getName());
    }

    // artDir 예: characters/nova, 동작 그림 없으면 null
    static Sprites load(File assetDir, String artDir) {
        File dir = new File(assetDir, artDir);
        File json = new File(dir, "motion/motion.json");
        String text = "";
        try {
            text = json.isFile() ? Files.readString(json.toPath(), StandardCharsets.UTF_8) : "";
        } catch (IOException e) {
            // 못 읽으면 기본 프레임 시간
        }
        Sprites s = new Sprites(dir);
        for (String facing : new String[]{"back", "front"}) {
            for (Map.Entry<String, Integer> e : DEFAULT_MS.entrySet()) {
                String name = facing + "_" + e.getKey();
                boolean flip = s.mirrorFront && facing.equals("front");
                String file = !flip ? name : name.replace("walk_left", "walk_@").replace("walk_right", "walk_left")
                        .replace("walk_@", "walk_right"); // 반전: 왼쪽 걷기 = 원래 오른쪽
                BufferedImage[] frames = frames(new File(dir, "motion/" + file + ".png"));
                if (frames == null) return null;
                BufferedImage[] red = frames(new File(dir, "motion/hit/" + file + ".png"));
                for (int i = 0; i < frames.length; i++) {
                    if (flip) frames[i] = flipped(frames[i]);
                    if (red != null && i < red.length) s.hit.put(frames[i], flip ? flipped(red[i]) : red[i]);
                }
                int[] durations = durations(text, file, frames.length);
                if (durations == null) {
                    durations = new int[frames.length];
                    Arrays.fill(durations, e.getValue());
                }
                s.anims.put(name, new Anim(frames, durations, fireFrame(text, file)));
            }
        }
        return s;
    }

    // 정면 반전 여부(겹치는 그림도 같이 반전)
    public boolean mirrorFront() {
        return mirrorFront;
    }

    public static BufferedImage flipped(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < src.getHeight(); y++) {
            for (int x = 0; x < src.getWidth(); x++) {
                out.setRGB(src.getWidth() - 1 - x, y, src.getRGB(x, y));
            }
        }
        return out;
    }

    // 64칸 한 줄 → 프레임 배열, 없으면 null
    private static BufferedImage[] frames(File png) {
        try {
            BufferedImage strip = png.isFile() ? ImageIO.read(png) : null;
            return strip == null ? null : cells(strip, CELL);
        } catch (IOException e) {
            return null;
        }
    }

    // 한 줄을 size 칸으로 나눔
    public static BufferedImage[] cells(BufferedImage strip, int size) {
        int n = Math.max(1, strip.getWidth() / size);
        BufferedImage[] out = new BufferedImage[n];
        for (int i = 0; i < n; i++) {
            out[i] = strip.getSubimage(i * size, 0, Math.min(size, strip.getWidth()),
                    Math.min(size, strip.getHeight())); // 한 칸보다 좁은 그림(빔 몸통)도
        }
        return out;
    }

    // 동작의 durations_ms, 프레임 수 안 맞으면 null
    private static int[] durations(String json, String name, int count) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\\{[^{}]*?\"durations_ms\"\\s*:\\s*\\[([^\\]]*)\\]")
                .matcher(json);
        if (!m.find()) return null;
        String[] parts = m.group(1).split(",");
        if (parts.length != count) return null;
        int[] out = new int[count];
        for (int i = 0; i < count; i++) {
            out[i] = Integer.parseInt(parts[i].trim());
        }
        return out;
    }

    private static int fireFrame(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\\{[^{}]*\"fire_frame\"\\s*:\\s*(\\d+)").matcher(json);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    // 발사 프레임 시작까지 시간(ms), 없으면 0
    public int fireLeadMs(String name) {
        Anim a = anims.get(name);
        int t = 0;
        for (int i = 0; i < a.fireFrame(); i++) {
            t += a.durations()[i];
        }
        return t;
    }

    public int length(String name) {
        return anims.get(name).total();
    }

    // elapsedMs 시점 프레임, loop 아니면 마지막에서 멈춤
    public BufferedImage frame(String name, long elapsedMs, boolean loop) {
        Anim a = anims.get(name);
        long t = loop ? Math.floorMod(elapsedMs, a.total()) : Math.min(elapsedMs, a.total() - 1);
        int i = 0;
        while (i < a.durations().length - 1 && t >= a.durations()[i]) {
            t -= a.durations()[i];
            i++;
        }
        return a.frames()[i];
    }

    // 동작 칸의 피격 실루엣, 없으면 null
    public BufferedImage hit(BufferedImage frame) {
        return hit.get(frame);
    }

    // fx 의 i번째 프레임(넘치면 마지막), 없으면 null
    public BufferedImage fx(String name, int i) {
        BufferedImage[] f = fx.computeIfAbsent(name, n -> Optional.ofNullable(frames(new File(dir, "fx/" + n + ".png"))))
                .orElse(null);
        return f == null ? null : f[Math.max(0, Math.min(f.length - 1, i))];
    }

    public BufferedImage fx(String name) {
        return fx(name, 0);
    }

    // 얼굴: 정면 대기 그림 머리를 지름 d 원 안에
    public void drawFace(Graphics2D g, double x, double y, double d) {
        Graphics2D c = (Graphics2D) g.create();
        c.clip(new Ellipse2D.Double(x, y, d, d));
        c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        double s = d * CELL / 35.0; // 위쪽 가운데 35×35(머리)
        c.drawImage(frame("front_idle", 0, true), (int) Math.round(x + d / 2 - s / 2), (int) Math.round(y - s * 6.5 / CELL),
                (int) Math.round(s), (int) Math.round(s), null);
        c.dispose();
    }
}
