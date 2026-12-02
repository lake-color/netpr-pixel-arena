"""Persephone ultimate cut-in, 6 frames, 1920x1080 transparent.
Character is cut out of the concept sheet; halo, rose-thorn whip, petals, black roses,
red slash and thorn throne are drawn in code. Face stays at (960,420) in every frame."""
import math, os, sys
import numpy as np
import cv2
from PIL import Image, ImageDraw, ImageFilter, ImageChops

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from cut import cutout

SRC, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
W, H = 1920, 1080
CRIM = (196, 18, 52); CRIM_D = (96, 8, 30); CRIM_L = (255, 96, 120); BLOOD = (150, 10, 36)
GOLD = (226, 184, 92); GOLD_D = (140, 98, 36); GOLD_L = (255, 236, 170)
BLK = (22, 6, 16); WHITE = (255, 240, 244)

img, m = cutout(SRC)
h, w = img.shape[:2]
rgba = cv2.cvtColor(img, cv2.COLOR_BGR2RGBA); rgba[..., 3] = cv2.GaussianBlur(m, (3, 3), 0)
S = 2.7
FACE = (356, 148)
char = Image.fromarray(rgba, "RGBA").resize((int(w * S), int(h * S)), Image.LANCZOS).filter(ImageFilter.UnsharpMask(2, 70, 2))

def tp(p, scale=1.0, rot=0.0):
    dx, dy = (p[0] - FACE[0]) * S * scale, (p[1] - FACE[1]) * S * scale
    t = math.radians(rot)
    return (960 + dx * math.cos(t) + dy * math.sin(t), 420 - dx * math.sin(t) + dy * math.cos(t))

def place(canvas, ch, scale=1.0, rot=0.0):
    c = ch.resize((int(ch.width * scale), int(ch.height * scale)), Image.LANCZOS) if scale != 1 else ch
    ex, ey = FACE[0] * S * scale, FACE[1] * S * scale
    if rot:
        c = c.rotate(rot, resample=Image.BICUBIC, center=(ex, ey))
    canvas.alpha_composite(c, (int(round(960 - ex)), int(round(420 - ey))))

def rim(ch, strength, dx=-6, dy=-3, col=CRIM):
    strength = 0.5 + strength * 0.35
    a = ch.getchannel("A")
    edge = ImageChops.subtract(a, ImageChops.offset(a, dx, dy)).filter(ImageFilter.GaussianBlur(3))
    edge = ImageChops.multiply(edge.point(lambda v: min(255, int(v * strength))), a)
    layer = Image.new("RGBA", ch.size, col + (0,)); layer.putalpha(edge)
    out = ch.copy(); out.alpha_composite(layer); return out

def darken(ch, k):
    r, g, b, a = ch.split(); f = lambda v: int(v * k)
    return Image.merge("RGBA", (r.point(f), g.point(f), b.point(f), a))

def layer():
    return Image.new("RGBA", (W, H), (0, 0, 0, 0))

def glow(dst, draw_fn, col, blur, alpha=220):
    g = layer(); draw_fn(ImageDraw.Draw(g), col + (alpha,)); dst.alpha_composite(g.filter(ImageFilter.GaussianBlur(blur)))

# ---------- shapes ----------
def bezier(pts, n=200):
    pts = np.array(pts, float); out = []
    for t in np.linspace(0, 1, n):
        p = pts.copy()
        while len(p) > 1:
            p = p[:-1] * (1 - t) + p[1:] * t
        out.append(p[0])
    return np.array(out)

def spiral(c, r0, r1, a0, turns, n=200):
    t = np.linspace(0, 1, n); a = a0 + turns * 2 * math.pi * t; r = r0 + (r1 - r0) * t
    return np.stack([c[0] + r * np.cos(a), c[1] + r * np.sin(a)], 1)

