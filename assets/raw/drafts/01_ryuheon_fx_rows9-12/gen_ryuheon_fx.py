"""Ryuheon FX rows 9-12, painted/glow style matching ryuheon_64.png.
Each frame is drawn at 4x (256px) and box-downscaled to 64x64."""
import math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

REF, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
K = 4; S = 64; B = S * K; C = B / 2

# palette (sampled from the sheet: body darks, poison greens) + crimson for the ultimate
STEEL_D = (34, 28, 42); STEEL_M = (70, 62, 84); STEEL_L = (150, 144, 170)
WRAP = (24, 20, 30)
G_D = (70, 140, 50); G_M = (150, 230, 100); G_L = (236, 255, 210)
R_D = (110, 10, 34); R_M = (214, 26, 58); R_L = (255, 110, 120); R_W = (255, 232, 232)

def canvas():
    return np.zeros((B, B, 4), np.float32)

def mask(draw_fn):
    m = Image.new("L", (B, B), 0)
    draw_fn(ImageDraw.Draw(m))
    return m

def m2f(m):
    return np.asarray(m, np.float32)[..., None] / 255.0

def paint(dst, m, col, alpha=1.0, blur=0):
    if blur:
        m = m.filter(ImageFilter.GaussianBlur(blur))
    a = m2f(m) * alpha
    src = np.concatenate([a * (np.array(col, np.float32) / 255.0), a], -1)
    dst[:] = src + dst * (1 - src[..., 3:4])

def glow(dst, m, col, blur, alpha=1.0):
    paint(dst, m, col, alpha, blur)

def poly(pts):
    return mask(lambda d: d.polygon([tuple(p) for p in pts], fill=255))

def ell(cx, cy, rx, ry):
    return mask(lambda d: d.ellipse([cx - rx, cy - ry, cx + rx, cy + ry], fill=255))

def lines(segs, w):
    return mask(lambda d: [d.line(s, fill=255, width=w) for s in segs])

def finish(img):
    # premultiplied 256 -> 64 box average, then un-premultiply
    out = img.reshape(S, K, S, K, 4).mean((1, 3))
    a = out[..., 3:4]
    rgb = np.where(a > 1e-4, out[..., :3] / np.maximum(a, 1e-4), 0)
    res = np.concatenate([rgb, a], -1)
    res[..., 3] = np.where(res[..., 3] < 0.03, 0, res[..., 3])
    return (np.clip(res, 0, 1) * 255 + 0.5).astype(np.uint8)

def star4(cx, cy, r, w=0.22, rot=0.0):
    pts = []
    for k in range(8):
        a = rot + k * math.pi / 4 - math.pi / 2
        rr = r if k % 2 == 0 else r * w
        pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
    return pts

def sparkle(dst, cx, cy, r, col, core=(255, 255, 255)):
    glow(dst, poly(star4(cx, cy, r * 1.3)), col, r * 0.5, 0.8)
    paint(dst, poly(star4(cx, cy, r)), col)
    paint(dst, poly(star4(cx, cy, r * 0.55)), core)

def arc(cx, cy, R, a0, a1, thick, sq=1.0, rot=0.0, n=80, skew=0.7):
    """Tapered crescent polygon (thick in the middle, sharp ends)."""
    outer, inner = [], []
    for i in range(n + 1):
        t = i / n
        a = a0 + (a1 - a0) * t
        p = math.sin(math.pi * (t ** skew)) ** 0.9
        for lst, rr in ((outer, R + thick * p / 2), (inner, R - thick * p / 2)):
            x, y = rr * math.cos(a), rr * math.sin(a) * sq
            xr = x * math.cos(rot) - y * math.sin(rot)
            yr = x * math.sin(rot) + y * math.cos(rot)
            lst.append((cx + xr, cy + yr))
    return outer + inner[::-1]

