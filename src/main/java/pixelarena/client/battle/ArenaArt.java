package pixelarena.client.battle;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Random;

// 임시 전장 배경(코드로 찍는 도트 아트). assets/arenas/default.png 가 생기면 그 이미지를 대신 쓴다.
// 한 번만 그려서 캐시한다. 좌표는 캔버스 게임 px(벽 포함), 바닥 = (fx, fy, fw, fh).
final class ArenaArt {
    private ArenaArt() {
    }

    // 팔레트: 밤의 폐허 신전(보라 돌 + 이끼 + 화로 불빛)
    private static final Color OUTLINE = new Color(16, 14, 22);
    private static final Color GROUND = new Color(30, 32, 40);
    private static final Color MOSS_DARK = new Color(38, 62, 52);
    private static final Color MOSS = new Color(56, 94, 70);
    private static final Color MOSS_LIGHT = new Color(86, 132, 88);
    private static final Color ROCK = new Color(62, 60, 74);
    private static final Color STONE_TOP = new Color(96, 88, 116);
    private static final Color STONE_TOP_LIGHT = new Color(124, 116, 148);
    private static final Color STONE_FACE = new Color(64, 58, 82);
    private static final Color STONE_FACE_DARK = new Color(48, 43, 62);
    private static final Color MORTAR = new Color(40, 36, 52);
    private static final Color CRYSTAL = new Color(176, 140, 255);
    private static final Color CRYSTAL_LIGHT = new Color(232, 214, 255);
    private static final Color CRYSTAL_DARK = new Color(108, 72, 196);
    private static final Color FLAME_OUT = new Color(232, 96, 40);
    private static final Color FLAME_MID = new Color(255, 170, 60);
    private static final Color FLAME_IN = new Color(255, 236, 150);
    private static final Color METAL = new Color(44, 40, 48);
    private static final Color METAL_LIGHT = new Color(84, 76, 88);

    private static final int RIM = 16;  // 바닥을 두르는 벽 윗면 두께
    private static final int FACE = 8;  // 위쪽 벽의 앞면(아래를 향한 면) 높이

