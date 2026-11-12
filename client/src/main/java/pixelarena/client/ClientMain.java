package pixelarena.client;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import pixelarena.client.render.Assets;
import pixelarena.client.ui.AppFrame;
import pixelarena.shared.data.GameData;

/**
 * 프로그램 진입점. 메인 메뉴를 띄우며, 내장 서버는 '게임 시작'을 누를 때 자동으로 실행된다.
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
