# 캐릭터 소개 일러스트: 5인 갤러리 그림(character_illust_gallery.png)을 칸별로 4:5로 잘라
# assets/characters/<id>/illust.png (832 x 1040) 로 저장한다.
# 실행: python assets/raw/drafts/07_character_illust_gallery/gen_character_illust.py  (프로젝트 폴더에서)
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SIZE = (832, 1040)  # 4:5


def top_panel(x0, x1, y):
    # 위 줄 칸(세로로 긴 칸)에서 얼굴 쪽 4:5 만큼
    return (x0, y, x1, y + round((x1 - x0) * 5 / 4))


# 갤러리 칸 배치: 위 3칸(x 0-370 / 378-746 / 752-1121, y 0-696), 아래 2칸(x 0-557 / 564-1121, y 704-1401)
BOXES = {
    "nazar": top_panel(2, 369, 0),           # 위 왼쪽: 눈 가린 은발
    "nova": top_panel(380, 745, 20),         # 위 가운데: 붉은 머리 저격
    "persephone": top_panel(754, 1119, 0),   # 위 오른쪽: 장미
    "ryuheon": (2, 705, 556, 1400),          # 아래 왼쪽: 삿갓
    "oscar_crucia": (566, 705, 1119, 1400),  # 아래 오른쪽: 가시관
}

src = Image.open(HERE / "character_illust_gallery.png").convert("RGB")
for cid, box in BOXES.items():
    out = ROOT / "assets" / "characters" / cid / "illust.png"
    src.crop(box).resize(SIZE, Image.LANCZOS).save(out, optimize=True)
    print(cid, box, "->", out.relative_to(ROOT))