    static BufferedImage render(int w, int h, int fx, int fy, int fw, int fh) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        Random rnd = new Random(7); // 고정 시드: 매번 같은 그림
        ground(g, rnd, w, h, fx, fy, fw, fh);
        walls(g, fx, fy, fw, fh);
        floor(g, rnd, fx, fy, fw, fh);
        wallFace(g, fx, fy, fw, fh);
        divider(g, fx, fy, fw, fh);
        int l = fx - RIM / 2;
        int r = fx + fw + RIM / 2;
        int t = fy - RIM / 2;
        int b = fy + fh + RIM / 2;
        int m = fy + fh / 2;
        // 화로: 각 진영 좌우 벽 가운데쯤
        for (int y : new int[]{fy + fh / 4, fy + fh * 3 / 4}) {
            brazier(g, l, y, fx);
            brazier(g, r, y, fx);
        }
        // 기둥 + 수정: 네 모서리, 좌우 중앙
        for (int[] c : new int[][]{{l, t}, {r, t}, {l, m}, {r, m}, {l, b}, {r, b}}) {
            pillar(g, c[0], c[1]);
        }
        g.dispose();
        return img;
    }

    // ===== 바깥 땅: 얼룩 + 이끼 + 돌 + 가장자리 어둡게 =====
    private static void ground(Graphics2D g, Random rnd, int w, int h, int fx, int fy, int fw, int fh) {
        g.setColor(GROUND);
        g.fillRect(0, 0, w, h);
        for (int y = 0; y < h; y += 4) {
            for (int x = 0; x < w; x += 4) {
                int v = rnd.nextInt(5) - 2;
                g.setColor(shade(GROUND, v * 3));
                g.fillRect(x, y, 4, 4);
            }
        }
        // 이끼 덩어리
        for (int i = 0; i < 70; i++) {
            int x = rnd.nextInt(w);
            int y = rnd.nextInt(h);
            if (nearFloor(x, y, fx, fy, fw, fh, RIM + 6)) {
                continue;
            }
            int s = 3 + rnd.nextInt(5);
            g.setColor(MOSS_DARK);
            g.fillRect(x - s, y - s / 2, s * 2, s);
            g.setColor(MOSS);
            g.fillRect(x - s + 2, y - s / 2 + 1, s * 2 - 4, Math.max(1, s - 2));
        }
        // 풀 포기
        for (int i = 0; i < 90; i++) {
            int x = rnd.nextInt(w);
            int y = rnd.nextInt(h);
            if (nearFloor(x, y, fx, fy, fw, fh, RIM + 3)) {
                continue;
            }
            g.setColor(MOSS);
            g.fillRect(x, y, 1, 3);
            g.fillRect(x + 2, y + 1, 1, 2);
            g.setColor(MOSS_LIGHT);
            g.fillRect(x + 1, y - 1, 1, 4);
        }
        // 돌멩이
        for (int i = 0; i < 26; i++) {
            int x = rnd.nextInt(w);
            int y = rnd.nextInt(h);
            if (nearFloor(x, y, fx, fy, fw, fh, RIM + 6)) {
                continue;
            }
            int s = 2 + rnd.nextInt(3);
            g.setColor(OUTLINE);
            g.fillRect(x - 1, y - 1, s + 2, s + 1);
            g.setColor(ROCK);
            g.fillRect(x, y - 1, s, s);
            g.setColor(shade(ROCK, 24));
            g.fillRect(x, y - 1, s - 1, 1);
        }
        // 가장자리 비네트(계단식)
        for (int i = 0; i < 6; i++) {
            g.setColor(new Color(0, 0, 0, 34));
            g.fillRect(0, 0, w, 3 + i * 3);
            g.fillRect(0, h - 3 - i * 3, w, 3 + i * 3);
            g.fillRect(0, 0, 3 + i * 3, h);
            g.fillRect(w - 3 - i * 3, 0, 3 + i * 3, h);
        }
    }

    // ===== 바닥: 24px 돌 타일(입체 모서리) + 금 + 이끼 =====
    private static void floor(Graphics2D g, Random rnd, int fx, int fy, int fw, int fh) {
        int tile = 24;
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect(fx, fy, fw, fh);
        int mid = fy + fh / 2;
        for (int y = mid - tile * ((fh / 2 + tile - 1) / tile); y < fy + fh; y += tile) {
            for (int x = fx; x < fx + fw; x += tile) {
                boolean top = y < mid;
                boolean odd = (((x - fx) / tile + Math.floorDiv(y - mid, tile)) & 1) == 1;
                Color base = top ? new Color(78, 68, 86) : new Color(62, 76, 92);
                base = shade(base, (odd ? -5 : 0) + rnd.nextInt(7) - 3);
                c.setColor(base);
                c.fillRect(x, y, tile, tile);
                c.setColor(shade(base, 16)); // 윗·왼쪽 밝은 모서리
                c.fillRect(x + 1, y + 1, tile - 2, 1);
                c.fillRect(x + 1, y + 1, 1, tile - 2);
                c.setColor(shade(base, -18)); // 아래·오른쪽 어두운 모서리
                c.fillRect(x + 1, y + tile - 2, tile - 2, 1);
                c.fillRect(x + tile - 2, y + 1, 1, tile - 2);
                c.setColor(shade(base, -32)); // 줄눈
                c.fillRect(x, y, tile, 1);
                c.fillRect(x, y, 1, tile);
                // 금
                if (rnd.nextInt(100) < 14) {
                    c.setColor(shade(base, -28));
                    int cx = x + 4 + rnd.nextInt(10);
                    int cy = y + 4 + rnd.nextInt(10);
                    for (int i = 0; i < 6; i++) {
                        c.fillRect(cx + i, cy + (i / 2) * (rnd.nextBoolean() ? 1 : -1), 1, 1);
                    }
                }
                // 얼룩(밝은 점)
                if (rnd.nextInt(100) < 20) {
                    c.setColor(shade(base, 10));
                    c.fillRect(x + 3 + rnd.nextInt(16), y + 3 + rnd.nextInt(16), 2, 1);
                }
            }
        }
        // 가장자리 이끼(벽 쪽에서 스며든 느낌)
        for (int i = 0; i < 60; i++) {
            boolean side = rnd.nextBoolean();
            int x = side ? (rnd.nextBoolean() ? fx + rnd.nextInt(6) : fx + fw - 1 - rnd.nextInt(6)) : fx + rnd.nextInt(fw);
            int y = side ? fy + rnd.nextInt(fh) : (rnd.nextBoolean() ? fy + FACE + rnd.nextInt(4) : fy + fh - 1 - rnd.nextInt(5));
            c.setColor(rnd.nextBoolean() ? MOSS_DARK : MOSS);
            c.fillRect(x, y, 1 + rnd.nextInt(3), 1 + rnd.nextInt(2));
        }
        c.dispose();
    }

    // ===== 벽: 윗면(벽돌) + 위쪽 벽 앞면 + 바닥에 지는 그림자 =====
    private static void walls(Graphics2D g, int fx, int fy, int fw, int fh) {
        int ox = fx - RIM;
        int oy = fy - RIM;
        int ow = fw + RIM * 2;
        int oh = fh + RIM * 2;
        g.setColor(OUTLINE);
        g.fillRect(ox - 1, oy - 1, ow + 2, oh + 2);
        // 윗면 벽돌(12×6, 엇갈림)
        Graphics2D c = (Graphics2D) g.create();
        c.clipRect(ox, oy, ow, oh);
        for (int y = oy; y < oy + oh; y += 6) {
            int shift = ((y - oy) / 6) % 2 == 0 ? 0 : 6;
            for (int x = ox - shift; x < ox + ow; x += 12) {
                if (x + 12 > fx && x < fx + fw && y + 6 > fy && y < fy + fh) {
                    continue;
                }
                c.setColor(MORTAR);
                c.fillRect(x, y, 12, 6);
                Color s = shade(STONE_TOP, (((x * 7 + y * 13) >> 2) % 3) * 4 - 4);
                c.setColor(s);
                c.fillRect(x + 1, y + 1, 11, 5);
                c.setColor(shade(s, 18));
                c.fillRect(x + 1, y + 1, 11, 1);
            }
        }
        c.dispose();
        // 바깥 테두리 하이라이트
        g.setColor(STONE_TOP_LIGHT);
        g.fillRect(ox, oy, ow, 1);
        g.fillRect(ox, oy, 1, oh);
    }

    private static void wallFace(Graphics2D g, int fx, int fy, int fw, int fh) {
        // 위쪽 벽 앞면: 바닥 위쪽 FACE 줄을 덮는다(시점이 남쪽에서 비스듬히 본다는 느낌)
        g.setColor(STONE_FACE_DARK);
        g.fillRect(fx, fy, fw, FACE);
        for (int x = fx; x < fx + fw; x += 8) {
            g.setColor(((x - fx) / 8) % 2 == 0 ? STONE_FACE : shade(STONE_FACE, -6));
            g.fillRect(x + 1, fy + 1, 7, FACE - 3);
        }
        g.setColor(OUTLINE);
        g.fillRect(fx, fy + FACE - 1, fw, 1);
        // 바닥 그림자: 위쪽 벽 아래, 좌우 벽 안쪽
        g.setColor(new Color(0, 0, 0, 70));
        g.fillRect(fx, fy + FACE, fw, 4);
        g.fillRect(fx, fy + FACE, fw, 2);
        g.fillRect(fx, fy, 3, fh);
        g.setColor(new Color(0, 0, 0, 40));
        g.fillRect(fx + fw - 2, fy, 2, fh);
    }

    // ===== 얇은 중앙 구조물: 6px 돌띠 + 룬 점 + 작은 마름모 =====
    private static void divider(Graphics2D g, int fx, int fy, int fw, int fh) {
        int y = fy + fh / 2;
        g.setColor(new Color(0, 0, 0, 80));
        g.fillRect(fx, y + 3, fw, 2); // 띠 그림자
        g.setColor(OUTLINE);
        g.fillRect(fx - RIM, y - 4, fw + RIM * 2, 8);
        g.setColor(STONE_FACE);
        g.fillRect(fx - RIM, y - 3, fw + RIM * 2, 6);
        g.setColor(STONE_TOP);
        g.fillRect(fx - RIM, y - 3, fw + RIM * 2, 2);
        for (int x = fx + 6; x < fx + fw; x += 12) {
            g.setColor(CRYSTAL_DARK);
            g.fillRect(x, y, 2, 1);
        }
        int cx = fx + fw / 2;
        diamond(g, cx, y, 9, OUTLINE);
        diamond(g, cx, y, 8, STONE_TOP);
        diamond(g, cx, y, 4, CRYSTAL);
        g.setColor(CRYSTAL_LIGHT);
        g.fillRect(cx - 1, y - 2, 1, 2);
    }

    // ===== 기둥(윗면 + 앞면) + 위에 떠 있는 수정 =====
    private static void pillar(Graphics2D g, int cx, int cy) {
        int s = 20;
        int x = cx - s / 2;
        int y = cy - s / 2 - 6;
        g.setColor(new Color(0, 0, 0, 90)); // 그림자
        g.fillRect(x + 3, y + 6, s, s + 2);
        g.setColor(OUTLINE);
        g.fillRect(x - 1, y - 1, s + 2, s + 8);
        g.setColor(STONE_FACE);
        g.fillRect(x, y + s - 6, s, 12); // 앞면
        g.setColor(STONE_FACE_DARK);
        g.fillRect(x, y + s + 4, s, 2);
        g.fillRect(x + 6, y + s - 6, 1, 10);
        g.fillRect(x + 13, y + s - 6, 1, 10);
        g.setColor(STONE_TOP); // 윗면
        g.fillRect(x, y, s, s - 6);
        g.setColor(STONE_TOP_LIGHT);
        g.fillRect(x, y, s, 1);
        g.fillRect(x, y, 1, s - 6);
        g.setColor(shade(STONE_TOP, -14));
        g.fillRect(x + 3, y + 3, s - 6, s - 12);
        // 수정 + 빛
        int gx = cx;
        int gy = y + (s - 6) / 2;
        for (int r = 12; r >= 6; r -= 3) {
            g.setColor(new Color(CRYSTAL.getRed(), CRYSTAL.getGreen(), CRYSTAL.getBlue(), 22));
            g.fillOval(gx - r, gy - r, r * 2, r * 2);
        }
        g.setColor(OUTLINE);
        g.fillRect(gx - 3, gy - 6, 6, 11);
        g.fillRect(gx - 4, gy - 3, 8, 5);
        g.setColor(CRYSTAL_DARK);
        g.fillRect(gx - 2, gy - 5, 4, 9);
        g.fillRect(gx - 3, gy - 2, 6, 3);
        g.setColor(CRYSTAL);
        g.fillRect(gx - 2, gy - 5, 2, 8);
        g.setColor(CRYSTAL_LIGHT);
        g.fillRect(gx - 1, gy - 4, 1, 3);
    }

    // ===== 화로: 벽 위 받침 + 불꽃 + 바닥 쪽 불빛 =====
    private static void brazier(Graphics2D g, int cx, int cy, int fx) {
        boolean left = cx < fx;
        int glowX = left ? cx + 10 : cx - 10;
        for (int r = 30; r >= 10; r -= 5) {
            g.setColor(new Color(255, 150, 60, 14));
            g.fillOval(glowX - r, cy - r, r * 2, r * 2);
        }
        g.setColor(OUTLINE);
        g.fillRect(cx - 5, cy - 1, 10, 6);
        g.setColor(METAL);
        g.fillRect(cx - 4, cy, 8, 4);
        g.setColor(METAL_LIGHT);
        g.fillRect(cx - 4, cy, 8, 1);
        g.setColor(FLAME_OUT);
        g.fillRect(cx - 3, cy - 5, 6, 5);
        g.fillRect(cx - 1, cy - 8, 2, 3);
        g.setColor(FLAME_MID);
        g.fillRect(cx - 2, cy - 4, 4, 4);
        g.fillRect(cx, cy - 6, 1, 2);
        g.setColor(FLAME_IN);
        g.fillRect(cx - 1, cy - 3, 2, 2);
    }

    private static void diamond(Graphics2D g, int cx, int cy, int r, Color color) {
        g.setColor(color);
        for (int i = 0; i <= r; i++) {
            g.fillRect(cx - (r - i), cy - i, (r - i) * 2, 1);
            g.fillRect(cx - (r - i), cy + i, (r - i) * 2, 1);
        }
    }

    private static boolean nearFloor(int x, int y, int fx, int fy, int fw, int fh, int pad) {
        return x > fx - pad && x < fx + fw + pad && y > fy - pad && y < fy + fh + pad;
    }

    private static Color shade(Color c, int d) {
        return new Color(clamp(c.getRed() + d), clamp(c.getGreen() + d), clamp(c.getBlue() + d), c.getAlpha());
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
