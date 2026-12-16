package arena.server.battle;

import arena.common.Game;

// 판정 모양 세 가지: 원, 사각형, 굵은 선분. 상대 몸통 사각형 (중심 ± BODY_HALF)과 겹치면 true
// - 쓰러진 대상은 안 맞음
public final class Hitbox {
    private Hitbox() {
    }

    // 원
    public static boolean circle(double cx, double cy, double r, Fighter f) {
        if (f.hp() <= 0) return false;
        double dx = cx - clamp(cx, f.x() - Game.BODY_HALF_W, f.x() + Game.BODY_HALF_W);
        double dy = cy - clamp(cy, f.y() - Game.BODY_HALF_H, f.y() + Game.BODY_HALF_H);
        return dx * dx + dy * dy <= r * r;
    }

    // 두 점을 모서리로 하는 사각형
    public static boolean rect(double x1, double y1, double x2, double y2, Fighter f) {
        if (f.hp() <= 0) return false;
        boolean overX = Math.max(x1, x2) >= f.x() - Game.BODY_HALF_W && Math.min(x1, x2) <= f.x() + Game.BODY_HALF_W;
        boolean overY = Math.max(y1, y2) >= f.y() - Game.BODY_HALF_H && Math.min(y1, y2) <= f.y() + Game.BODY_HALF_H;
        return overX && overY;
    }

    // (x1, y1) → (x2, y2) 폭 width 띠: 선을 따라 2px 마다 원으로 검사
    public static boolean line(double x1, double y1, double x2, double y2, double width, Fighter f) {
        int steps = Math.max(1, (int) (Math.hypot(x2 - x1, y2 - y1) / 2));
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            if (circle(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, width / 2, f)) return true;
        }
        return false;
    }

    // v 를 min~max 안으로 자름 (원 판정에서 몸통 사각형의 가장 가까운 점 구할 때 등)
    public static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
