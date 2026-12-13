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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

// 캐릭터 그림 한 벌: assets/characters/<id>/ (tools/export_character_art.py 로 내보낸 것)
// - motion/<facing>_<motion>.png : 동작 한 줄(64칸 프레임을 가로로 이음), facing = back(나) / front(상대)
// - motion/motion.json           : 동작별 durations_ms, fire_frame
// - fx/<name>.png                : 기술 이펙트 한 줄(64칸)
// - 파일이 없거나 못 읽으면 기본 시간 · null(호출자는 그리지 않는다)
public final class Sprites {
    public static final int CELL = 64;
    public static final int FOOT_Y = 60; // 칸 안 발바닥 y

    // 동작 이름 → 기본 프레임 시간(JSON이 없을 때).
    private static final Map<String, Integer> DEFAULT_MS = Map.of(
            "idle", 180, "walk_left", 120, "walk_right", 120, "attack", 80, "hit", 90, "down", 100);

    // fireFrame = 발사·던짐 순간 프레임(JSON fire_frame). 없으면 -1.
    private record Anim(BufferedImage[] frames, int[] durations, int fireFrame) {
        int total() {
            int t = 0;
            for (int d : durations) {
                t += d;
            }
            return t;
        }
    }

    // 정면 그림을 좌우 반전해서 쓰는 캐릭터(폴더 이름). 시트의 정면이 뒷모습과 무기 든 손이 반대라
    // 그대로 쓰면 상대 화면에서는 공격이 반대쪽 손에서 나가 보인다. 반전하면 걷기 왼쪽/오른쪽도 서로 바뀐다.
    private static final Set<String> MIRROR_FRONT = Set.of("nova", "persephone", "ryuheon");

    private final File dir;
    private final boolean mirrorFront;
    private final Map<String, Anim> anims = new HashMap<>();
    private final Map<String, Optional<BufferedImage[]>> fx = new HashMap<>();

    private Sprites(File dir) {
        this.dir = dir;
        this.mirrorFront = MIRROR_FRONT.contains(dir.getName());
    }

    // artDir: assets 기준 캐릭터 폴더(예: characters/nova). 동작 그림이 하나도 없으면 null.
    static Sprites load(File assetDir, String artDir) {
        File dir = new File(assetDir, artDir);
        File json = new File(dir, "motion/motion.json");
        String text = "";
        try {
            text = json.isFile() ? Files.readString(json.toPath(), StandardCharsets.UTF_8) : "";
        } catch (IOException e) {
            // 시간 정보가 없으면 기본 시간
        }
        Sprites s = new Sprites(dir);
        for (String facing : new String[]{"back", "front"}) {
            for (Map.Entry<String, Integer> e : DEFAULT_MS.entrySet()) {
                String name = facing + "_" + e.getKey();
                boolean flip = s.mirrorFront && facing.equals("front");
                String file = !flip ? name : name.replace("walk_left", "walk_@").replace("walk_right", "walk_left")
                        .replace("walk_@", "walk_right"); // 반전하면 왼쪽으로 걷는 그림 = 원래 오른쪽 그림
                BufferedImage[] frames = frames(new File(dir, "motion/" + file + ".png"));
                if (frames == null) {
                    return null;
                }
                if (flip) {
                    for (int i = 0; i < frames.length; i++) {
                        frames[i] = flipped(frames[i]);
                    }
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

    // 정면 그림을 좌우 반전해서 쓰는가(정면 그림에 겹쳐 그리는 그림도 같이 반전해야 한다).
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

    // 가로로 이어 붙인 64칸 한 줄 → 프레임 배열. 없으면 null.
    private static BufferedImage[] frames(File png) {
        try {
            BufferedImage strip = png.isFile() ? ImageIO.read(png) : null;
            return strip == null ? null : cells(strip, CELL);
        } catch (IOException e) {
            return null;
        }
    }

    // 가로로 이어 붙인 한 줄을 너비 size 칸들로 나눈다(칸 높이는 size 까지).
    public static BufferedImage[] cells(BufferedImage strip, int size) {
        int n = Math.max(1, strip.getWidth() / size);
        BufferedImage[] out = new BufferedImage[n];
        for (int i = 0; i < n; i++) {
            out[i] = strip.getSubimage(i * size, 0, size, Math.min(size, strip.getHeight()));
        }
        return out;
    }

    // "back_attack" 같은 동작의 durations_ms. 프레임 수가 맞지 않으면 null.
    private static int[] durations(String json, String name, int count) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\\{[^{}]*?\"durations_ms\"\\s*:\\s*\\[([^\\]]*)\\]")
                .matcher(json);
        if (!m.find()) {
            return null;
        }
        String[] parts = m.group(1).split(",");
        if (parts.length != count) {
            return null;
        }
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

    // 동작 시작부터 발사 프레임이 시작될 때까지 걸리는 시간(ms). 발사 프레임이 없으면 0.
    public int fireLeadMs(String name) {
        Anim a = anims.get(name);
        int t = 0;
        for (int i = 0; i < a.fireFrame(); i++) {
            t += a.durations()[i];
        }
        return t;
    }

    // 동작 하나의 전체 길이(ms).
    public int length(String name) {
        return anims.get(name).total();
    }

    // elapsedMs 시점의 프레임. loop가 아니면 마지막 프레임에서 멈춘다.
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

    // 이펙트 fx/<name>.png 의 i번째 프레임(0부터, 넘치면 마지막). 파일이 없으면 null.
    public BufferedImage fx(String name, int i) {
        BufferedImage[] f = fx.computeIfAbsent(name, n -> Optional.ofNullable(frames(new File(dir, "fx/" + n + ".png"))))
                .orElse(null);
        return f == null ? null : f[Math.max(0, Math.min(f.length - 1, i))];
    }

    public BufferedImage fx(String name) {
        return fx(name, 0);
    }

    // 얼굴 아이콘: 정면 대기 그림의 머리 부분을 (x, y) 지름 d 원 안에 그린다.
    public void drawFace(Graphics2D g, double x, double y, double d) {
        Graphics2D c = (Graphics2D) g.create();
        c.clip(new Ellipse2D.Double(x, y, d, d));
        c.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        double s = d * CELL / 35.0; // 64칸 위쪽 가운데 35×35(머리)가 원을 채우게
        c.drawImage(frame("front_idle", 0, true), (int) Math.round(x + d / 2 - s / 2), (int) Math.round(y - s * 6.5 / CELL),
                (int) Math.round(s), (int) Math.round(s), null);
        c.dispose();
    }
}
