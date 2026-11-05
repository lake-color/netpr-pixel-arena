package pixelarena.client.render;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.imageio.ImageIO;

/**
 * 프로젝트 에셋 로더. 기본 위치는 작업 디렉터리의 {@code assets/}이며,
 * 시스템 속성 {@code pixelarena.assets}로 바꿀 수 있다.
 *
 * <p>파일이 없으면 empty를 돌려주고, 호출자는 임시 도형으로 그린다(명세 5.1).
 * 경로 규칙은 데이터 파일의 image 항목을 그대로 쓰므로, 같은 경로에 이미지를 넣으면 바로 교체된다.
 */
public final class Assets {
    private static final Logger LOG = Logger.getLogger(Assets.class.getName());

    private final Path root;
    private final Map<String, Optional<BufferedImage>> cache = new ConcurrentHashMap<>();

    public Assets(Path root) {
        this.root = root;
    }

    public static Assets fromSystemProperty() {
        return new Assets(Path.of(System.getProperty("pixelarena.assets", "assets")));
    }

    public Path root() {
        return root;
    }

    public Optional<BufferedImage> image(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return Optional.empty();
        }
        return cache.computeIfAbsent(relativePath, this::load);
    }

    /** 전장 스킨 이미지: assets/arenas/{skinId}.png */
    public Optional<BufferedImage> arenaSkin(String skinId) {
        return image("arenas/" + skinId + ".png");
    }

    private Optional<BufferedImage> load(String relativePath) {
        Path file = root.resolve(relativePath).normalize();
        if (!file.startsWith(root.normalize()) || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(ImageIO.read(file.toFile()));
        } catch (IOException e) {
            LOG.log(Level.WARNING, "에셋 로드 실패: " + file, e);
            return Optional.empty();
        }
    }
}