# ---------- kunai (tip up) at 4x: shared by rows 9 and 11 ----------
def kunai(dst, cx, tip_y, length, edge_col, edge_glow, half_w=15, hidden_below=None):
    blade_len = length * 0.62
    by = tip_y + blade_len
    blade = [(cx, tip_y), (cx + half_w, tip_y + blade_len * 0.62), (cx + 5, by), (cx - 5, by),
             (cx - half_w, tip_y + blade_len * 0.62)]
    hy0, hy1 = by, by + length * 0.26
    ring_y, ring_r = hy1 + length * 0.07, length * 0.07
    parts = []
    def clip(m):
        if hidden_below is None:
            return m
        d = ImageDraw.Draw(m); d.rectangle([0, hidden_below, B, B], fill=0); return m
    # glow behind blade
    glow(dst, clip(poly(blade)), edge_glow, 10, 0.75)
    paint(dst, clip(poly([(x, y) for x, y in blade])), (16, 12, 20))  # outline base
    inner = [(cx, tip_y + 6), (cx + half_w - 5, tip_y + blade_len * 0.62), (cx + 3, by - 3),
             (cx - 3, by - 3), (cx - half_w + 5, tip_y + blade_len * 0.62)]
    paint(dst, clip(poly(inner)), STEEL_D)
    paint(dst, clip(poly([(cx, tip_y + 6), (cx + half_w - 5, tip_y + blade_len * 0.62), (cx + 2, by - 3), (cx, by - 3)])), STEEL_M)
    # poison/crimson edge lines
    paint(dst, clip(lines([[(cx, tip_y + 2), (cx - half_w + 2, tip_y + blade_len * 0.62)],
                            [(cx, tip_y + 2), (cx + half_w - 2, tip_y + blade_len * 0.62)]], 4)), edge_col)
    paint(dst, clip(lines([[(cx, tip_y + 10), (cx, by - 10)]], 2)), STEEL_L, 0.7)
    # handle wrap + ring
    paint(dst, clip(poly([(cx - 6, hy0), (cx + 6, hy0), (cx + 5, hy1), (cx - 5, hy1)])), WRAP)
    for i in range(4):
        y = hy0 + 4 + i * (hy1 - hy0 - 6) / 3
        paint(dst, clip(lines([[(cx - 5, y), (cx + 5, y + 3)]], 2)), STEEL_M)
    rm = clip(mask(lambda d: d.ellipse([cx - ring_r, ring_y - ring_r, cx + ring_r, ring_y + ring_r], outline=255, width=5)))
    paint(dst, rm, STEEL_M)
    return ring_y + ring_r

# ---------- row 9: flying dagger, green poison, 6-frame loop ----------
def row9(f):
    img = canvas()
    ph = 2 * math.pi * f / 6
    tip, L = 8, 150
    # trail (behind): wavering tapered ribbon below the ring
    top = tip + L - 4
    pts_l, pts_r = [], []
    n = 24
    for i in range(n + 1):
        t = i / n
        y = top + t * (B - 6 - top)
        sway = math.sin(ph + t * 5.0) * 6 * t
        w = 15 * (1 - t) ** 1.1 + 1
        pts_l.append((C + sway - w, y)); pts_r.append((C + sway + w, y))
    trail = poly(pts_l + pts_r[::-1])
    glow(img, trail, G_D, 8, 0.7)
    paint(img, trail, G_M, 0.85)
    core = poly([(x * 0.5 + C * 0.5 + (x - C) * 0.0, y) for (x, y) in pts_l[:14]] +
                [(x * 0.5 + C * 0.5, y) for (x, y) in pts_r[:14]][::-1])
    paint(img, core, G_L, 0.9)
    # dagger
    pulse = 0.55 + 0.45 * (0.5 + 0.5 * math.sin(ph))
    kunai(img, C, tip, L, G_L if pulse > 0.8 else G_M, G_M, half_w=20)
    # flickering motes
    for j in range(3):
        a = ph + j * 2.09
        x = C + 34 * math.cos(a); y = 40 + j * 45 + 10 * math.sin(a * 2)
        sparkle(img, x, y, 7 + 3 * math.sin(a + 1), G_M, G_L)
    return finish(img)

