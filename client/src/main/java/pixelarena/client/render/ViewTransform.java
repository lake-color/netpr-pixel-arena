package pixelarena.client.render;

import java.awt.geom.Point2D;
import pixelarena.shared.model.Side;

/**
 * 서버 월드 좌표 → 플레이어 시점 좌표 변환(명세 5.2).
 *
 * <p>SOUTH 플레이어는 월드를 그대로, NORTH 플레이어는 180도 회전해서 본다.
 * 그래서 두 플레이어 모두 <b>자기 시작 진영이 화면 아래쪽</b>에 보인다.
 *
 * <p>이 변환은 그리기에만 쓴다. 서버 좌표 자체는 절대 바꾸지 않으며,
 * 입력 방향의 화면→월드 변환은 서버가 담당한다(중복 반전 방지).
 * 결과는 0..fieldWidth / 0..fieldHeight 범위의 "시점 월드 좌표"이고, 픽셀 배율은 호출자가 곱한다.
 */
public final class ViewTransform {
    private final Side viewer;
    private final double fieldWidth;
    private final double fieldHeight;

    public ViewTransform(Side viewer, double fieldWidth, double fieldHeight) {
        this.viewer = viewer;
        this.fieldWidth = fieldWidth;
        this.fieldHeight = fieldHeight;
    }

    public Side viewer() {
        return viewer;
    }

    private boolean rotated() {
        return viewer == Side.NORTH;
    }

    public double viewX(double worldX) {
        return rotated() ? fieldWidth - worldX : worldX;
    }

    public double viewY(double worldY) {
        return rotated() ? fieldHeight - worldY : worldY;
    }

    public Point2D.Double toView(double worldX, double worldY) {
        return new Point2D.Double(viewX(worldX), viewY(worldY));
    }

    /** 방향 벡터(속도·바라보는 방향)는 평행이동 없이 회전만 적용한다. */
    public Point2D.Double directionToView(double dx, double dy) {
        return rotated() ? new Point2D.Double(-dx, -dy) : new Point2D.Double(dx, dy);
    }

    /** 180도 회전은 자기 자신이 역변환이다. */
    public Point2D.Double toWorld(double viewX, double viewY) {
        return toView(viewX, viewY);
    }
}
