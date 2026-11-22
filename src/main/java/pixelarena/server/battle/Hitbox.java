package pixelarena.server.battle;

import pixelarena.common.Game;

// 공격 범위와 몸통 사각형(Game.BODY_HALF_W/H)의 충돌 계산. 쓰러진 대상(체력 0)은 맞지 않는다.
public final class Hitbox {
    private Hitbox() {
    }

    // 원과 몸통 사각형이 겹치는가: 사각형에서 원 중심까지 가장 가까운 거리 ≤ 반지름.
    public static boolean circle(double x, double y, double radius, GameCharacter target) {
        if (target.hp() <= 0) {
            return false;
        }
        double dx = x - clamp(x, target.x() - Game.BODY_HALF_W, target.x() + Game.BODY_HALF_W);
        double dy = y - clamp(y, target.y() - Game.BODY_HALF_H, target.y() + Game.BODY_HALF_H);
        return dx * dx + dy * dy <= radius * radius;
    }

    // 폭 width 의 띠(중심선 (x1, y1) → (x2, y2))와 몸통 사각형이 겹치는가. 선이 전장 좌우 끝까지라 무한 직선으로 본다.
    public static boolean line(double x1, double y1, double x2, double y2, double width, GameCharacter target) {
        if (target.hp() <= 0) {
            return false;
        }
        double len = Math.hypot(x2 - x1, y2 - y1);
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                double cx = target.x() + sx * Game.BODY_HALF_W;
                double cy = target.y() + sy * Game.BODY_HALF_H;
                double d = ((x2 - x1) * (cy - y1) - (y2 - y1) * (cx - x1)) / len; // 선까지 부호 있는 거리
                min = Math.min(min, d);
                max = Math.max(max, d);
            }
        }
        return (min <= 0 && max >= 0) || Math.min(Math.abs(min), Math.abs(max)) <= width / 2;
    }

    // 세로 기둥(가운데 x, 폭 width, 세로 top ~ bottom)과 몸통 사각형이 겹치는가.
    public static boolean column(double x, double width, double top, double bottom, GameCharacter target) {
        return target.hp() > 0 && Math.abs(target.x() - x) <= width / 2 + Game.BODY_HALF_W
                && target.y() + Game.BODY_HALF_H >= top && target.y() - Game.BODY_HALF_H <= bottom;
    }

    // 가로 띠(세로 top ~ bottom, 전장 좌우 끝까지)와 몸통 사각형이 겹치는가.
    public static boolean band(double top, double bottom, GameCharacter target) {
        return target.hp() > 0 && target.y() + Game.BODY_HALF_H >= top && target.y() - Game.BODY_HALF_H <= bottom;
    }

    public static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
