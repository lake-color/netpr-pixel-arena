"""Ryuheon ultimate cut-in, 4 frames, 1920x1080 transparent.
Character is cut out of the concept art; daggers, streaks and light are drawn in code."""
import math, os, sys
import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageChops

SRC, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
W, H = 1920, 1080
CRIM = (214, 26, 58); CRIM_L = (255, 110, 120); WHITE = (255, 236, 236)

# ---------- 1. cut out the main illustration ----------
full = cv2.imread(SRC)
img = full[0:470, 0:520].copy()
h, w = img.shape[:2]
mask = np.full((h, w), cv2.GC_BGD, np.uint8)
mask[8:468, 90:455] = cv2.GC_PR_BGD
cv2.ellipse(mask, (250, 260), (110, 190), 0, 0, 360, cv2.GC_PR_FGD, -1)
cv2.fillPoly(mask, [np.array([(110, 135), (255, 15), (420, 95), (300, 150)])], cv2.GC_PR_FGD)
for (x0, y0, x1, y1) in [(215, 160, 290, 215), (200, 220, 300, 300), (270, 380, 320, 440), (225, 300, 300, 360)]:
    mask[y0:y1, x0:x1] = cv2.GC_FGD
mask[10:90, 10:175] = cv2.GC_BGD
mask[265:320, 10:180] = cv2.GC_BGD
mask[193:266, 196:239] = cv2.GC_BGD          # leftover purple patch beside the scarf
bgd = np.zeros((1, 65)); fgd = np.zeros((1, 65))
cv2.grabCut(img, mask, None, bgd, fgd, 10, cv2.GC_INIT_WITH_MASK)
m = np.where((mask == cv2.GC_FGD) | (mask == cv2.GC_PR_FGD), 255, 0).astype(np.uint8)
n, lab, st, _ = cv2.connectedComponentsWithStats(m)
m = np.where(lab == 1 + np.argmax(st[1:, cv2.CC_STAT_AREA]), 255, 0).astype(np.uint8)
inv = 255 - m
n, lab, st, _ = cv2.connectedComponentsWithStats(inv)
for i in range(1, n):
    x, y, ww, hh, a = st[i]
    if x > 0 and y > 0 and x + ww < w and y + hh < h and a < 3000:
        m[lab == i] = 255
m = cv2.erode(m, np.ones((2, 2), np.uint8))

# recolor the held dagger (green -> crimson) for the ultimate
hsv = cv2.cvtColor(img, cv2.COLOR_BGR2HSV)
zone = np.zeros((h, w), bool); zone[295:395, 325:455] = True
green = (hsv[..., 0] > 30) & (hsv[..., 0] < 90) & (hsv[..., 1] > 60) & zone
hsv[..., 0] = np.where(green, 175, hsv[..., 0])
hsv[..., 1] = np.where(green, np.clip(hsv[..., 1].astype(int) + 30, 0, 255), hsv[..., 1])
img = cv2.cvtColor(hsv, cv2.COLOR_HSV2BGR)

rgba = cv2.cvtColor(img, cv2.COLOR_BGR2RGBA)
rgba[..., 3] = cv2.GaussianBlur(m, (3, 3), 0)
char = Image.fromarray(rgba, "RGBA")

# placement: eye (250,175 in crop) -> (960,420); scale 2.25
S = 1.5
EYE = (250, 175)
char = char.resize((int(w * S), int(h * S)), Image.LANCZOS)
char = char.filter(ImageFilter.UnsharpMask(radius=2, percent=60, threshold=2))
HAND = (960 + (348 - EYE[0]) * S, 420 + (330 - EYE[1]) * S)

def rim(ch, strength, dx=-10, dy=6, col=CRIM):
    a = ch.getchannel("A")
    shifted = ImageChops.offset(a, dx, dy)
    edge = ImageChops.subtract(a, shifted).filter(ImageFilter.GaussianBlur(3))
    edge = edge.point(lambda v: min(255, int(v * strength)))
    edge = ImageChops.multiply(edge, a)
    layer = Image.new("RGBA", ch.size, col + (0,)); layer.putalpha(edge)
    out = ch.copy(); out.alpha_composite(layer); return out