# ---------- row 10: crimson crescent slash, one-shot ----------
def row10(f):
    img = canvas()
    rng = np.random.default_rng(100 + f)
    cx, cy, R, rot = C + 14, C + 6, 94, math.radians(-25)
    a0, a1 = math.radians(150), math.radians(300)
    if f == 0:
        m = lines([[(C - 70, C + 50), (C + 70, C - 50)]], 3)
        glow(img, m, R_M, 6, 0.9); paint(img, m, R_W)
        for _ in range(3):
            sparkle(img, *rng.uniform(70, 186, 2), 6, R_M, R_W)
        return finish(img)
    if f == 5:
        for _ in range(16):
            t = rng.uniform(0, 1); a = a0 + (a1 - a0) * t
            x = cx + R * math.cos(a + rot) * 1.05; y = cy + R * math.sin(a + rot) * 1.05
            r = rng.uniform(8, 18)
            glow(img, ell(x, y, r, r * 0.8), R_D, 10, 0.35)
        return finish(img)
    span = {1: 0.55, 2: 1.0, 3: 1.0, 4: 1.0}[f]
    thick = {1: 18, 2: 36, 3: 44, 4: 40}[f]
    b1 = a0 + (a1 - a0) * span
    shape = poly(arc(cx, cy, R, a0, b1, thick, rot=rot))
    coreS = poly(arc(cx, cy, R + 4, a0 + 0.05, b1 - 0.05, thick * 0.32, rot=rot))
    if f == 3:  # afterimage, offset outward
        after = poly(arc(cx - 16, cy + 12, R + 6, a0, b1, thick * 0.9, rot=rot))
        paint(img, after, R_D, 0.45, blur=3)
    if f == 4:  # break into shards
        for i in range(9):
            t0 = i / 9; t1 = t0 + 0.07
            pa = arc(cx, cy, R, a0 + (a1 - a0) * t0, a0 + (a1 - a0) * t1, thick * 0.9, rot=rot, n=8, skew=1)
            mid = np.mean(pa, 0); dv = (mid - [cx, cy]); dv = dv / (np.linalg.norm(dv) + 1e-6)
            pa = [(x + dv[0] * 14, y + dv[1] * 14) for x, y in pa]
            glow(img, poly(pa), R_M, 5, 0.6)
            paint(img, poly(pa), R_M if i % 2 else R_L)
        return finish(img)
    glow(img, shape, R_M, 12, 0.9)
    paint(img, shape, R_D)
    paint(img, poly(arc(cx, cy, R + 2, a0, b1, thick * 0.7, rot=rot)), R_M)
    paint(img, coreS, R_W if f >= 2 else R_L)
    n = {1: 3, 2: 8, 3: 6}[f]
    for _ in range(n):
        t = rng.uniform(0.1, 0.9); a = a0 + (b1 - a0) * t + rot
        rr = R + rng.uniform(15, 45)
        sparkle(img, cx + rr * math.cos(a), cy + rr * math.sin(a), rng.uniform(5, 11), R_M, R_W)
    return finish(img)

# ---------- row 11: crimson dagger plunges into the ground, one-shot ----------
GROUND_Y = C + 40

def cracks(img, length, col, alpha=1.0, w=4, seed=7):
    rng = np.random.default_rng(seed)
    segs = []
    for k in range(7):
        a = k * 2 * math.pi / 7 + 0.2
        x, y = C, GROUND_Y
        pts = [(x, y)]
        a_base = a
        for s in range(5):
            a = a_base + rng.uniform(-0.28, 0.28)
            st = length / 5
            x += st * math.cos(a); y += st * math.sin(a) * 0.5  # flattened ground plane
            pts.append((x, y))
        segs.append(pts)
    m = lines(segs, w)
    glow(img, m, R_M, 6, 0.8 * alpha)
    paint(img, m, col, alpha)

def stuck_dagger(img, alpha_mul=1.0):
    tmp = canvas()
    kunai(tmp, C, GROUND_Y - 150 + 40, 150, R_L, R_M, half_w=16, hidden_below=GROUND_Y)
    img[:] = tmp * alpha_mul + img * (1 - tmp[..., 3:4] * alpha_mul)

def row11(f):
    img = canvas()
    rng = np.random.default_rng(200 + f)
    shadow = ell(C, GROUND_Y, 34, 11)
    if f == 0:
        for i, k in enumerate([0.35, 0.6, 1.0]):
            m = lines([[(20 + i * 6, 14 + i * 4), (C - 8 + i * 4, GROUND_Y - 30 + i * 6)]], int(4 + 6 * k))
            glow(img, m, R_M, 8, 0.6 * k)
        paint(img, lines([[(32, 24), (C - 4, GROUND_Y - 22)]], 4), R_W)
        return finish(img)
    if f == 1:
        paint(img, shadow, (20, 6, 12), 0.5, blur=3)
        m = lines([[(50, 30), (C - 6, GROUND_Y - 60)]], 8)
        glow(img, m, R_M, 8, 0.5)
        stuck_dagger(img)
        sparkle(img, C, GROUND_Y, 16, R_M, R_W)
        return finish(img)
    if f == 2:
        ring = mask(lambda d: d.ellipse([C - 90, GROUND_Y - 34, C + 90, GROUND_Y + 34], outline=255, width=10))
        glow(img, ring, R_M, 10, 0.9); paint(img, ring, R_L, 0.9)
        paint(img, ell(C, GROUND_Y, 60, 22), R_D, 0.6, blur=6)
        cracks(img, 70, R_L)
        stuck_dagger(img)
        burst = poly(star4(C, GROUND_Y - 20, 60, 0.18))
        glow(img, burst, R_M, 12, 0.8); paint(img, burst, R_W, 0.9)
        for _ in range(8):
            a = rng.uniform(0, 2 * math.pi); r = rng.uniform(70, 110)
            sparkle(img, C + r * math.cos(a), GROUND_Y - 20 + r * math.sin(a) * 0.7, rng.uniform(5, 10), R_M, R_W)
        return finish(img)
    if f == 3:
        paint(img, shadow, (20, 6, 12), 0.5, blur=3)
        cracks(img, 80, R_M)
        stuck_dagger(img)
        for _ in range(5):
            a = rng.uniform(math.pi, 2 * math.pi); r = rng.uniform(40, 80)
            sparkle(img, C + r * math.cos(a), GROUND_Y - 10 + r * math.sin(a) * 0.8, rng.uniform(5, 9), R_M, R_W)
        return finish(img)
    if f == 4:
        paint(img, shadow, (20, 6, 12), 0.4, blur=3)
        cracks(img, 84, R_W, 1.0, 5)
        cracks(img, 84, R_L, 0.5, 9)
        stuck_dagger(img)
        return finish(img)
    # f == 5: dissolve to mist
    cracks(img, 84, R_D, 0.35)
    stuck_dagger(img, 0.35)
    for _ in range(14):
        x = C + rng.normal(0, 30); y = GROUND_Y - 50 + rng.normal(0, 30)
        r = rng.uniform(8, 20)
        glow(img, ell(x, y, r, r), R_D, 10, 0.35)
    return finish(img)

