package pixelarena.client.asset;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import pixelarena.client.ui.Ui;
import pixelarena.common.GameData;

// assets/ 폴더의 그림과 데이터에 적힌 색
// - 그림·캐릭터 그림(Sprites)을 읽어 캐시한다
// - 없는 파일도 캐시 → 매 프레임 디스크를 다시 보지 않는다
public final class Assets {
    private final GameData data;
    private final File dir;
    private final Map<String, Optional<BufferedImage>> images = new HashMap<>();
    private final Map<String, Optional<Sprites>> sprites = new HashMap<>();

    public Assets(GameData data, File dir) {
        this.data = data;
        this.dir = dir;
    }

    // assets 기준 경로의 그림. 없으면 null. 화면 스레드 전용(캐시).
    public BufferedImage image(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        return images.computeIfAbsent(path, p -> Optional.ofNullable(readImage(p))).orElse(null);
    }

    // 캐시 없이 파일만 읽는다(백그라운드 스레드용: image()의 캐시는 화면 스레드 전용). 없거나 못 읽으면 null.
    public BufferedImage readImage(String path) {
        File f = new File(dir, path);
        try {
            return f.isFile() ? ImageIO.read(f) : null;
        } catch (IOException e) {
            return null;
        }
    }

    // 캐릭터 그림(<캐릭터 그림 폴더>의 동작·이펙트). 그림 폴더가 없으면 null.
    public Sprites sprites(String characterId) {
        return sprites.computeIfAbsent(characterId,
                id -> Optional.ofNullable(Sprites.load(dir, data.character(id).art()))).orElse(null);
    }

    // 데이터(common data/*.properties)에 적힌 색. id 는 데이터에 있는 캐릭터만 온다(서버가 검증).
    public Color characterColor(String id) {
        return new Color(data.character(id).color());
    }

    public Color cutinColor(String id) {
        return new Color(data.character(id).cutinColor());
    }

    public Color cardColor(String id) {
        GameData.Card c = data.card(id);
        return c == null ? Ui.MUTED : new Color(c.color());
    }
}
