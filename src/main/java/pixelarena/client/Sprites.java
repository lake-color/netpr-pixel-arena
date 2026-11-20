package pixelarena.client;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

// 캐릭터 시트 한 장(64칸, 12열). 모든 캐릭터가 같은 배치(ASSET_SPEC 4.2)라 동작 위치는 여기 고정하고,
// 프레임 시간만 같은 이름의 JSON(durations_ms)에서 읽는다. JSON이 없거나 못 읽으면 기본 시간.
final class Sprites {
    static final int CELL = 64;
    static final int FOOT_Y = 60; // 칸 안 발바닥 y

    // 뒷모습 기준 {행, 시작 열, 프레임 수, 기본 프레임 시간}. 정면은 행 + 3.
    private static final Map<String, int[]> LAYOUT = Map.of(
            "idle", new int[]{0, 0, 4, 180},
            "walk_left", new int[]{0, 4, 4, 120},
            "walk_right", new int[]{0, 8, 4, 120},
            "attack", new int[]{1, 0, 8, 80},
            "hit", new int[]{1, 8, 3, 90},
            "down", new int[]{2, 0, 4, 100});

    // fireFrame = 발사·던짐 순간 프레임(JSON events.fire_frame). 없으면 -1.
    private record Anim(int row, int col, int[] durations, int fireFrame) {
        int total() {
            int t = 0;
            for (int d : durations) {
                t += d;
            }
            return t;
        }
    }

    private final BufferedImage sheet;
    private final Map<String, Anim> anims = new HashMap<>();
    private final Map<Integer, BufferedImage> cells = new HashMap<>();

    private Sprites(BufferedImage sheet, String json) {
        this.sheet = sheet;
        for (Map.Entry<String, int[]> e : LAYOUT.entrySet()) {
            for (String facing : new String[]{"back", "front"}) {
                int[] l = e.getValue();
                String name = facing + "_" + e.getKey();
                int[] durations = durations(json, name, l[2]);
                if (durations == null) {
                    durations = new int[l[2]];
                    java.util.Arrays.fill(durations, l[3]);
                }
                anims.put(name, new Anim(l[0] + (facing.equals("front") ? 3 : 0), l[1], durations,
                        fireFrame(json, name)));
            }
        }
    }

    // imagePath: assets 기준 시트 경로(예: raw/nova/nova_64.png). 시트가 없으면 null.
    static Sprites load(File assetDir, String imagePath) {
        File png = new File(assetDir, imagePath);
        if (!png.isFile()) {
            return null;
        }
        try {
            BufferedImage sheet = ImageIO.read(png);
            if (sheet == null) {
                return null;
            }
            File json = new File(assetDir, imagePath.replaceAll("\\.png$", ".json"));
            String text = json.isFile() ? Files.readString(json.toPath(), StandardCharsets.UTF_8) : "";
            return new Sprites(sheet, text);
        } catch (IOException e) {
            return null;
        }
    }

    // "back_attack" 같은 동작의 durations_ms. 프레임 수가 맞지 않으면 null.
    private static int[] durations(String json, String name, int count) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\\{.*?\"durations_ms\"\\s*:\\s*\\[([^\\]]*)\\]",
                Pattern.DOTALL).matcher(json);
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
        Matcher m = Pattern.compile("\"" + name
                + "\"\\s*:\\s*\\{[^{}]*\"events\"\\s*:\\s*\\{[^{}]*\"fire_frame\"\\s*:\\s*(\\d+)").matcher(json);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    // 동작 시작부터 발사 프레임이 시작될 때까지 걸리는 시간(ms). 발사 프레임이 없으면 0.
    int fireLeadMs(String name) {
        Anim a = anims.get(name);
        int t = 0;
        for (int i = 0; i < a.fireFrame(); i++) {
            t += a.durations()[i];
        }
        return t;
    }

    // 동작 하나의 전체 길이(ms).
    int length(String name) {
        return anims.get(name).total();
    }

    // elapsedMs 시점의 프레임. loop가 아니면 마지막 프레임에서 멈춘다.
    BufferedImage frame(String name, long elapsedMs, boolean loop) {
        Anim a = anims.get(name);
        long t = loop ? Math.floorMod(elapsedMs, a.total()) : Math.min(elapsedMs, a.total() - 1);
        int i = 0;
        while (i < a.durations().length - 1 && t >= a.durations()[i]) {
            t -= a.durations()[i];
            i++;
        }
        return cell(a.col() + i, a.row());
    }

    // 0부터 센 열·행의 칸.
    BufferedImage cell(int col, int row) {
        return cells.computeIfAbsent(row * 100 + col, k -> sheet.getSubimage(col * CELL, row * CELL, CELL, CELL));
    }

    // 명세 표기(1부터 센 N열 M행)의 칸.
    BufferedImage spec(int col, int row) {
        return cell(col - 1, row - 1);
    }
}