def darken(ch, k):
    r, g, b, a = ch.split()
    f = lambda v: int(v * k)
    return Image.merge("RGBA", (r.point(f), g.point(f), b.point(f), a))

def place(canvas, ch, scale=1.0, rot=0.0, shift=(0, 0)):
    c = ch
    if scale != 1.0:
        c = c.resize((int(c.width * scale), int(c.height * scale)), Image.LANCZOS)
    ex, ey = EYE[0] * S * scale, EYE[1] * S * scale
    if rot:
        c = c.rotate(rot, resample=Image.BICUBIC, center=(ex, ey))
    canvas.alpha_composite(c, (int(960 - ex + shift[0]), int(420 - ey + shift[1])))
    return (960 + (HAND[0] - 960) * scale + shift[0], 420 + (HAND[1] - 420) * scale + shift[1])

# ---------- 2. daggers, streaks, sparks ----------
def kunai_img(L):
    """Upright kunai, tip up, length L px, crimson edges."""
    hw = L * 0.13
    im = Image.new("RGBA", (int(hw * 2 + 40), int(L + 40)), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    cx, t = im.width / 2, 20
    bl = L * 0.62; by = t + bl
    blade = [(cx, t), (cx + hw, t + bl * 0.62), (cx + hw * 0.3, by), (cx - hw * 0.3, by), (cx - hw, t + bl * 0.62)]
    glow = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ImageDraw.Draw(glow).polygon(blade, fill=CRIM + (230,))
    im.alpha_composite(glow.filter(ImageFilter.GaussianBlur(L * 0.05)))
    d.polygon(blade, fill=(18, 12, 20, 255))
    inner = [(cx, t + L * 0.03), (cx + hw * 0.75, t + bl * 0.62), (cx + hw * 0.15, by - 3), (cx - hw * 0.15, by - 3), (cx - hw * 0.75, t + bl * 0.62)]
    d.polygon(inner, fill=(40, 34, 50, 255))
    d.polygon([(cx, t + L * 0.03), (cx + hw * 0.75, t + bl * 0.62), (cx, by - 3)], fill=(84, 76, 98, 255))
    lw = max(2, int(L * 0.018))
    d.line([(cx, t + 2), (cx - hw + 2, t + bl * 0.62)], fill=CRIM_L + (255,), width=lw)
    d.line([(cx, t + 2), (cx + hw - 2, t + bl * 0.62)], fill=CRIM_L + (255,), width=lw)
    hy1 = by + L * 0.24
    d.polygon([(cx - hw * 0.35, by), (cx + hw * 0.35, by), (cx + hw * 0.28, hy1), (cx - hw * 0.28, hy1)], fill=(24, 20, 30, 255))
    rr = L * 0.07; ry = hy1 + rr
    d.ellipse([cx - rr, ry - rr, cx + rr, ry + rr], outline=(84, 76, 98, 255), width=max(2, int(L * 0.025)))
    return im

def streak(layer, x, y, ang, length, width, alpha=1.0):
    """Tapered crimson streak trailing behind (x,y), opposite to direction ang."""
    bx, by = -math.cos(ang), -math.sin(ang)
    px, py = -by, bx
    pts = [(x + px * width / 2, y + py * width / 2), (x + bx * length, y + by * length), (x - px * width / 2, y - py * width / 2)]
    g = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    ImageDraw.Draw(g).polygon(pts, fill=CRIM + (int(200 * alpha),))
    layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(width * 0.35)))
    c = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    core = [(x + px * width * 0.07, y + py * width * 0.07), (x + bx * length * 0.55, y + by * length * 0.55),
            (x - px * width * 0.07, y - py * width * 0.07)]
    ImageDraw.Draw(c).polygon(core, fill=CRIM_L + (int(200 * alpha),))
    layer.alpha_composite(c)

def dagger(layer, x, y, ang, L, trail=0.0):
    if trail > 0:
        streak(layer, x, y, ang, L * trail, L * 0.28)
    k = kunai_img(L)
    # kunai_img tip points up (-90deg); rotate so tip points along ang
    rot = -math.degrees(ang) - 90
    k = k.rotate(rot, resample=Image.BICUBIC, expand=True)
    layer.alpha_composite(k, (int(x - k.width / 2), int(y - k.height / 2)))