def sparkle(dst, x, y, r, col=GOLD, rot=0.0):
    pts = [(x + (r if i % 2 == 0 else r * 0.18) * math.cos(rot + i * math.pi / 4),
            y + (r if i % 2 == 0 else r * 0.18) * math.sin(rot + i * math.pi / 4)) for i in range(8)]
    glow(dst, lambda d, c: d.polygon(pts, fill=c), col, r * 0.35, 200)
    ImageDraw.Draw(dst).polygon([(x + (p[0] - x) * 0.6, y + (p[1] - y) * 0.6) for p in pts], fill=WHITE + (255,))

def halo(dst, scale, rot, bright=1.0):
    c = tp((330, 92), scale, rot); R = 58 * S * scale
    d = ImageDraw.Draw(dst)
    glow(dst, lambda dd, col: dd.ellipse([c[0] - R, c[1] - R, c[0] + R, c[1] + R], outline=col, width=16), GOLD, 10, int(140 * bright))
    for rr, wd, col in [(R, 9, GOLD_D), (R, 5, GOLD), (R * 0.9, 3, GOLD_D)]:
        d.ellipse([c[0] - rr, c[1] - rr, c[0] + rr, c[1] + rr], outline=col + (255,), width=wd)
    for k in range(12):
        a = -math.pi / 2 + k * 2 * math.pi / 12 - math.radians(rot)
        L = (1.36 if k == 0 else (1.24 if k % 3 == 0 else 1.12)) * R
        base = R * 0.98; wd = 9 if k % 3 == 0 else 6
        px, py = -math.sin(a), math.cos(a)
        p0 = (c[0] + base * math.cos(a), c[1] + base * math.sin(a)); p1 = (c[0] + L * math.cos(a), c[1] + L * math.sin(a))
        d.polygon([(p0[0] + px * wd, p0[1] + py * wd), p1, (p0[0] - px * wd, p0[1] - py * wd)], fill=GOLD + (255,), outline=GOLD_D + (255,))
        if k % 3 == 0:
            gx, gy = c[0] + R * math.cos(a), c[1] + R * math.sin(a)
            d.ellipse([gx - 8, gy - 8, gx + 8, gy + 8], fill=CRIM + (255,), outline=GOLD_D + (255,), width=2)
    sparkle(dst, c[0], c[1] - 1.36 * R, 20 * bright + 4)

def petal(dst, x, y, s, ang, col=CRIM):
    p = Image.new("RGBA", (int(s * 2.4), int(s * 2.4)), (0, 0, 0, 0)); d = ImageDraw.Draw(p); c = s * 1.2
    d.ellipse([c - s, c - s * 0.55, c + s, c + s * 0.55], fill=col + (255,), outline=CRIM_D + (255,), width=2)
    d.ellipse([c - s * 0.6, c - s * 0.4, c + s * 0.1, c - s * 0.05], fill=CRIM_L + (200,))
    p = p.rotate(ang, resample=Image.BICUBIC, expand=True)
    dst.alpha_composite(p, (int(x - p.width / 2), int(y - p.height / 2)))

def black_rose(dst, x, y, r, burst=0.0):
    if burst > 0:
        glow(dst, lambda d, c: d.ellipse([x - r * 1.5, y - r * 1.5, x + r * 1.5, y + r * 1.5], fill=c), CRIM, r * 0.5, int(190 * burst))
    d = ImageDraw.Draw(dst)
    for ring, (n, dist, rx, ry, col) in enumerate([(7, 0.55, 0.55, 0.42, (30, 8, 20)), (6, 0.32, 0.42, 0.32, (44, 10, 26)), (4, 0.12, 0.3, 0.24, (60, 12, 32))]):
        for k in range(n):
            a = k * 2 * math.pi / n + ring * 0.5
            px, py = x + dist * r * math.cos(a), y + dist * r * math.sin(a)
            pe = Image.new("RGBA", (int(r * 1.4), int(r * 1.4)), (0, 0, 0, 0)); pd = ImageDraw.Draw(pe); cc = r * 0.7
            pd.ellipse([cc - rx * r, cc - ry * r, cc + rx * r, cc + ry * r], fill=col + (255,), outline=(150, 20, 50, 255), width=2)
            pe = pe.rotate(-math.degrees(a) + 90, resample=Image.BICUBIC)
            dst.alpha_composite(pe, (int(px - pe.width / 2), int(py - pe.height / 2)))
    d.arc([x - r * 0.18, y - r * 0.18, x + r * 0.18, y + r * 0.18], 0, 300, fill=(170, 24, 56, 255), width=3)

