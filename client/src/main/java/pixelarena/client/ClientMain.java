package pixelarena.client;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import pixelarena.client.render.Assets;
import pixelarena.client.ui.AppFrame;
import pixelarena.shared.data.GameData;

/**
 * 클라이언트 진입점. 실행 시 모드 선택 화면만 띄우며, 어떤 서버에도 자동 접속하지 않는다.
 *
 * <pre>./gradlew :client:run</pre>
 */
public final class ClientMain {
    private ClientMain() {
    }

    public static void main(String[] args) {
        GameData data = GameData.loadDefault();
        Assets assets = Assets.fromSystemProperty();
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {
                // 기본 LAF 사용
            }
            new AppFrame(data, assets).setVisible(true);
        });
    }
}
