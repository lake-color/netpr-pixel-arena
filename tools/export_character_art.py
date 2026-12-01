"""캐릭터 원본 시트(assets/raw/<id>/<id>_64.png + .json) → 게임이 읽는 파일(assets/characters/<id>/).

게임은 raw/ 를 읽지 않는다. 원본 시트를 고치면 이 스크립트를 다시 돌려 내보낸다.

    python tools/export_character_art.py            # 시트가 있는 캐릭터 전부
    python tools/export_character_art.py nova       # 한 캐릭터만

내보내는 것 (칸 = 64×64, 여러 프레임은 가로로 이어 붙인 한 줄):
    characters/<id>/motion/<facing>_<motion>.png   동작 (back = 내 캐릭터, front = 상대)
    characters/<id>/motion/motion.json             동작별 프레임 시간(durations_ms), 발사 프레임(fire_frame)
    characters/<id>/fx/<name>.png                  기술 이펙트 (아래 FX 표)
    characters/<id>/fx/<name>_1.png …              시트 칸에 안 들어가는 긴 이펙트 (아래 BIG_FX 표, 큰 그림을 줄여 씀)
cutin/, icon/ 은 손으로 넣는 파일이라 건드리지 않는다.
"""
import json
import os
import sys

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "assets")
CELL = 64

# 뒷모습 기준 (행, 시작 열, 프레임 수, 기본 프레임 시간 ms). 정면은 행 + 3. (0부터 셈)
MOTIONS = {
    "idle": (0, 0, 4, 180),
    "walk_left": (0, 4, 4, 120),
    "walk_right": (0, 8, 4, 120),
    "attack": (1, 0, 8, 80),
    "hit": (1, 8, 3, 90),
    "down": (2, 0, 4, 100),
}

# 이펙트: 이름 → (시작 열, 행, 프레임 수). 명세 표기(1부터 센 N열 M행).
FX = {
    "nova": {
        "aim": (1, 7, 1),              # 조준선
        "laser": (5, 7, 1),            # 레이저(가로 그림)
        "blast": (8, 7, 1),            # 타격
        "blast_empowered": (10, 7, 1), # 궁극기 중 타격
        "aura": (4, 8, 2),             # 궁극기 오라
    },
    "ryuheon": {
        "dagger_stuck": (6, 7, 1),     # 벽에 박힌 비도
        "slash": (5, 8, 4),            # 회수 베기
        "hit": (9, 8, 4),              # 적중
        "dagger": (1, 9, 6),           # 날아가는 비도
        "ult_slash": (1, 10, 6),       # 궁극기 베기
        "ult_dagger": (1, 11, 6),      # 궁극기 단검
        "ult_shuriken": (1, 12, 4),    # 궁극기 수리검
    },
    "persephone": {
        "beam": (1, 7, 1),             # 기본 공격 빔 = 장미 한 줄기(가로 그림, 왼쪽 줄기·오른쪽 끝 꽃)
        "burst": (5, 7, 1),            # 빔 적중 꽃
        "root": (7, 7, 1),             # 속박
        "throne": (6, 8, 1),           # 궁극기 왕좌
    },
    "oscar_crucia": {
        "beam": (1, 7, 4),             # 빔 조각(가로): 0 발사구 구체, 1 차원 눈, 2 빔 몸통, 3 빔 착탄
        "shatter": (5, 7, 3),          # 기본 공격 적중: 공간 파열
        "eruption": (8, 7, 4),         # 궁극기 역장 지속 피해: 바닥에서 솟는 결정
        "circle": (5, 6, 4),           # 마법진 4종: 3번째(7열 6행) = 궁극기 역장 가운데 큰 마법진
        "glint": (4, 8, 1),            # 궁극기 역장 안에서 반짝이는 결정 조각
    },
    "nazar": {
        "circle": (5, 6, 4),           # 눈 마법진 4종: 촉수 예고, 받는 피해 증가 표시
        "tentacle": (1, 7, 8),         # 촉수 소환(칸 아래 중앙 = 바닥): 0~3 솟아오름(예고), 4~7 내려침
        "beam": (1, 8, 3),             # 눈 빔 조각(가로): 0 발사구 눈, 1 빔 몸통, 2 빔 끝. 촉수 판정 기둥·궁극기 실
    },
}


