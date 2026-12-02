"""Ultimate cut-in frames (1920x1080) from a keyframe sheet, for nova / persephone / ryuheon.
Source: assets/raw/<id>/<id>_cutin_sheet.png, cells read left to right, top to bottom (CELLS below).
Each cell is scaled to 1080 tall and centred.
 - wider than 16:9 (nova): the sides are cropped off.
 - narrower (persephone, ryuheon): the sides are filled with a blurred, lighter copy of the same cell,
   blended in with a soft edge (same as gen_nazar_cutin.py / gen_oscar_crucia_cutin.py).
The outer ends fade to transparent so the band colour shows through.
Usage: python gen_cutin_from_sheet.py <id> <out dir>
Writes <out dir>/1.png ... and assets/raw/<id>/<id>_cutin_preview.png."""
import os, sys
import numpy as np
from PIL import Image, ImageFilter, ImageEnhance

W, H = 1920, 1080
FEATHER = 140    # soft edge between the cell and the filled sides
END_FADE = 160   # outer ends fade to transparent


def grid(xs, ys):
    return [(x0, y0, x1, y1) for y0, y1 in ys for x0, x1 in xs]


# (left, top, right, bottom) of each cell, inside the dark grid lines; preview columns
SHEETS = {
    "nova": (grid([(3, 766), (771, 1533)], [(3, 338), (344, 678), (685, 1020)]), 2),
    "persephone": (grid([(0, 556), (560, 1112), (1116, 1672)], [(0, 468), (472, 941)]), 3),
    "ryuheon": (grid([(3, 508), (516, 1020), (1028, 1533)], [(3, 507), (518, 1022)]), 3),
}

ID, OUT = sys.argv[1], sys.argv[2]
CELLS, PREV_COLS = SHEETS[ID]
RAW = os.path.join(os.path.dirname(os.path.abspath(__file__)), ID)
os.makedirs(OUT, exist_ok=True)
sheet = Image.open(os.path.join(RAW, f"{ID}_cutin_sheet.png")).convert("RGB")

x = np.arange(W, dtype=np.float32)
ends = np.clip(np.minimum(x, W - 1 - x) / END_FADE, 0, 1)
alpha = Image.fromarray((np.tile(ends, (H, 1)) * 255).astype(np.uint8))

for i, box in enumerate(CELLS):
    cell = sheet.crop(box)
    cw = round(cell.width * H / cell.height)  # width once scaled to 1080 tall
    big = cell.resize((cw, H), Image.LANCZOS)
    left = (W - cw) // 2
    if cw >= W:  # wide cell: crop the sides
        frame = big.crop((-left, 0, -left + W, H))
    else:
        # horizontal blend mask for the centre cell (1 inside, fading to 0 at its left/right edges)
        inner = np.clip(np.minimum(x - left, left + cw - x) / FEATHER, 0, 1)
        inner = inner * inner * (3 - 2 * inner)
        centre_mask = Image.fromarray((np.tile(inner, (H, 1)) * 255).astype(np.uint8))
        # sides: the cell mirrored outwards past its left/right edges, heavily blurred and washed lighter
        side = Image.new("RGB", (W, H))
        side.paste(big, (left, 0))
        side.paste(big.transpose(Image.FLIP_LEFT_RIGHT), (left - cw, 0))
        side.paste(big.transpose(Image.FLIP_LEFT_RIGHT), (left + cw, 0))
        side = side.filter(ImageFilter.GaussianBlur(45))
        side = ImageEnhance.Brightness(side).enhance(1.15)
        side = Image.blend(side, Image.new("RGB", (W, H), (160, 140, 225)), 0.3)
        full = Image.new("RGB", (W, H)); full.paste(big, (left, 0))
        frame = Image.composite(full, side, centre_mask)
    frame.putalpha(alpha)
    frame.save(f"{OUT}/{i + 1}.png")

rows = (len(CELLS) + PREV_COLS - 1) // PREV_COLS
prev = Image.new("RGB", (W // 2 * PREV_COLS, H // 2 * rows), (0, 0, 0))
for i in range(len(CELLS)):
    f = Image.open(f"{OUT}/{i + 1}.png").convert("RGB").resize((W // 2, H // 2))
    prev.paste(f, ((i % PREV_COLS) * W // 2, (i // PREV_COLS) * H // 2))
prev.save(os.path.join(RAW, f"{ID}_cutin_preview.png"))
print(ID, len(CELLS), "ok")