def whip(dst, path, w0=16, w1=3, thorn_every=34, rose_every=None, glow_a=170):
    """Thorny crimson rose vine along a polyline: glow, vine body, highlight, alternating thorns, small roses."""
    path = np.asarray(path)
    seg = np.linalg.norm(np.diff(path, axis=0), axis=1); L = np.concatenate([[0], np.cumsum(seg)]); tot = L[-1]
    widths = w0 + (w1 - w0) * (L / tot)
    g = layer(); gd = ImageDraw.Draw(g)
    for i in range(len(path) - 1):
        gd.line([tuple(path[i]), tuple(path[i + 1])], fill=CRIM + (glow_a,), width=int(widths[i] * 2.4))
    dst.alpha_composite(g.filter(ImageFilter.GaussianBlur(10)))
    d = ImageDraw.Draw(dst)
    for i in range(len(path) - 1):
        d.line([tuple(path[i]), tuple(path[i + 1])], fill=(40, 4, 16, 255), width=int(widths[i]) + 4)
    for i in range(len(path) - 1):
        d.line([tuple(path[i]), tuple(path[i + 1])], fill=BLOOD + (255,), width=int(widths[i]))
    for i in range(len(path) - 1):
        d.line([tuple(path[i]), tuple(path[i + 1])], fill=CRIM_L + (255,), width=max(1, int(widths[i] * 0.25)))
    # thorns
    side = 1; nxt = thorn_every * 0.6
    for i in range(1, len(path)):
        if L[i] < nxt:
            continue
        nxt += thorn_every; side = -side
        t = path[i] - path[i - 1]; t = t / (np.linalg.norm(t) + 1e-6); nrm = np.array([-t[1], t[0]]) * side
        wdt = widths[i]; base = path[i] + nrm * wdt * 0.4
        tip = base + nrm * (wdt * 1.1 + 8) + t * (wdt * 0.6 + 4)
        a = base - t * wdt * 0.5; b = base + t * wdt * 0.5
        d.polygon([tuple(a), tuple(tip), tuple(b)], fill=(40, 6, 18, 255), outline=(20, 2, 10, 255))
        d.point([tuple(tip)], fill=GOLD + (255,))
    if rose_every:
        k = rose_every
        while k < tot:
            i = int(np.searchsorted(L, k)); x, y = path[min(i, len(path) - 1)]
            r = widths[min(i, len(path) - 1)] * 1.1 + 6
            d.ellipse([x - r, y - r, x + r, y + r], fill=CRIM + (255,), outline=(40, 4, 16, 255), width=3)
            d.arc([x - r * 0.6, y - r * 0.6, x + r * 0.6, y + r * 0.6], 20, 320, fill=CRIM_D + (255,), width=3)
            d.ellipse([x - r * 0.25, y - r * 0.25, x + r * 0.25, y + r * 0.25], fill=GOLD + (255,))
            k += rose_every

def red_slash(dst, p0, p1, bulge, thick):
    """Tapered glowing crescent from p0 to p1."""
    p0, p1 = np.array(p0, float), np.array(p1, float); mid = (p0 + p1) / 2
    t = p1 - p0; n = np.array([-t[1], t[0]]) / np.linalg.norm(t)
    ctrl = mid + n * bulge
    pts = bezier([p0, ctrl, p1], 80)
    up, dn = [], []
    for i, p in enumerate(pts):
        s = math.sin(math.pi * (i / 79) ** 0.8)
        up.append(tuple(p + n * thick * s / 2)); dn.append(tuple(p - n * thick * s / 2))
    poly = up + dn[::-1]
    glow(dst, lambda d, c: d.polygon(poly, fill=c), CRIM, thick * 0.6, 230)
    ImageDraw.Draw(dst).polygon(poly, fill=CRIM + (255,))
    core = [tuple(p + n * thick * 0.12 * math.sin(math.pi * (i / 79) ** 0.8)) for i, p in enumerate(pts)] + \
           [tuple(p - n * thick * 0.12 * math.sin(math.pi * (i / 79) ** 0.8)) for i, p in enumerate(pts)][::-1]
    ImageDraw.Draw(dst).polygon(core, fill=WHITE + (255,))