# 큰 그림 한 장(여러 줄 = 여러 프레임) → fx/<name>_1.png, _2.png …  (시트 칸에 안 들어가는 긴 이펙트)
#   이름 → (raw 파일, 줄 경계 y 목록, 줄임 비율, 결과 높이). 줄마다 가장 밝은 가로줄(베는 선)을 가운데에 맞춘다.
BIG_FX = {
    "persephone": {
        # 참격: 2172×724, 3줄(나타남 / 가득 / 사라짐). 1/4로 줄여 543×64 (덩굴 띠 ≈ 참격 판정 폭)
        "slash": ("persephone_fx_slash_sheet.png", [0, 253, 497, 724], 0.25, 64),
    },
}


def export_big_fx(cid, out):
    for name, (file, cuts, scale, height) in BIG_FX.get(cid, {}).items():
        src = os.path.join(ROOT, "raw", cid, file)
        if not os.path.isfile(src):
            print(f"[건너뜀] {cid}/{name}: {file} 없음")
            continue
        im = Image.open(src).convert("RGBA")
        w = im.width
        full = round(height / scale)  # 줄이기 전 높이
        for i in range(len(cuts) - 1):
            band = im.crop((0, cuts[i], w, cuts[i + 1]))
            px = band.load()
            # 베는 선 = 흰빛(밝고 불투명) 픽셀이 가장 많은 가로줄
            def bright(y):
                return sum(1 for x in range(0, w, 2) if px[x, y][3] > 200 and min(px[x, y][:3]) > 200)
            line = max(range(band.height), key=bright)
            frame = Image.new("RGBA", (w, full), (0, 0, 0, 0))
            frame.paste(band, (0, full // 2 - line))
            small = frame.resize((round(w * scale), height), Image.LANCZOS)
            small.save(os.path.join(out, "fx", f"{name}_{i + 1}.png"))
        print(f"[내보냄] {cid}: 큰 이펙트 {name} {len(cuts) - 1}장")


def strip(sheet, col, row, count):
    out = Image.new("RGBA", (CELL * count, CELL), (0, 0, 0, 0))
    for i in range(count):
        x = (col + i) * CELL
        out.paste(sheet.crop((x, row * CELL, x + CELL, (row + 1) * CELL)), (i * CELL, 0))
    return out


def export(cid):
    src = os.path.join(ROOT, "raw", cid, f"{cid}_64.png")
    if not os.path.isfile(src):
        print(f"[건너뜀] {cid}: 시트 없음")
        return
    sheet = Image.open(src).convert("RGBA")
    meta_path = src[:-4] + ".json"
    anims = {}
    if os.path.isfile(meta_path):
        with open(meta_path, encoding="utf-8") as f:
            anims = json.load(f).get("animations", {})
    out = os.path.join(ROOT, "characters", cid)
    os.makedirs(os.path.join(out, "motion"), exist_ok=True)
    timing = {}
    for facing, add in (("back", 0), ("front", 3)):
        for motion, (row, col, count, default_ms) in MOTIONS.items():
            name = f"{facing}_{motion}"
            strip(sheet, col, row + add, count).save(os.path.join(out, "motion", name + ".png"))
            a = anims.get(name, {})
            durations = a.get("durations_ms")
            if not durations or len(durations) != count:
                durations = [default_ms] * count
            entry = {"durations_ms": durations}
            fire = a.get("events", {}).get("fire_frame")
            if fire is not None:
                entry["fire_frame"] = fire
            timing[name] = entry
    with open(os.path.join(out, "motion", "motion.json"), "w", encoding="utf-8") as f:
        json.dump(timing, f, ensure_ascii=False, indent=2)
    fx = FX.get(cid, {})
    if fx:
        os.makedirs(os.path.join(out, "fx"), exist_ok=True)
    for name, (col, row, count) in fx.items():
        strip(sheet, col - 1, row - 1, count).save(os.path.join(out, "fx", name + ".png"))
    export_big_fx(cid, out)
    print(f"[내보냄] {cid}: 동작 {len(timing)}개, 이펙트 {len(fx)}개")


if __name__ == "__main__":
    ids = sys.argv[1:] or sorted(os.listdir(os.path.join(ROOT, "raw")))
    for cid in ids:
        export(cid)
