"""Nova ultimate cut-in, 6 frames, 1920x1080 transparent.
Character is cut out of the concept sheet; the tactical lens, reticle/HUD, shards and light are drawn in code."""
import math, os, sys
import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageChops

SRC, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
W, H = 1920, 1080
VIO = (150, 80, 255); VIO_L = (206, 172, 255); VIO_D = (70, 30, 140); WHITE = (250, 246, 255)

# ---------- 1. cut out ----------
img = cv2.imread(SRC)[0:380, 0:420].copy()
h, w = img.shape[:2]
mask = np.full((h, w), cv2.GC_BGD, np.uint8)
mask[8:375, 88:408] = cv2.GC_PR_BGD
cv2.ellipse(mask, (235, 200), (95, 170), 0, 0, 360, cv2.GC_PR_FGD, -1)
for r in [(190, 110, 270, 170), (205, 180, 295, 250), (220, 295, 285, 350), (140, 90, 185, 200), (330, 255, 370, 280), (250, 190, 320, 215)]:
    mask[r[1]:r[3], r[0]:r[2]] = cv2.GC_FGD
mask[5:80, 5:175] = cv2.GC_BGD
mask[290:318, 300:360] = cv2.GC_BGD         # purple patch under the rifle
mask[310:320, 360:392] = cv2.GC_BGD
mask[300:346, 230:250] = cv2.GC_BGD         # gap between the boots
cv2.fillPoly(mask, [np.array([(310, 170), (405, 170), (405, 272), (372, 262), (345, 252), (322, 236), (322, 210), (310, 195)])], cv2.GC_BGD)  # sky above the rifle
# remove the white quote text that overlaps the cape
zone = np.zeros((h, w), np.uint8); zone[220:266, 84:160] = 1
hsv = cv2.cvtColor(img, cv2.COLOR_BGR2HSV)
text = ((hsv[..., 2] > 140) & (hsv[..., 1] < 90) & (zone == 1)).astype(np.uint8) * 255
text = cv2.dilate(text, np.ones((3, 3), np.uint8))
img = cv2.inpaint(img, text, 4, cv2.INPAINT_TELEA)
bgd = np.zeros((1, 65)); fgd = np.zeros((1, 65))
cv2.grabCut(img, mask, None, bgd, fgd, 10, cv2.GC_INIT_WITH_MASK)
m = np.where((mask == 1) | (mask == 3), 255, 0).astype(np.uint8)
n, lab, st, _ = cv2.connectedComponentsWithStats(m)
m = np.where(lab == 1 + np.argmax(st[1:, 4]), 255, 0).astype(np.uint8)
inv = 255 - m
n, lab, st, _ = cv2.connectedComponentsWithStats(inv)
for i in range(1, n):
    x, y, ww, hh, a = st[i]
    if x > 0 and y > 0 and x + ww < w and y + hh < h and a < 120:
        m[lab == i] = 255
m = cv2.erode(m, np.ones((2, 2), np.uint8))
rgba = cv2.cvtColor(img, cv2.COLOR_BGR2RGBA); rgba[..., 3] = cv2.GaussianBlur(m, (3, 3), 0)
char0 = Image.fromarray(rgba, "RGBA")

# placement: face center (232,138) -> (960,420); hair top y~25 -> y~180
S = 2.12
EYE = (232, 138)        # anchor
LENS_EYE = (207, 137)   # her right eye (viewer's left)
HINGE = (180, 112)      # temple, where the lens device is mounted
char = char0.resize((int(w * S), int(h * S)), Image.LANCZOS).filter(ImageFilter.UnsharpMask(2, 60, 2))

def tp(p, scale=1.0, rot=0.0, shift=(0, 0)):
    """crop point -> screen point, matching place()."""
    dx, dy = (p[0] - EYE[0]) * S * scale, (p[1] - EYE[1]) * S * scale
    t = math.radians(rot)
    x = dx * math.cos(t) + dy * math.sin(t); y = -dx * math.sin(t) + dy * math.cos(t)
    return (960 + x + shift[0], 420 + y + shift[1])

def place(canvas, ch, scale=1.0, rot=0.0, shift=(0, 0)):
    c = ch
    if scale != 1.0:
        c = c.resize((int(c.width * scale), int(c.height * scale)), Image.LANCZOS)
    ex, ey = EYE[0] * S * scale, EYE[1] * S * scale
    if rot:
        c = c.rotate(rot, resample=Image.BICUBIC, center=(ex, ey))
    canvas.alpha_composite(c, (int(round(960 - ex + shift[0])), int(round(420 - ey + shift[1]))))

