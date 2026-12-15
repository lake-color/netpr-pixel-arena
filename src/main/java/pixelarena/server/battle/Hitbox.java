package pixelarena.server.battle;

import pixelarena.common.Game;

// 공격 범위 ↔ 몸통 사각형(BODY_HALF_W/H) 충돌
// - 쓰러진 대상은 안 맞음
public final class Hitbox {
    private Hitbox() {
    }

    // 원: 사각형에서 중심까지 최단 거리 ≤ 반지름
    public static boolean circle(double x, double y, double radius, GameCharacter target) {
        if (target.hp() <= 0) return false;
        double dx = x - clamp(x, target.x() - Game.BODY_HALF_W, target.x() + Game.BODY_HALF_W);
        double dy = y - clamp(y, target.y() - Game.BODY_HALF_H, target.y() + Game.BODY_HALF_H);
        return dx * dx + dy * dy <= radius * radius;
    }

    // 무한 직선 띠(폭 width)
    public static boolean line(double x1, double y1, double x2, double y2, double width, GameCharacter target) {
        if (target.hp() <= 0) return false;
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

    // 선분 띠(폭 width, 양 끝 잘림), 분리축 판정
    public static boolean segment(double x1, double y1, double x2, double y2, double width, GameCharacter target) {
        if (target.hp() <= 0) return false;
        double len = Math.hypot(x2 - x1, y2 - y1);
        if (len < 1e-9) return circle(x1, y1, width / 2, target);
        double ux = (x2 - x1) / len;
        double uy = (y2 - y1) / len;
        double h = width / 2;
        double[][] band = {{x1 - uy * h, y1 + ux * h}, {x1 + uy * h, y1 - ux * h},
                {x2 - uy * h, y2 + ux * h}, {x2 + uy * h, y2 - ux * h}};
        double l = target.x() - Game.BODY_HALF_W;
        double r = target.x() + Game.BODY_HALF_W;
        double t = target.y() - Game.BODY_HALF_H;
        double b = target.y() + Game.BODY_HALF_H;
        double[][] box = {{l, t}, {r, t}, {l, b}, {r, b}};
        double[][] axes = {{1, 0}, {0, 1}, {ux, uy}, {-uy, ux}};
        for (double[] a : axes) {
            if (!overlaps(band, box, a)) return false;
        }
        return true;
    }

    private static boolean overlaps(double[][] p, double[][] q, double[] axis) {
        double pMin = Double.MAX_VALUE;
        double pMax = -Double.MAX_VALUE;
        double qMin = Double.MAX_VALUE;
        double qMax = -Double.MAX_VALUE;
        for (double[] v : p) {
            double d = v[0] * axis[0] + v[1] * axis[1];
            pMin = Math.min(pMin, d);
            pMax = Math.max(pMax, d);
        }
        for (double[] v : q) {
            double d = v[0] * axis[0] + v[1] * axis[1];
            qMin = Math.min(qMin, d);
            qMax = Math.max(qMax, d);
        }
        return pMax >= qMin && qMax >= pMin;
    }

    // 세로 기둥(중심 x, 폭 width, top ~ bottom)
    public static boolean column(double x, double width, double top, double bottom, GameCharacter target) {
        return target.hp() > 0 && Math.abs(target.x() - x) <= width / 2 + Game.BODY_HALF_W
                && target.y() + Game.BODY_HALF_H >= top && target.y() - Game.BODY_HALF_H <= bottom;
    }

    // 가로 띠(top ~ bottom, 좌우 끝까지)
    public static boolean band(double top, double bottom, GameCharacter target) {
        return target.hp() > 0 && target.y() + Game.BODY_HALF_H >= top && target.y() - Game.BODY_HALF_H <= bottom;
    }

    public static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