def sparkle(layer, x, y, r, rot=0.0):
    pts = []
    for i in range(8):
        a = rot + i * math.pi / 4
        rr = r if i % 2 == 0 else r * 0.2
        pts.append((x + rr * math.cos(a), y + rr * math.sin(a)))
    g = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    ImageDraw.Draw(g).polygon(pts, fill=CRIM + (220,))
    layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(r * 0.3)))
    d = ImageDraw.Draw(layer)
    d.polygon([(x + (p[0] - x) * 0.6, y + (p[1] - y) * 0.6) for p in pts], fill=WHITE + (255,))

def speed_lines(layer, n, seed, alpha):
    """Thin crimson motion lines behind the character, along the throw direction."""
    rng = np.random.default_rng(seed)
    g = Image.new("RGBA", layer.size, (0, 0, 0, 0)); d = ImageDraw.Draw(g)
    for _ in range(n):
        y = rng.uniform(150, 950); x = rng.uniform(250, 1500); L = rng.uniform(150, 420)
        d.line([(x, y), (x + L, y - L * 0.12)], fill=CRIM + (int(rng.uniform(80, 180) * alpha),), width=int(rng.uniform(2, 6)))
    layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(1)))

# ---------- 3. frames ----------
def arc_poly(cx, cy, R, a0, a1, thick, n=60):
    outer, inner = [], []
    for i in range(n + 1):
        t = i / n; a = a0 + (a1 - a0) * t
        p = math.sin(math.pi * t ** 0.6) ** 0.9
        outer.append((cx + (R + thick * p / 2) * math.cos(a), cy + (R + thick * p / 2) * math.sin(a)))
        inner.append((cx + (R - thick * p / 2) * math.cos(a), cy + (R - thick * p / 2) * math.sin(a)))
    return outer + inner[::-1]

def flash(layer, x, y, r):
    g = Image.new("RGBA", layer.size, (0, 0, 0, 0)); d = ImageDraw.Draw(g)
    d.ellipse([x - r, y - r, x + r, y + r], fill=CRIM + (200,))
    layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(r * 0.45)))
    sparkle(layer, x, y, r * 1.1, 0.15)
    sparkle(layer, x, y, r * 0.6, 0.15 + math.pi / 4)

def held_fan(layer, hand, base_ang, spread, L, glint):
    for i in range(4):
        a = math.radians(base_ang + (i - 1.5) * spread)
        x = hand[0] + 55 * math.cos(a); y = hand[1] + 55 * math.sin(a)
        dagger(layer, x, y, a, L)
        if glint and i % 2 == 0:
            sparkle(layer, x + 40 * math.cos(a), y + 40 * math.sin(a), 16, 0.3)

rng = np.random.default_rng(3)
frames = []
FAN = [-55, -40, -25, -12, 0, 14, 28]

# F1 standing still, daggers fanned at chest height, small glints
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
hand = place(f, rim(darken(char, 0.85), 1.2))
held_fan(f, (hand[0] - 10, hand[1] - 20), -60, 16, 110, True)
frames.append(f)

# F2 twist away, arm pulled back behind the shoulder, blades glint
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
speed_lines(f, 8, 1, 0.4)
hand = place(f, rim(char, 1.8), rot=7, shift=(-60, 8))
back = (hand[0] - 250, hand[1] - 230)
held_fan(f, back, -150, 14, 110, True)
sparkle(f, back[0] - 30, back[1] - 40, 30, 0.4)
frames.append(f)

# F3 arm whips forward: curved crimson motion trail from behind the shoulder to the front
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
speed_lines(f, 16, 2, 0.6)
hand = place(f, rim(char, 2.2), rot=2, shift=(-10, 0))
cx, cy = hand[0] + 40, hand[1] - 140
g = Image.new("RGBA", (W, H), (0, 0, 0, 0))
ImageDraw.Draw(g).polygon(arc_poly(cx, cy, 190, math.radians(-100), math.radians(40), 60), fill=CRIM + (210,))
f.alpha_composite(g.filter(ImageFilter.GaussianBlur(10)))
c = Image.new("RGBA", (W, H), (0, 0, 0, 0))
ImageDraw.Draw(c).polygon(arc_poly(cx, cy, 192, math.radians(-70), math.radians(35), 16), fill=CRIM_L + (230,))
f.alpha_composite(c)
tip = (cx + 192 * math.cos(math.radians(40)), cy + 192 * math.sin(math.radians(40)))
held_fan(f, tip, 60, 12, 110, False)
frames.append(f)