# ---------- row 12: crimson shuriken spin, 4-frame loop ----------
def row12(f):
    img = canvas()
    rot = math.radians(22.5 * f)
    R = 88
    # motion arcs (rotate with the star), behind
    for k in range(2):
        a0 = rot + k * math.pi + 0.2
        m = poly(arc(C, C, R + 16, a0, a0 + 1.9, 12, skew=1.6))
        glow(img, m, R_M, 6, 0.6); paint(img, m, R_M, 0.75)
        paint(img, poly(arc(C, C, R + 17, a0 + 0.6, a0 + 1.8, 4, skew=1.6)), R_L, 0.9)
    outer = poly(star4(C, C, R, 0.3, rot))
    glow(img, outer, R_M, 12, 0.85)
    paint(img, outer, R_M)
    paint(img, poly(star4(C, C, R - 8, 0.28, rot)), STEEL_D)
    # bevel: light half of each point
    for k in range(4):
        a = rot + k * math.pi / 2 - math.pi / 2
        tipp = (C + (R - 10) * math.cos(a), C + (R - 10) * math.sin(a))
        side = (C + (R * 0.26) * math.cos(a + math.pi / 4), C + (R * 0.26) * math.sin(a + math.pi / 4))
        paint(img, poly([(C, C), tipp, side]), STEEL_M)
    # bright crimson edge glints on leading edges
    for k in range(4):
        a = rot + k * math.pi / 2 - math.pi / 2
        p1 = (C + (R - 4) * math.cos(a), C + (R - 4) * math.sin(a))
        p2 = (C + R * 0.3 * math.cos(a - math.pi / 4), C + R * 0.3 * math.sin(a - math.pi / 4))
        paint(img, lines([[p1, p2]], 4), R_L)
    # hub
    paint(img, ell(C, C, 18, 18), (16, 12, 20))
    paint(img, ell(C, C, 14, 14), STEEL_M)
    hole = ell(C, C, 7, 7)
    img[..., :] *= (1 - m2f(hole))
    return finish(img)

rows = {9: [row9(f) for f in range(6)], 10: [row10(f) for f in range(6)],
        11: [row11(f) for f in range(6)], 12: [row12(f) for f in range(4)]}

ref = np.asarray(Image.open(REF).convert("RGBA"))
sheet = np.zeros((ref.shape[0] + 4 * S, 768, 4), np.uint8)
sheet[:ref.shape[0]] = ref
for i, (n, fr) in enumerate(rows.items()):
    s = np.concatenate(fr, 1)
    full = np.zeros((S, 768, 4), np.uint8); full[:, :s.shape[1]] = s
    Image.fromarray(full).save(f"{OUT}/ryuheon_row{n}.png")
    sheet[ref.shape[0] + i * S: ref.shape[0] + (i + 1) * S] = full
Image.fromarray(sheet).save(f"{OUT}/ryuheon_64.png")

# preview on light + dark bg, 2x
def onbg(a, col):
    bg = np.ones(a.shape[:2] + (3,), np.float32) * np.array(col, np.float32)
    al = a[..., 3:4] / 255.0
    return (a[..., :3] * al + bg * (1 - al)).astype(np.uint8)
lo = sheet[ref.shape[0] - S:]
P = np.concatenate([onbg(lo, (255, 255, 255)), np.zeros((8, 768, 3), np.uint8) + 40, onbg(lo, (38, 32, 48))], 0)
Image.fromarray(P).resize((P.shape[1] * 2, P.shape[0] * 2), Image.NEAREST).save(f"{OUT}/preview.png")
print("ok", sheet.shape)