def rim(ch, strength, dx=10, dy=6, col=VIO):
    a = ch.getchannel("A")
    edge = ImageChops.subtract(a, ImageChops.offset(a, dx, dy)).filter(ImageFilter.GaussianBlur(3))
    edge = ImageChops.multiply(edge.point(lambda v: min(255, int(v * strength))), a)
    layer = Image.new("RGBA", ch.size, col + (0,)); layer.putalpha(edge)
    out = ch.copy(); out.alpha_composite(layer); return out

def darken(ch, k):
    r, g, b, a = ch.split(); f = lambda v: int(v * k)
    return Image.merge("RGBA", (r.point(f), g.point(f), b.point(f), a))

def glow_shape(layer, draw_fn, col, blur, alpha=220):
    g = Image.new("RGBA", layer.size, (0, 0, 0, 0)); draw_fn(ImageDraw.Draw(g), col + (alpha,))
    layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(blur)))

def sparkle(layer, x, y, r, rot=0.0, col=VIO):
    pts = [(x + (r if i % 2 == 0 else r * 0.2) * math.cos(rot + i * math.pi / 4),
            y + (r if i % 2 == 0 else r * 0.2) * math.sin(rot + i * math.pi / 4)) for i in range(8)]
    glow_shape(layer, lambda d, c: d.polygon(pts, fill=c), col, r * 0.35)
    ImageDraw.Draw(layer).polygon([(x + (p[0] - x) * 0.6, y + (p[1] - y) * 0.6) for p in pts], fill=WHITE + (255,))

def flash(layer, x, y, r):
    glow_shape(layer, lambda d, c: d.ellipse([x - r, y - r, x + r, y + r], fill=c), VIO, r * 0.45, 210)
    sparkle(layer, x, y, r * 1.2, 0.1); sparkle(layer, x, y, r * 0.65, 0.1 + math.pi / 4)

def shard(layer, x, y, ang, L, wdt, alpha=1.0):
    """Thin light shard pointing along ang, centred at (x,y)."""
    ux, uy = math.cos(ang), math.sin(ang); px, py = -uy, ux
    pts = [(x + ux * L / 2, y + uy * L / 2), (x + px * wdt / 2, y + py * wdt / 2),
           (x - ux * L / 2, y - uy * L / 2), (x - px * wdt / 2, y - py * wdt / 2)]
    glow_shape(layer, lambda d, c: d.polygon(pts, fill=c), VIO, wdt * 0.9, int(200 * alpha))
    core = [(x + (p[0] - x) * 0.55, y + (p[1] - y) * 0.55) for p in pts]
    ImageDraw.Draw(layer).polygon(pts, fill=VIO_L + (int(230 * alpha),))
    ImageDraw.Draw(layer).polygon(core, fill=WHITE + (int(255 * alpha),))

def speed_lines(layer, n, seed, alpha):
    rng = np.random.default_rng(seed)
    g = Image.new("RGBA", layer.size, (0, 0, 0, 0)); d = ImageDraw.Draw(g)
    for _ in range(n):
        y = rng.uniform(170, 890); x = rng.uniform(330, 1400); L = rng.uniform(120, 360)
        d.line([(x, y), (x + L, y - L * 0.1)], fill=VIO + (int(rng.uniform(70, 170) * alpha),), width=int(rng.uniform(2, 5)))
    layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(1)))

