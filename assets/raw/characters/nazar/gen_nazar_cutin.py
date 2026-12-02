"""Nazar ultimate cut-in, 6 frames, 1920x1080.
Source: nazar_cutin_sheet.png, 2x3 grid of cells (CELLS, read left to right, top to bottom).
Each cell is scaled to 1080 tall and centred;
the sides are filled with a blurred, lighter copy of the same cell, blended in with a soft edge.
The outer ends fade to transparent so the band colour shows through.
Usage: python gen_nazar_cutin.py nazar_cutin_sheet.png <out dir>"""
import os, sys
import numpy as np
from PIL import Image, ImageFilter, ImageEnhance

SRC, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
W, H = 1920, 1080
FEATHER = 140    # soft edge between the cell and the filled sides
END_FADE = 160   # outer ends fade to transparent

sheet = Image.open(SRC).convert("RGB")
# (left, top, right, bottom) of each cell, inside the dark grid lines
XS = [(3, 607), (619, 1220)]
YS = [(3, 422), (434, 852), (864, 1281)]
CELLS = [(x0, y0, x1, y1) for y0, y1 in YS for x0, x1 in XS]
CELLS = CELLS[:5]  # 6th cell (wide shot after the eye close-up) is dropped: it jumps back out and is held to the end

x = np.arange(W, dtype=np.float32)
ends = np.clip(np.minimum(x, W - 1 - x) / END_FADE, 0, 1)
alpha = Image.fromarray((np.tile(ends, (H, 1)) * 255).astype(np.uint8))

for i, box in enumerate(CELLS):
    cell = sheet.crop(box)
    cw = round(cell.width * H / cell.height)  # width once scaled to 1080 tall
    left = (W - cw) // 2
    # horizontal blend mask for the centre cell (1 inside, fading to 0 at its left/right edges)
    inner = np.clip(np.minimum(x - left, left + cw - x) / FEATHER, 0, 1)
    inner = inner * inner * (3 - 2 * inner)
    centre_mask = Image.fromarray((np.tile(inner, (H, 1)) * 255).astype(np.uint8))
    # sides: the cell mirrored outwards past its left/right edges, heavily blurred and washed lighter
    big = cell.resize((cw, H), Image.LANCZOS)
    side = Image.new("RGB", (W, H))
    side.paste(big, (left, 0))
    side.paste(big.transpose(Image.FLIP_LEFT_RIGHT), (left - cw, 0))
    side.paste(big.transpose(Image.FLIP_LEFT_RIGHT), (left + cw, 0))
    side = side.filter(ImageFilter.GaussianBlur(45))
    side = ImageEnhance.Brightness(side).enhance(1.15)
    side = Image.blend(side, Image.new("RGB", (W, H), (160, 140, 225)), 0.3)
    frame = side.copy()
    full = Image.new("RGB", (W, H)); full.paste(big, (left, 0))
    frame = Image.composite(full, frame, centre_mask)
    frame.putalpha(alpha)
    frame.save(f"{OUT}/{i + 1}.png")

prev = Image.new("RGB", (W // 2 * 2, H // 2 * 3), (0, 0, 0))
for i in range(len(CELLS)):
    f = Image.open(f"{OUT}/{i + 1}.png").convert("RGB").resize((W // 2, H // 2))
    prev.paste(f, ((i % 2) * W // 2, (i // 2) * H // 2))
prev.save(os.path.join(os.path.dirname(os.path.abspath(SRC)), "nazar_cutin_preview.png"))
print("ok")