def darkness(dst, a=170):
    g = layer(); ImageDraw.Draw(g).ellipse([180, 80, 1740, 1300], fill=(10, 0, 8, a))
    dst.alpha_composite(g.filter(ImageFilter.GaussianBlur(90)))

def throne(dst, rise=1.0, alpha=230):
    """Thorn throne silhouette behind her; rise 0..1 slides it up."""
    off = (1 - rise) * 500
    g = layer(); d = ImageDraw.Draw(g)
    cx = 960; top = 120 + off
    back = [(cx - 430, 1080), (cx - 430, top + 360), (cx - 330, top + 120), (cx - 200, top + 40), (cx, top - 40),
            (cx + 200, top + 40), (cx + 330, top + 120), (cx + 430, top + 360), (cx + 430, 1080)]
    d.polygon(back, fill=(18, 2, 12, alpha))
    rng = np.random.default_rng(9)
    for i in range(26):  # thorn spikes along the back's outline
        t = i / 25; seg = int(t * (len(back) - 3)) + 1
        p0, p1 = np.array(back[seg]), np.array(back[seg + 1]); q = p0 + (p1 - p0) * rng.uniform(0, 1)
        out = q - np.array([cx, top + 500]); out = out / np.linalg.norm(out)
        Lh = rng.uniform(50, 130); wd = rng.uniform(10, 18); pr = np.array([-out[1], out[0]])
        d.polygon([tuple(q + pr * wd), tuple(q + out * Lh + pr * Lh * 0.25), tuple(q - pr * wd)], fill=(18, 2, 12, alpha))
    for sx in (-1, 1):  # armrests
        d.polygon([(cx + sx * 430, 760 + off), (cx + sx * 600, 700 + off), (cx + sx * 640, 760 + off), (cx + sx * 600, 1080), (cx + sx * 430, 1080)], fill=(18, 2, 12, alpha))
    edge = ImageChops.subtract(g.getchannel("A"), ImageChops.offset(g.getchannel("A"), 0, 8)).filter(ImageFilter.GaussianBlur(6))
    rl = Image.new("RGBA", (W, H), CRIM + (0,)); rl.putalpha(edge.point(lambda v: int(v * 0.8)))
    dst.alpha_composite(g); dst.alpha_composite(rl)



