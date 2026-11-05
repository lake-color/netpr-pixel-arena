package pixelarena.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Point2D;
import org.junit.jupiter.api.Test;
import pixelarena.shared.model.Side;
import pixelarena.shared.rules.GameRules;

class ViewTransformTest {
    private static final double W = GameRules.FIELD_WIDTH;
    private static final double H = GameRules.FIELD_HEIGHT;

    private static final Point2D.Double SOUTH_SPAWN = new Point2D.Double(W / 2, H - GameRules.SPAWN_MARGIN);
    private static final Point2D.Double NORTH_SPAWN = new Point2D.Double(W / 2, GameRules.SPAWN_MARGIN);

    @Test
    void bothPlayersSeeOwnSpawnAtBottomAndEnemyAtTop() {
        ViewTransform southView = new ViewTransform(Side.SOUTH, W, H);
        ViewTransform northView = new ViewTransform(Side.NORTH, W, H);

        assertTrue(southView.viewY(SOUTH_SPAWN.y) > H / 2, "SOUTH: 나는 아래");
        assertTrue(southView.viewY(NORTH_SPAWN.y) < H / 2, "SOUTH: 상대는 위");
        assertTrue(northView.viewY(NORTH_SPAWN.y) > H / 2, "NORTH: 나는 아래");
        assertTrue(northView.viewY(SOUTH_SPAWN.y) < H / 2, "NORTH: 상대는 위");
    }

    @Test
    void bothViewsAreSymmetric() {
        // 두 시점은 동등해야 한다: 각자 자기 위치를 같은 화면 좌표에서 본다.
        ViewTransform southView = new ViewTransform(Side.SOUTH, W, H);
        ViewTransform northView = new ViewTransform(Side.NORTH, W, H);
        assertEquals(southView.toView(SOUTH_SPAWN.x, SOUTH_SPAWN.y), northView.toView(NORTH_SPAWN.x, NORTH_SPAWN.y));
    }

    @Test
    void northViewIs180DegreeRotation() {
        ViewTransform v = new ViewTransform(Side.NORTH, W, H);
        assertEquals(new Point2D.Double(W - 10, H - 20), v.toView(10, 20));
        assertEquals(new Point2D.Double(-3, 4), v.directionToView(3, -4));
    }

    @Test
    void southViewIsIdentity() {
        ViewTransform v = new ViewTransform(Side.SOUTH, W, H);
        assertEquals(new Point2D.Double(10, 20), v.toView(10, 20));
        assertEquals(new Point2D.Double(3, -4), v.directionToView(3, -4));
    }

    @Test
    void toWorldInvertsToView() {
        for (Side side : Side.values()) {
            ViewTransform v = new ViewTransform(side, W, H);
            Point2D.Double view = v.toView(123, 456);
            assertEquals(new Point2D.Double(123, 456), v.toWorld(view.x, view.y));
        }
    }

    @Test
    void forwardProjectileMovesUpOnOwnersScreen() {
        // 서버에서 각 진영의 정면 방향(forwardY)으로 쏜 투사체는 쏜 사람 화면에서 항상 위로 간다.
        for (Side side : Side.values()) {
            ViewTransform v = new ViewTransform(side, W, H);
            assertTrue(v.directionToView(0, side.forwardY()).y < 0, side + " 정면은 화면 위쪽");
        }
    }
}