# ---------- 2. tactical lens ----------
def lens(layer, flip, scale, rot, shift, power=0.0, lock=False, rng=None):
    """flip: 0 folded up at the temple .. 1 down over the eye. power: 0 off .. 1 fully lit."""
    hx, hy = tp(HINGE, scale, rot, shift)
    ex, ey = tp(LENS_EYE, scale, rot, shift)
    R = 21 * S * scale
    # lens centre swings from above the hinge (folded) to the eye (down)
    up = (hx + 0.35 * (ex - hx), hy - 1.15 * R)
    cx = up[0] + (ex - up[0]) * flip; cy = up[1] + (ey - up[1]) * flip
    squash = 0.32 + 0.68 * flip                      # seen edge-on when folded
    tilt = -25 * (1 - flip)
    # mount arm from hinge to the lens rim
    d = ImageDraw.Draw(layer)
    d.line([(hx, hy), (cx - R * 0.85, cy)], fill=(30, 26, 44, 255), width=int(9 * scale))
    d.line([(hx, hy), (cx - R * 0.85, cy)], fill=(90, 80, 120, 255), width=int(3 * scale))
    # temple housing
    hw = 16 * scale
    d.rounded_rectangle([hx - hw * 1.3, hy - hw, hx + hw * 0.6, hy + hw], radius=int(5 * scale), fill=(26, 22, 38, 255), outline=(110, 96, 150, 255), width=int(3 * scale))
    d.ellipse([hx - 5 * scale, hy - 5 * scale, hx + 5 * scale, hy + 5 * scale], fill=VIO_L + (255,) if power > 0 else (90, 80, 120, 255))
    # lens body drawn on its own layer so it can be squashed and tilted
    sz = int(R * 2.8)
    L = Image.new("RGBA", (sz, sz), (0, 0, 0, 0)); ld = ImageDraw.Draw(L); c0 = sz / 2
    if power > 0:
        g = Image.new("RGBA", (sz, sz), (0, 0, 0, 0))
        ImageDraw.Draw(g).ellipse([c0 - R * 1.15, c0 - R * 1.15, c0 + R * 1.15, c0 + R * 1.15], fill=VIO + (int(200 * power),))
        L.alpha_composite(g.filter(ImageFilter.GaussianBlur(R * 0.25)))
    ld.ellipse([c0 - R, c0 - R, c0 + R, c0 + R], fill=(24, 20, 34, 255))
    glass_a = int(90 + 80 * power)
    ld.ellipse([c0 - R * 0.8, c0 - R * 0.8, c0 + R * 0.8, c0 + R * 0.8], fill=(60 + int(60 * power), 40, 120 + int(100 * power), glass_a))
    ld.arc([c0 - R * 0.92, c0 - R * 0.92, c0 + R * 0.92, c0 + R * 0.92], 200, 340, fill=(140, 126, 180, 255), width=max(2, int(R * 0.08)))
    ld.chord([c0 - R * 0.62, c0 - R * 0.7, c0 + R * 0.1, c0 - R * 0.05], 180, 300, fill=(255, 255, 255, 70))   # glass highlight
    if power > 0.3:
        a = int(255 * min(1, power))
        col = WHITE + (a,) if lock else VIO_L + (a,)
        r1, r2 = R * 0.42, R * 0.7
        lw = max(2, int(R * 0.05))
        ld.ellipse([c0 - r1, c0 - r1, c0 + r1, c0 + r1], outline=col, width=lw)
        for k in range(4):
            an = k * math.pi / 2
            ld.line([(c0 + r1 * 0.5 * math.cos(an), c0 + r1 * 0.5 * math.sin(an)), (c0 + r2 * math.cos(an), c0 + r2 * math.sin(an))], fill=col, width=lw)
        ld.ellipse([c0 - lw, c0 - lw, c0 + lw, c0 + lw], fill=(255, 80, 120, a) if lock else col)
        # HUD data lines
        for k in range(3):
            y = c0 + R * (0.12 + 0.13 * k); x0 = c0 + R * 0.18
            ld.line([(x0, y), (x0 + R * (0.38 - 0.08 * k), y)], fill=VIO_L + (int(a * 0.8),), width=max(1, lw // 2))
        if lock:
            for k in range(4):
                an = math.pi / 4 + k * math.pi / 2; rr = R * 0.55
                ld.line([(c0 + rr * math.cos(an), c0 + rr * math.sin(an)), (c0 + R * 0.75 * math.cos(an), c0 + R * 0.75 * math.sin(an))], fill=(255, 80, 120, a), width=lw)
    ld.ellipse([c0 - R, c0 - R, c0 + R, c0 + R], outline=(130, 116, 170, 255), width=max(2, int(R * 0.1)))
    L = L.resize((sz, max(1, int(sz * squash))), Image.LANCZOS).rotate(tilt - rot, resample=Image.BICUBIC, expand=True)
    layer.alpha_composite(L, (int(cx - L.width / 2), int(cy - L.height / 2)))
    return (cx, cy, R)

# ---------- 3. frames ----------
rng = np.random.default_rng(5)
frames = []

# F1 calm, lens folded at the temple, rifle on the shoulder
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
T = dict(scale=1.0, rot=0.0, shift=(0, 0))
place(f, rim(darken(char, 0.82), 1.0), **T)
lens(f, 0.0, **T)
frames.append(f)

# F2 lens starts to flip down, tiny white spark at the hinge
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
place(f, rim(char, 1.4), **T)
lens(f, 0.45, **T)
hx, hy = tp(HINGE, **T); sparkle(f, hx - 6, hy - 4, 22, 0.3, (200, 190, 255))
frames.append(f)

# F3 lens snaps down over the eye, white-violet flash at the rim
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
T = dict(scale=1.01, rot=1.5, shift=(-6, -4))
speed_lines(f, 8, 1, 0.4)
place(f, rim(char, 1.9), **T)
cx, cy, R = lens(f, 1.0, **T, power=0.2)
flash(f, cx + R * 0.8, cy - R * 0.6, 38)
frames.append(f)

# F4 lens powers on: reticle + HUD, shards burst outward
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
T = dict(scale=1.02, rot=0.0, shift=(0, 0))
speed_lines(f, 14, 2, 0.6)
place(f, rim(char, 2.4), **T)
cx, cy, R = lens(f, 1.0, **T, power=1.0)
for k in range(12):
    an = k * 2 * math.pi / 12 + rng.uniform(-0.15, 0.15)
    dist = R * rng.uniform(1.6, 2.6)
    shard(f, cx + dist * math.cos(an), cy + dist * math.sin(an), an, rng.uniform(40, 80), rng.uniform(7, 11))
frames.append(f)

# F5 rifle swings up toward the lens, stronger rim, shards streak past
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
T = dict(scale=1.05, rot=-5.0, shift=(20, -6))
speed_lines(f, 26, 3, 0.9)
place(f, rim(char, 3.0), **T)
cx, cy, R = lens(f, 1.0, **T, power=1.0)
for k in range(10):
    x = rng.uniform(380, 1560); y = rng.uniform(200, 880)
    if abs(x - cx) < 160 and abs(y - cy) < 160:
        continue
    shard(f, x, y, math.radians(-8 + rng.uniform(-4, 4)), rng.uniform(90, 170), rng.uniform(7, 12), 0.9)
frames.append(f)

# F6 final hold: cold stare through the locked lens, big shards flying past the camera
f = Image.new("RGBA", (W, H), (0, 0, 0, 0))
T = dict(scale=1.08, rot=-6.0, shift=(30, -8))
speed_lines(f, 32, 4, 1.0)
place(f, rim(char, 3.4), **T)
cx, cy, R = lens(f, 1.0, **T, power=1.0, lock=True)
flash(f, cx, cy, 30)
# all inside the safe box (x 320-1600, y 160-900)
big = [(540, 280, -20, 240, 26), (510, 530, 10, 280, 30), (580, 790, 25, 220, 24),
       (1380, 270, -160, 260, 28), (1420, 540, 175, 290, 30), (1360, 800, 160, 230, 24), (820, 820, 95, 160, 20)]
for x, y, a, L, wd in big:
    shard(f, x, y, math.radians(a), L, wd)
for _ in range(6):
    sparkle(f, rng.uniform(400, 1550), rng.uniform(200, 880), rng.uniform(10, 22), rng.uniform(0, 1))
frames.append(f)

for i, fr in enumerate(frames, 1):
    fr.save(f"{OUT}/nova_{i}.png")

def bg():
    b = Image.new("RGBA", (W, H), (22, 18, 36, 255))
    ImageDraw.Draw(b).polygon([(0, 260), (W, 120), (W, 940), (0, 1000)], fill=(44, 26, 84, 255))
    return b
P = Image.new("RGBA", (1920, 720), (0, 0, 0, 255))
for i, fr in enumerate(frames):
    b = bg(); b.alpha_composite(fr); d = ImageDraw.Draw(b)
    d.rectangle([320, 160, 1600, 900], outline=(255, 255, 255, 90), width=4)
    d.line([(0, 420), (W, 420)], fill=(255, 255, 255, 60), width=2)
    P.paste(b.resize((640, 360), Image.LANCZOS), ((i % 3) * 640, (i // 3) * 360))
P.convert("RGB").save(f"{OUT}/nova_cutin_preview.png")
print("ok")