# ---------- golden thorn crown on top of the head ----------
def crown(dst, scale, rot):
    d = ImageDraw.Draw(dst)
    cx, cy, rx, ry = 330, 110, 70, 31
    angs = np.linspace(math.radians(198), math.radians(342), 60)
    band = [tp((cx + rx * math.cos(a), cy + ry * math.sin(a)), scale, rot) for a in angs]
    wd = int(7 * S * scale * 0.55)
    glow(dst, lambda dd, c: dd.line(band, fill=c, width=wd * 2), GOLD, 8, 120)
    d.line(band, fill=GOLD_D + (255,), width=wd + 6, joint="curve")
    d.line(band, fill=GOLD + (255,), width=wd, joint="curve")
    d.line(band, fill=GOLD_L + (255,), width=max(2, wd // 4), joint="curve")
    # thorn twigs along the band
    for i in range(3, len(band) - 3, 4):
        p0 = np.array(band[i]); t = np.array(band[i + 1]) - np.array(band[i - 1]); t /= np.linalg.norm(t)
        n = np.array([t[1], -t[0]]) * (1 if i % 8 else -1)
        tip = p0 + n * wd * 1.1 + t * wd * 0.6
        d.polygon([tuple(p0 - t * 4), tuple(tip), tuple(p0 + t * 4)], fill=GOLD_D + (255,))
    # spikes (centre tallest) with crimson gems
    for k, (fa, hgt) in enumerate([(0.08, 12), (0.24, 20), (0.38, 26), (0.5, 40), (0.62, 26), (0.76, 20), (0.92, 12)]):
        a = math.radians(198) + (math.radians(342) - math.radians(198)) * fa
        bx, by = cx + rx * math.cos(a), cy + ry * math.sin(a)
        nx, ny = math.cos(a) / rx, math.sin(a) / ry; nn = math.hypot(nx, ny); nx, ny = nx / nn, ny / nn
        base = tp((bx, by), scale, rot); tipp = tp((bx + nx * hgt, by + ny * hgt), scale, rot)
        pdx, pdy = -(tipp[1] - base[1]), (tipp[0] - base[0]); pl = math.hypot(pdx, pdy) + 1e-6
        bw = (10 if hgt > 30 else 7) * scale
        pdx, pdy = pdx / pl * bw, pdy / pl * bw
        poly = [(base[0] + pdx, base[1] + pdy), tipp, (base[0] - pdx, base[1] - pdy)]
        d.polygon(poly, fill=GOLD + (255,), outline=GOLD_D + (255,))
        d.line([base, tipp], fill=GOLD_L + (255,), width=2)
        gr = (11 if hgt > 30 else 7) * scale
        d.ellipse([base[0] - gr, base[1] - gr, base[0] + gr, base[1] + gr], fill=CRIM + (255,), outline=GOLD_D + (255,), width=3)
        d.ellipse([base[0] - gr * 0.4, base[1] - gr * 0.5, base[0] + gr * 0.1, base[1] - gr * 0.1], fill=CRIM_L + (255,))
        if hgt > 30:
            sparkle(dst, tipp[0], tipp[1] - 6, 16)

# ---------- crimson rose: bud -> open ----------
def crimson_rose(dst, x, y, r, openness=1.0, glow_a=0.5):
    if openness < 0.35:  # bud
        d = ImageDraw.Draw(dst)
        d.polygon([(x - r * 0.5, y + r * 0.2), (x, y - r * 0.9), (x + r * 0.5, y + r * 0.2), (x, y + r * 0.5)], fill=BLOOD + (255,), outline=(40, 4, 16, 255))
        d.line([(x, y - r * 0.8), (x + r * 0.15, y + r * 0.3)], fill=CRIM_L + (255,), width=3)
        for s_ in (-1, 1):
            d.polygon([(x, y + r * 0.45), (x + s_ * r * 0.7, y + r * 0.05), (x + s_ * r * 0.2, y + r * 0.6)], fill=(50, 6, 20, 255))
        return
    if glow_a:
        glow(dst, lambda d, c: d.ellipse([x - r * 1.4, y - r * 1.4, x + r * 1.4, y + r * 1.4], fill=c), CRIM, r * 0.5, int(160 * glow_a))
    rr = r * (0.55 + 0.45 * openness)
    for ring, (n, dist, rx, ry, col) in enumerate([(7, 0.55, 0.55, 0.42, BLOOD), (6, 0.3, 0.44, 0.33, CRIM), (4, 0.1, 0.3, 0.24, (230, 40, 70))]):
        for k in range(n):
            a = k * 2 * math.pi / n + ring * 0.5
            px, py = x + dist * rr * math.cos(a), y + dist * rr * math.sin(a)
            pe = Image.new("RGBA", (int(rr * 1.5) + 2, int(rr * 1.5) + 2), (0, 0, 0, 0)); pd = ImageDraw.Draw(pe); cc = pe.width / 2
            pd.ellipse([cc - rx * rr, cc - ry * rr, cc + rx * rr, cc + ry * rr], fill=col + (255,), outline=(60, 4, 20, 255), width=2)
            pe = pe.rotate(-math.degrees(a) + 90, resample=Image.BICUBIC)
            dst.alpha_composite(pe, (int(px - pe.width / 2), int(py - pe.height / 2)))
    ImageDraw.Draw(dst).arc([x - rr * 0.2, y - rr * 0.2, x + rr * 0.2, y + rr * 0.2], 0, 300, fill=(90, 6, 30, 255), width=3)
    ImageDraw.Draw(dst).ellipse([x - 3, y - 3, x + 3, y + 3], fill=GOLD + (255,))

# ---------- closed eyes (frame 5) ----------
EYES = [  # crop coords: eye box (x0,y0,x1,y1), lash line start/end, sag
    ((324, 135, 347, 152), (325, 146), (346, 147), 3.2),
    ((364, 129, 382, 143), (365, 138), (381, 137), 2.6),
]
SKIN = (230, 204, 232); SKIN_S = (206, 176, 214); LASH = (58, 26, 58)

def closed_eyes(ch):
    out = ch.copy()
    for (x0, y0, x1, y1), a, b, sag in EYES:
        X0, Y0, X1, Y1 = [v * S for v in (x0, y0, x1, y1)]
        m = Image.new("L", out.size, 0)
        ImageDraw.Draw(m).ellipse([X0, Y0, X1, Y1], fill=255)
        m = m.filter(ImageFilter.GaussianBlur(4))
        skin = Image.new("RGBA", out.size, SKIN + (255,))
        # soft lid shadow on the upper half
        sh = Image.new("L", out.size, 0)
        ImageDraw.Draw(sh).ellipse([X0, Y0 - (Y1 - Y0) * 0.2, X1, Y0 + (Y1 - Y0) * 0.55], fill=150)
        skin.paste(Image.new("RGBA", out.size, SKIN_S + (255,)), (0, 0), sh.filter(ImageFilter.GaussianBlur(5)))
        out.paste(skin, (0, 0), ImageChops.multiply(m, out.getchannel("A")))
        d = ImageDraw.Draw(out)
        pts = [(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t + sag * math.sin(math.pi * t)) for t in np.linspace(0, 1, 24)]
        pts = [(x * S, y * S) for x, y in pts]
        d.line(pts, fill=LASH + (255,), width=5, joint="curve")
        # lashes at the outer corner
        outer = pts[0] if a[0] < 350 else pts[-1]
        sgn = -1 if a[0] < 350 else 1
        for k in range(3):
            d.line([outer, (outer[0] + sgn * (10 + 5 * k), outer[1] + 6 + 5 * k)], fill=LASH + (255,), width=3)
    return out

# ---------- red thorn branches growing around her ----------
FACE_ZONE = (760, 180, 1170, 660)

def branch_path(start, ang, length, rng, step=7.0, curl=0.0):
    pts = [np.array(start, float)]; a = ang
    for i in range(int(length / step)):
        a += rng.normal(0, 0.06) + curl
        p = pts[-1] + step * np.array([math.cos(a), math.sin(a)])
        x0, y0, x1, y1 = FACE_ZONE
        if x0 < p[0] < x1 and y0 < p[1] < y1:
            break
        pts.append(p)
    return np.array(pts)

def thorn_branches(dst, growth, seed, roots, bloom=None, wscale=1.0, glow_a=110):
    """bloom: None (no flowers), 0..1 rose openness at fixed spots along each main branch."""
    rng = np.random.default_rng(seed)
    for ri, (sx, sy, ang, L, w0) in enumerate(roots):
        r2 = np.random.default_rng(rng.integers(1 << 30))
        full = branch_path((sx, sy), math.radians(ang), L, r2, curl=r2.uniform(-0.012, 0.012))
        main = full[:max(2, int(len(full) * growth))]
        for frac in (0.35, 0.7):
            i = int(len(full) * frac)
            if i < 2 or i >= len(main) - 1:
                continue
            t = main[i] - main[i - 1]; base_a = math.atan2(t[1], t[0])
            ka = base_a + math.radians(r2.choice([-1, 1]) * r2.uniform(30, 55))
            kid = branch_path(main[i], ka, L * 0.35 * growth, r2, curl=r2.uniform(-0.02, 0.02))
            if len(kid) > 3:
                whip(dst, kid, w0 * 0.5 * wscale, 2, thorn_every=26, glow_a=int(glow_a * 0.7))
        whip(dst, main, w0 * wscale, 3, thorn_every=32, glow_a=glow_a)
        if bloom is not None:
            for frac in (0.5, 0.92):
                i = int(len(full) * frac)
                if i < len(main):
                    x, y = main[i]
                    crimson_rose(dst, x, y, 42 if frac > 0.9 else 32, bloom, glow_a=0.45 if bloom > 0.35 else 0)

# roots: (x, y, angle deg, length, base width) - grow in from the edges, around her
ROOTS_BACK = [(0, 980, -35, 700, 18), (0, 420, -5, 560, 14), (1920, 1000, -150, 700, 18),
              (1920, 440, 182, 560, 14), (560, 1080, -78, 460, 14), (1360, 1080, -102, 460, 14)]
ROOTS_FRONT = [(0, 1080, -22, 420, 18), (1920, 1080, -158, 420, 18)]

# ---------- frames ----------
rng = np.random.default_rng(7)
HAND = (455, 182)
frames = []

def base(scale, rot, rimk, dark=1.0, halo_b=1.0, before=None):
    f = layer()
    if before:
        before(f)
    halo(f, scale, rot, halo_b)
    c = rim(char, rimk)
    if dark != 1.0:
        c = darken(c, dark)
    place(f, c, scale, rot)
    crown(f, scale, rot)
    return f, tp(HAND, scale, rot)

# F1: hand raised, whip starts to uncoil, petals begin to swirl
f, hd = base(1.0, 0.0, 1.0, 0.92)
whip(f, spiral((hd[0] + 40, hd[1] - 10), 30, 150, math.pi * 0.9, 1.15), 20, 5, rose_every=160, glow_a=120)
for k in range(9):
    a = k * 2 * math.pi / 9; r = 120 + 25 * (k % 3)
    petal(f, hd[0] + 40 + r * math.cos(a), hd[1] - 10 + r * math.sin(a) * 0.8, 12 + 3 * (k % 2), math.degrees(a) + 90)
frames.append(f)

# F2: wind-up, whip drawn back over her shoulder in a wide arc
f, hd = base(1.02, 4.0, 1.7)
whip(f, bezier([hd, (hd[0] + 260, hd[1] - 420), (760, -40), (360, 230), (300, 470)], 260), 24, 5, rose_every=200)
for k in range(6):
    petal(f, rng.uniform(380, 1500), rng.uniform(150, 420), rng.uniform(11, 16), rng.uniform(0, 180))
frames.append(f)

# F3: the swing, whip cracking across the frame on a sharp diagonal, petals scattering
f, hd = base(1.04, -5.0, 2.3)
path = bezier([hd, (1560, 380), (1300, 860), (700, 880), (330, 1000)], 260)
red_slash(f, (1540, 240), (420, 980), 140, 46)
whip(f, path, 26, 5, rose_every=220)
for k in range(14):
    t = rng.uniform(0.2, 1.0); p = path[int(t * 259)]
    petal(f, p[0] + rng.normal(0, 60), p[1] + rng.normal(0, 50), rng.uniform(11, 18), rng.uniform(0, 180))
frames.append(f)

# F4: follow-through, glowing red slash line remains, black roses bursting open around her
f, hd = base(1.05, -6.0, 2.6)
red_slash(f, (330, 900), (1620, 300), -90, 34)
whip(f, bezier([hd, (1380, 700), (1150, 900), (980, 1080)], 160), 22, 5)
for (x, y, r) in [(560, 300, 58), (430, 620, 48), (1430, 230, 52), (1480, 560, 46), (700, 820, 44), (1250, 860, 40)]:
    black_rose(f, x, y, r, burst=1.0)
    for k in range(4):
        a = rng.uniform(0, 2 * math.pi)
        petal(f, x + 1.8 * r * math.cos(a), y + 1.8 * r * math.sin(a), rng.uniform(9, 13), math.degrees(a))
frames.append(f)

# F5: darkness falls, thorn throne rising, eyes closed, red thorn branches start growing around her
def before5(L):
    darkness(L, 190); throne(L, 0.55, 210); thorn_branches(L, 0.6, 11, ROOTS_BACK, bloom=0.2)
f = layer(); before5(f)
halo(f, 1.06, 0.0, 0.8)
place(f, darken(rim(closed_eyes(char), 3.0), 0.88), 1.06, 0.0)
crown(f, 1.06, 0.0)
hd = tp(HAND, 1.06, 0.0)
whip(f, bezier([hd, (1330, 760), (1240, 980), (1180, 1080)], 140), 20, 5)
thorn_branches(f, 0.6, 12, ROOTS_FRONT, bloom=0.2)
for k in range(8):
    petal(f, rng.uniform(380, 1550), rng.uniform(170, 880), rng.uniform(10, 15), rng.uniform(0, 180))
frames.append(f)

# F6: final hold, regal look over the shoulder, whip coiled around her arm, petals drifting
f, hd = base(1.08, 3.0, 3.2, 0.95, 1.0, before=lambda L: (darkness(L, 150), throne(L, 1.0, 200), thorn_branches(L, 1.0, 11, ROOTS_BACK, bloom=1.0, wscale=0.85, glow_a=80)))
elbow = tp((410, 215), 1.08, 3.0)
coil = []
for t in np.linspace(0, 1, 240):
    p = np.array(elbow) + (np.array(hd) - np.array(elbow)) * t
    ang = t * 2 * math.pi * 3.2
    coil.append(p + np.array([0, 1]) * 26 * math.sin(ang) + np.array([1, 0]) * 10 * math.cos(ang))
coil = np.array(coil)
tail = bezier([coil[-1], (hd[0] + 160, hd[1] + 160), (hd[0] + 60, hd[1] + 380), (hd[0] + 200, 1060)], 120)
whip(f, np.concatenate([coil, tail]), 15, 4, thorn_every=30, glow_a=130)
for k in range(12):
    petal(f, rng.uniform(380, 1560), rng.uniform(170, 890), rng.uniform(10, 16), rng.uniform(0, 180))
thorn_branches(f, 1.0, 12, ROOTS_FRONT, bloom=1.0, wscale=0.85, glow_a=80)
frames.append(f)

for i, fr in enumerate(frames, 1):
    fr.save(f"{OUT}/persephone_{i}.png")

def bg():
    b = Image.new("RGBA", (W, H), (24, 16, 30, 255))
    ImageDraw.Draw(b).polygon([(0, 260), (W, 120), (W, 940), (0, 1000)], fill=(60, 30, 70, 255))
    return b
P = Image.new("RGBA", (1920, 720), (0, 0, 0, 255))
for i, fr in enumerate(frames):
    b = bg(); b.alpha_composite(fr); d = ImageDraw.Draw(b)
    d.line([(0, 420), (W, 420)], fill=(255, 255, 255, 60), width=2); d.line([(960, 0), (960, H)], fill=(255, 255, 255, 60), width=2)
    P.paste(b.resize((640, 360), Image.LANCZOS), ((i % 3) * 640, (i // 3) * 360))
P.convert("RGB").save(f"{OUT}/persephone_cutin_preview.png")
sheet = Image.new("RGBA", (W * 3, H * 2), (0, 0, 0, 0))
for i, fr in enumerate(frames):
    sheet.alpha_composite(fr, ((i % 3) * W, (i // 3) * H))
sheet.save(f"{OUT}/persephone_cutin_sheet.png")
print("ok")