# F4 release (key): fan of daggers leaves the hand, bright flash at fingertips
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
speed_lines(f, 24, 3, 0.85)
hand = place(f, rim(char, 2.6), scale=1.03, rot=-4, shift=(30, 0))
for i, a in enumerate(FAN):
    ang = math.radians(a)
    dist = 130 + 55 * (i % 3)
    dagger(f, hand[0] + dist * math.cos(ang), hand[1] + dist * math.sin(ang), ang, 130 + 20 * (i % 2), trail=1.4)
flash(f, hand[0] + 20, hand[1] - 5, 70)
frames.append(f)

# F5 follow-through: daggers further out and larger
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
speed_lines(f, 30, 4, 1.0)
hand = place(f, rim(char, 3.0), scale=1.06, rot=-6, shift=(55, 0))
for i, a in enumerate(FAN):
    ang = math.radians(a)
    dist = 360 + 150 * ((i * 2) % 3)
    x, y = hand[0] + dist * math.cos(ang) * 0.85, hand[1] + dist * math.sin(ang) * 1.25
    dagger(f, x, y, ang + math.radians(rng.uniform(-6, 6)), 190 + 60 * ((i * 2) % 3), trail=1.2)
for _ in range(8):
    sparkle(f, rng.uniform(1000, 1850), rng.uniform(150, 1000), rng.uniform(12, 28), rng.uniform(0, 1))
frames.append(f)

# F6 final hold: huge blades rushing past fill the edges, one eye glints
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
speed_lines(f, 34, 5, 1.0)
place(f, rim(char, 3.2), scale=1.08, rot=-6, shift=(70, 0))
# kept inside the safe box (x 320-1600, y 160-900) so the cut-in band does not crop them
edge_blades = [(560, 300, -150, 260), (520, 560, 180, 280), (580, 790, 150, 260),
               (1370, 290, -30, 280), (1420, 560, 5, 300), (1360, 800, 35, 280), (790, 820, 125, 220)]
for x, y, a, L in edge_blades:
    ang = math.radians(a)
    dagger(f, x, y, ang, L, trail=1.3)
# eye glint: right eye (crop ~ (268,176)) after scale 1.08 / rot -6 / shift 70
ex = 960 + (268 - EYE[0]) * S * 1.08 + 70; ey = 420 + (176 - EYE[1]) * S * 1.08
ang = math.radians(6); dx, dy = ex - 960 - 70, ey - 420
gx = 960 + 70 + dx * math.cos(ang) - dy * math.sin(ang); gy = 420 + dx * math.sin(ang) + dy * math.cos(ang)
gx, gy = 1108, 378  # measured on the rendered frame: right eye
flash(f, gx, gy, 26)
GLINT = (gx, gy)
frames.append(f)

for i, fr in enumerate(frames, 1):
    fr.save(f"{OUT}/ryuheon_{i}.png")

def bg():
    b = Image.new("RGBA", (W, H), (26, 20, 34, 255))
    ImageDraw.Draw(b).polygon([(0, 260), (W, 120), (W, 940), (0, 1000)], fill=(60, 16, 30, 255))
    return b
P = Image.new("RGBA", (1920, 720), (0, 0, 0, 255))
for i, fr in enumerate(frames):
    b = bg(); b.alpha_composite(fr)
    d = ImageDraw.Draw(b)
    d.rectangle([320, 160, 1600, 900], outline=(255, 255, 255, 90), width=4)
    d.line([(0, 420), (W, 420)], fill=(255, 255, 255, 60), width=2)
    P.paste(b.resize((640, 360), Image.LANCZOS), ((i % 3) * 640, (i // 3) * 360))
P.convert("RGB").save(f"{OUT}/ryuheon_cutin_preview.png")
print("ok")
