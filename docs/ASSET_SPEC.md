# 에셋 규격서 — 이미지 형식·크기·기준점·AI 제작 프롬프트

> **문서 목적:** 캐릭터·전장·스킬 이미지를 만들거나 AI에게 맡길 때 따를 기준. 게임에 넣었을 때 크기·위치가 맞고 도트가 깨지지 않게 한다.
>
> **상태:** v1.2 (2026-11-21). v1.2: 게임이 읽는 그림을 캐릭터별 폴더(`assets/characters/<id>/`)로 정리, `raw/`는 원본 보관용(게임이 읽지 않음). 스킬 그림을 아이콘·투사체로 분리. 화면을 직접 배율로 그림(흐림 해결).
> 이전: v1.1 (2026-11-19). v1.1: 캐릭터 시트를 12열 + JSON 형식으로 변경, 그림자는 그림에 포함, 줄인 그림(완전한 도트가 아님)도 허용.
> 이전: v1.0 (2026-11-18). 요구사항 명세서([NETWORK_GAME_AGENT_SPEC.md](NETWORK_GAME_AGENT_SPEC.md)) 3.3·8장의 상세판.
>
> **단위:** 이 문서의 px는 모두 **게임 px**(이미지 파일의 실제 픽셀)이다. 화면에서는 창에 맞게 커진다(정수배가 맞으면 정수배, 아니면 소수배).

---

## 1. 한눈에 보기

| 에셋 | 파일 | 크기 | 기준점 / 배치 | 배경 |
|---|---|---|---|---|
| 전장 | `assets/arenas/default.png` | **384 × 624** 한 장 | 바닥 = (60, 36)부터 264 × 552, 중앙선 y = 312 | 불투명 |
| 캐릭터 동작 | `assets/characters/<id>/motion/<facing>_<동작>.png` + `motion.json` | 64칸 프레임을 가로로 이은 한 줄 | 발바닥 **(32, 60)** | 투명 |
| 캐릭터 이펙트 | `assets/characters/<id>/fx/<이름>.png` | 64칸 프레임을 가로로 이은 한 줄 | 칸 중심 기준 | 투명 |
| 궁극기 컷신 | `assets/characters/<id>/cutin/1.png`, `2.png` … (또는 `sheet.png` 2×2 / `cutin.png` 한 장) | 16:9 (1920 × 1080) | 얼굴 중심 = 가로 50%, 세로 420/1080 | 투명 또는 #00FF00 |
| 캐릭터 기술 아이콘 | `assets/characters/<id>/icon/basic.png`, `ult.png` | 32 × 32 권장 | HUD 기술 칸 | 투명 |
| 카드 스킬 아이콘 | `assets/skills/icon/<skill>.png` | 32 × 32 | HUD 기술 칸 | 투명 |
| 카드 스킬 투사체 | `assets/skills/projectile/<skill>.png` | 16 × 16 / 32 × 32 | 중심 = 투사체 위치, **위쪽 = 진행 방향** | 투명 |
| 캐릭터 시트 (원본, 게임이 읽지 않음) | `assets/raw/<id>/<id>_64.png` + `<id>_64.json` | 64칸 **12열** × 필요한 행 (가로 768) | 칸마다 발바닥 (32, 60) | 투명 |
| 카드 그림 | `assets/ui/cards/<card>.png` (경로만 있음) | 미정 | — | — |

**폴더 한눈에 보기**

```
assets/
  characters/<id>/        게임이 읽는 캐릭터 그림 (원본 시트에서 내보냄 + 손으로 넣는 것)
    motion/               back_idle.png, back_walk_left.png … front_down.png, motion.json  ← 내보냄
    fx/                   기술 이펙트(이름별)                                                ← 내보냄
    cutin/                궁극기 컷신 1.png ~ N.png                                          ← 손으로 넣음
    icon/                 basic.png, ult.png (HUD 기술 칸)                                   ← 손으로 넣음
  skills/icon/            카드 스킬 아이콘
  skills/projectile/      카드 스킬 투사체
  arenas/                 전장
  ui/                     그 밖의 UI
  raw/<id>/               원본(시트·설정화·생성 스크립트). 게임은 읽지 않는다
  temporary/              받은 임시 결과물 보관
```

원본 시트를 고치면 `python tools/export_character_art.py [<id>]`로 `characters/<id>/motion`, `fx`를 다시 내보낸다. 이펙트 이름 ↔ 시트 칸 대응은 그 스크립트의 `FX` 표에 있다.

`<id>`는 데이터 파일의 캐릭터 ID다. 확정 6종: `nova`(노바), `ryuheon`(류헌), `oscar_crucia`(오스카 크루시아), `persephone`(페르세포네), `nazar`(나자르), `lasen_ernoa`(라센 에르노아). 파일 이름은 **영문 소문자 + 밑줄**만 쓴다.

---

## 2. 공통 규칙

### 2.1 파일 형식

- **PNG만** 쓴다(32비트 RGBA, sRGB).
  - **webp 금지:** Java `ImageIO`가 기본으로 못 읽는다.
  - **jpg 금지:** 손실 압축이라 도트 경계가 번지고, 투명이 없다.
- 투명이 필요한 에셋(캐릭터·투사체·이펙트·아이콘)은 **실제 알파 채널**이어야 한다. 체크무늬나 단색 배경을 그려 넣은 "가짜 투명"은 안 된다.

### 2.2 도트 규칙

- **처음부터 그 크기의 도트 그림**이어야 한다. 큰 그림을 부드럽게(바이큐빅·란초스) 줄이면 경계가 뭉개지고, 그걸 게임이 확대하면 더 흐려진다.
- 안티앨리어싱 없음, 블러·그라데이션 번짐 없음, 반투명 픽셀은 최소화(빛·그림자 효과만).
- 외곽선 1px(어두운 색). 색 수는 캐릭터 32색 이하, 전장 64색 이하 권장.
- **예외(v1.1):** 캐릭터는 큰 그림을 줄인 것(반투명 가장자리·색 수 많음)도 쓴다. 노바·류헌 미리보기에서 선명도가 괜찮다고 확인했다.

### 2.3 화면에 그려지는 방식 (왜 위 규칙이 필요한가)

- 게임 화면은 **384 × 720 게임 px**(전장 384 × 624 + HUD 96)이고, 화면 물리 픽셀에 맞는 배율로 **직접** 그린다. Windows 화면 배율(125%, 150%)은 무시한다.
  - **정수배**로 화면의 90% 이상을 채우면 정수배. 예: 2560 × 1600 노트북(150%) → 2배.
  - 아니면 꽉 차는 **소수배**. 예: 1920 × 1080 데스크탑 → 약 1.38배.
  - 그림은 **nearest**로 키워 흐려지지 않는다(소수배에서는 도트 굵기가 1 ~ 2px로 조금 고르지 않다). 선·면 효과는 화면 픽셀 단위로 그려져 선명하다. (v1.1까지는 1배 캔버스를 키운 뒤 부드럽게 줄여서 흐렸다.)
  - 컷신 큰 그림은 화면 크기로 미리 곱게 줄여 둔 것을 쓴다.
- 에셋은 1배 기준으로 만든다.
- HUD 글자는 확대하지 않고 화면 해상도로 직접 그린다.

---

## 3. 전장 (`assets/arenas/default.png`)

![배치 안내](../assets/arenas/template_guide.png)

`assets/arenas/template_guide.png` — 분홍 = 활동 영역, 하늘색 = 중앙선. **AI에 줄 때 참고 이미지로 함께 첨부한다.**

| 항목 | 값 |
|---|---|
| 크기 | **384 × 624** PNG 한 장. 바닥·벽·주변 배경을 모두 포함 |
| 활동 영역(바닥) | 왼쪽 위 **(60, 36)**, 크기 **264 × 552** → x 60 ~ 323, y 36 ~ 587 |
| 바닥 타일 | 24px 격자, (60, 36)에서 시작 → **11 × 23칸** (타일은 권장, 필수 아님) |
| 진영 | 위 264 × 276 = **상대 진영**, 아래 264 × 276 = **내 진영** |
| 중앙선 | **y = 312**, 구조물 두께 **8px 이하**(얇게). 가운데 작은 문양은 16px 이하 |
| 바깥 | 좌우 **60px**, 위아래 **36px**: 벽·기둥·횃불·풀 등 자유 |
| 시점 | 탑다운 3/4(위에서 비스듬히). 위쪽 벽의 앞면은 바닥 위쪽을 **8px까지** 덮어도 된다 |
| 대칭 | 위아래 진영 배치는 대칭. 색조는 진영별로 달라도 된다 |

**지켜야 할 것**

- 캐릭터·UI·글자 넣지 않기.
- 바닥은 **채도·대비를 낮게** 한다. 캐릭터(50px)와 투사체가 바닥 위에서 잘 보여야 한다.
- 밝은 효과(불빛, 수정)는 벽 쪽에만. 바닥 한가운데 강한 무늬 금지.
- 서버는 플레이어를 활동 영역 안에서만 움직인다. 바닥처럼 보이는 곳이 영역과 어긋나면 "벽에 막히는데 바닥처럼 보이는" 문제가 생긴다.

이미지가 없으면 코드로 찍은 임시 배경(`client/ArenaArt.java`)을 쓴다.

---

## 4. 캐릭터

### 4.1 한 프레임 규격

| 항목 | 값 |
|---|---|
| 칸 | **64 × 64** |
| 키 | 머리~발 **50px**(뒷모습), **48px**(정면 — 정면이 더 커 보여서 2px 줄임) |
| 몸통 폭 | 약 24 ~ 30px. 머리카락·망토로 더 넓어져도 된다(노바 약 37px). 칸 밖으로 나가지 않기 |
| 기준점 | 모든 프레임에서 **발바닥 y = 60**, **가로 중앙 x = 32** (아래 4px는 여백) |
| 방향 | **뒷모습** = 내 캐릭터(화면 위쪽을 봄) / **정면** = 상대(화면 아래, 보는 사람 쪽을 봄). 좌우·대각선 없음 |
| 시점 | 탑다운 3/4. 이미지를 회전시켜 쓰지 않으므로 방향마다 따로 그린다 |
| 그림자 | **그림에 넣는다**(발밑 타원). 게임은 64 × 64 그림이면 그림자를 따로 그리지 않는다 |
| 판정 | 게임 판정은 몸통 **24 × 38** 사각형(확정, 모든 캐릭터 공통). 발바닥 = 사각형 아래 변. 몸통이 이 범위를 채우게 |

```
64 × 64 칸
┌────────────────┐ y=0
│      머리       │
│     ┌────┐     │  ← 판정 사각형 24×38 (참고)
│     │몸통│     │
│     │    │     │
│     └─●──┘     │ y=60  ● = 발바닥 기준점 (32, 60)
│    (여백 4px)   │
└────────────────┘ y=64
```

### 4.2 시트 배치

64 × 64 칸, **12열**(가로 768). 행 수는 캐릭터마다 다르다(노바 9행, 류헌 8행). 빈 칸은 투명.
어느 동작이 어느 칸에 있는지는 시트마다 **같은 이름의 JSON**(`<id>_64.json`)에 적는다. 게임은 JSON을 보고 칸을 찾는다.

캐릭터 동작은 모든 캐릭터가 같은 자리에 둔다(0 ~ 5행). 6행부터는 캐릭터별 이펙트를 자유롭게 둔다.

| 행 | 0 ~ 3열 | 4 ~ 7열 | 8 ~ 11열 |
|---|---|---|---|
| 0 | `back_idle` 4 | `back_walk_left` 4 | `back_walk_right` 4 |
| 1 | `back_attack` 8 (0 ~ 7열) | | `back_hit` 3 |
| 2 | `back_down` 4 | (자유: 이펙트 등) | |
| 3 | `front_idle` 4 | `front_walk_left` 4 | `front_walk_right` 4 |
| 4 | `front_attack` 8 (0 ~ 7열) | | `front_hit` 3 |
| 5 | `front_down` 4 | (자유: 상태 표시 등) | |
| 6 ~ | `fx_*` 캐릭터별 이펙트 | | |
| (류헌) 8 | `fx_dagger_glow` 6 (반복) | | |
| (류헌) 9 | `fx_ult_slash` 6 | | |
| (류헌) 10 | `fx_ult_dagger` 6 | | |
| (류헌) 11 | `fx_ult_shuriken` 4 (반복) | | |

**`assets/raw/<id>/` 파일 이름 규칙:** `<id>_64.png` + `<id>_64.json`(원본 시트, 내보내기 스크립트가 읽음), `<id>_anim_x1.gif`·`_x3.gif`(동작 미리보기, 노바는 `nova_walk_x1/x4.gif`도), `<id>_concept_sprites.*`(스프라이트 기획 시트, 여러 장이면 `_1`, `_2`), `<id>_concept_art.*`(캐릭터 설정화·일러스트, 컷신 원본), `<id>_fx_*.png`(이펙트 줄 원본), `gen_<id>_*.py`(코드로 그린 임시 그림의 생성 스크립트).

류헌 8 ~ 11행(명세 표기 9 ~ 12행)은 코드로 그린 임시 그림이다(`assets/raw/ryuheon/gen_ryuheon_fx.py`). 이 표의 행 번호는 0부터, 명세(NETWORK_GAME_AGENT_SPEC 5.1)의 "N열 M행"은 1부터 센다.

JSON에 동작마다 적는 것:

```json
"back_attack": {
  "row": 1, "start_col": 0, "frame_count": 8,
  "loop": false,
  "durations_ms": [80, 80, 80, 70, 70, 50, 90, 120],
  "events": { "fire_frame": 5 }
}
```

- `fire_frame`: 이 프레임에서 투사체가 나간다(판정은 서버가 한다).
- `hold_last_frame`: 쓰러짐처럼 마지막 프레임에서 멈춘다.
- 이동은 제자리 애니메이션이다. 실제 위치는 코드가 옮긴다.

- 같은 캐릭터의 모든 프레임은 크기·비율·색이 같아야 한다. 프레임마다 키가 달라지면 화면에서 캐릭터가 출렁인다.

### 4.3 지금 코드가 읽는 파일

- 데이터 파일의 `art=characters/<id>` 폴더를 읽는다(`client/Sprites`). `raw/`는 읽지 않는다.
  - `motion/<facing>_<동작>.png`: 동작 한 줄(64칸 프레임을 가로로). 동작 = `idle`·`walk_left`·`walk_right`·`attack`·`hit`·`down`, facing = `back`(내 캐릭터)·`front`(상대). 12장 중 하나라도 없으면 판정 사각형으로 그린다.
  - `motion/motion.json`: 동작별 `durations_ms`, `fire_frame`. 없으면 기본 시간.
  - `fx/<이름>.png`: 기술 이펙트 한 줄. 이름은 내보내기 스크립트 `FX` 표(예: 노바 `aim`·`laser`·`blast`, 류헌 `dagger`·`hit`·`ult_shuriken`, 페르세포네 `beam`·`burst`·`root`·`throne`). 시트 칸에 안 들어가는 긴 이펙트는 큰 원본을 줄여 `fx/<이름>_1.png` …로 내보낸다(스크립트 `BIG_FX` 표, 예: 페르세포네 참격 `slash_1~3`).
  - `cutin/1.png` …: 궁극기 컷신(명세 5.2).
  - `icon/basic.png`, `ult.png`: HUD 기술 칸 그림(`character_skills.properties`의 `icon`).
- 이 파일들은 `tools/export_character_art.py`가 원본 시트에서 잘라 만든다. 원본을 고치면 다시 돌린다.

---

## 5. 스킬 · 투사체 · 이펙트 · 아이콘

| 종류 | 크기 | 규칙 |
|---|---|---|
| 투사체 | 작은 것 **16 × 16**, 큰 것 **32 × 32** | **이미지 위쪽 = 진행 방향**(게임이 날아가는 방향으로 회전). 중심 = 투사체 위치 |
| 피격·총구 이펙트 | 32 × 32 또는 64 × 64 칸 | 칸 중심 = 효과 위치. 프레임은 가로로 나열 |
| 궁극기·광역 이펙트 | 128 × 128 칸 | 같음 |
| 긴 선(저격선 등) | 이미지 X | 길이가 매번 달라서 코드로 그린다 |
| 스킬 아이콘 | **32 × 32** | HUD 스킬 칸에 표시 |

투사체 크기는 판정 크기(데이터 `radius`)와 맞춘다. 판정 지름보다 약간 크게(약 1.2배) 그리면 자연스럽다. 스킬 수치는 전장 축소 후 다시 맞출 예정이라 최종 크기는 그때 정한다.

---

## 6. AI로 만들 때

### 6.1 원칙: N배로 그리게 하고, 우리가 정확히 1/N로 줄인다

AI 이미지 도구는 64 × 64 같은 작은 크기를 정확히 못 만든다. 그래서

1. **N배 캔버스**에 "픽셀 하나 = N × N 블록"으로 그리게 한다.
2. 받은 그림을 **nearest로 정확히 1/N** 줄인다(아래 6.6 스크립트).
3. 크기·기준점을 확인하고, 블록이 어긋나 생긴 잘못된 픽셀을 1px 단위로 손본다.

| 에셋 | 최종 | N | AI 캔버스 |
|---|---|---|---|
| 캐릭터 한 프레임 | 64 × 64 | 16 | 1024 × 1024 |
| 전장 | 384 × 624 | 4 | 1536 × 2496 |
| 투사체·아이콘 | 32 × 32 | 32 | 1024 × 1024 |
| 큰 이펙트 | 128 × 128 | 8 | 1024 × 1024 |

AI 도구가 지원하는 크기가 다르면 **N이 정수가 되는** 가장 가까운 크기로 고른다. 캐릭터 시트를 한 번에 만들면 프레임 정렬이 틀어지기 쉬우므로 **한 프레임씩** 만들고 우리가 시트로 합친다.

### 6.2 캐릭터 — 첫 프레임(기준 그림)

먼저 **정면 대기 1프레임**을 확정한다. 이후 모든 프레임은 이 그림을 참고 이미지로 첨부한다.

```
Pixel art game sprite, single frame, transparent background (real alpha channel, no checkerboard, no solid color).
Canvas 1024x1024 that represents a 64x64 pixel grid: every pixel is an exact 16x16 square block, aligned to the grid.
One chibi character, about 48 pixels tall out of 64, body about 26 pixels wide, centered horizontally,
feet resting exactly on row 60 of 64 (4 empty rows below the feet).
Top-down 3/4 view. FRONT VIEW: the character faces the viewer (facing down the screen).
Idle pose, standing.
Hard pixel edges, no anti-aliasing, no blur, no soft shading gradients, no glow outside the character,
1-pixel dark outline, maximum 32 colors, small dark oval ground shadow under the feet, no text, no frame, no border.
Character: [캐릭터 설명 — 예: girl with long red hair, black-purple tactical outfit, long sniper rifle held diagonally]
```

### 6.3 캐릭터 — 나머지 프레임

기준 그림을 첨부하고 아래 문장으로 요청한다. `[ ]` 부분만 바꾼다.

```
Same character as the attached reference image: identical design, colors, proportions and pixel scale.
Pixel art game sprite, single frame, transparent background (real alpha, no checkerboard).
Canvas 1024x1024 that represents a 64x64 pixel grid: every pixel is an exact 16x16 block.
Character height [50 pixels for BACK VIEW / 48 pixels for FRONT VIEW] out of 64, centered horizontally,
feet exactly on row 60 of 64.
Top-down 3/4 view. [BACK VIEW: the character faces away from the viewer, toward the top of the screen /
FRONT VIEW: the character faces the viewer].
Pose: [idle frame 2 of 4, slight breathing / walk frame 1 of 4, left foot forward / attack frame 3 of 5, firing /
hit frame 1 of 2, recoiling / down frame 3 of 3, lying on the ground / ultimate cast frame 2 of 3].
Hard pixel edges, no anti-aliasing, no blur, 1-pixel dark outline, max 32 colors, same small oval ground shadow, no text.
```

### 6.4 전장

`template_guide.png`를 참고 이미지로 첨부한다.

```
Pixel art battle arena for a 1v1 top-down game, full image, no characters, no UI, no text, no logo.
Canvas 1536x2496 that represents a 384x624 pixel grid: every pixel is an exact 4x4 block.
Follow the attached layout guide exactly (magenta rectangle = playable floor, cyan line = center line).
Playable stone floor exactly at pixels x=60..323, y=36..587 (264x552), with a 24-pixel square tile grid starting at (60,36).
Thin divider across the floor at y=312, at most 8 pixels thick, with a small emblem (16 pixels or less) in the center.
Top half is the enemy side, bottom half is the player side; mirrored, symmetric layout. Halves may have slightly different tints.
Walls and decoration only outside the floor (60 pixels on the left and right, 36 pixels on the top and bottom):
stone walls, corner pillars, torches, moss, grass. The top wall's front face may cover at most 8 pixels of the floor.
Top-down 3/4 view. Floor is low contrast and desaturated so small characters stay readable; bright light only near the walls.
Hard pixel edges, no anti-aliasing, no blur, limited palette (max 64 colors).
Theme: [예: ruined night temple, purple stone, glowing crystals]
```

### 6.5 투사체 · 아이콘

```
Pixel art game projectile sprite, transparent background (real alpha, no checkerboard).
Canvas 1024x1024 that represents a 32x32 pixel grid: every pixel is an exact 32x32 block.
The projectile points straight UP (its front is at the top of the image), centered in the canvas,
about [12 / 24] pixels long.
Hard pixel edges, no anti-aliasing, no blur, 1-pixel dark outline, max 16 colors, no text.
Projectile: [예: green poisoned throwing dagger / purple energy bullet]
```

```
Pixel art skill icon, transparent background (real alpha).
Canvas 1024x1024 that represents a 32x32 pixel grid: every pixel is an exact 32x32 block.
Simple readable symbol filling about 28x28 pixels, centered. Hard pixel edges, no anti-aliasing, max 16 colors, no text.
Skill: [스킬 설명]
```

### 6.6 받은 뒤 처리

1. 1/N로 줄이기(nearest). 예: Pillow

   ```python
   from PIL import Image
   im = Image.open("ai_output.png").convert("RGBA")
   n = 16  # 캐릭터 16, 전장 4, 투사체·아이콘 32, 큰 이펙트 8
   im.resize((im.width // n, im.height // n), Image.NEAREST).save("nova_front.png")
   ```

   블록 경계가 격자와 어긋나 있으면(AI가 흔히 그렇다) 먼저 블록이 칸에 맞도록 잘라 내고 줄인다.
2. 확인 목록(6.7)대로 검사한다.
3. Aseprite 등에서 1px 단위로 손본다(튀는 픽셀, 반투명 가장자리, 색 수).
4. 정해진 경로에 넣는다.

### 6.7 확인 목록

- [ ] PNG, 정확한 크기(캐릭터 64 × 64, 전장 384 × 624 …)
- [ ] 투명 에셋은 실제 알파(배경 픽셀의 알파 = 0), 체크무늬 없음
- [ ] 반투명 가장자리 최소(전장·투사체·아이콘). 캐릭터는 줄인 그림이라 예외
- [ ] 캐릭터: 발바닥 y = 60, 가로 중앙 x = 32, 키 50(뒷모습) / 48(정면)
- [ ] 전장: 바닥이 (60, 36) 264 × 552에 정확히 맞음, 중앙선 y = 312, 8px 이하
- [ ] 투사체: 위쪽 = 진행 방향
- [ ] 같은 캐릭터의 모든 프레임이 같은 크기·색
- [ ] 캐릭터 시트: 12열, 0 ~ 5행 동작 배치(4.2), JSON의 `image` 값 = 시트 파일 이름

### 6.8 피해야 할 AI 결과 (보이면 다시 요청)

- 체크무늬가 그려진 가짜 투명 / 보라·회색 단색 배경
- 픽셀 블록 크기가 들쭉날쭉하거나 격자와 어긋남
- 부드러운 그라데이션, 블러, 외곽 글로우
- 글자·라벨·테두리·워터마크
- 한 장에 여러 포즈(시안 시트처럼) — 한 프레임씩 받는다

---

## 7. 현재 코드와 다른 점 (에셋이 들어오면 맞출 것)

| 항목 | 규격 | 지금 코드 |
|---|---|---|
| 캐릭터 기준점 | 64칸, 발바닥 y = 60 | 맞춤(v1.1). 64 × 64 그림은 y = 60, 그 외 임시 그림은 맨 아래를 발바닥으로 그림 |
| 캐릭터 애니메이션 | 12열 시트 + JSON | 시트 + JSON 프레임 시간으로 재생(4.3) |
| 투사체 크기 | 원본 크기 그대로 | 판정 지름 × 2.2로 **늘려** 그림 → 정수배가 아니면 흐려짐. 원본 크기로 그리게 바꾼다 |
| 스킬 아이콘 | 별도 32 × 32 | 투사체 이미지를 HUD 칸 크기(약 60 × 42)로 늘려 씀 |
| 카드 그림 | 미정 | 경로(`ui/cards/*.png`)만 있고 그리는 곳 없음 |
| 이펙트 | 시트 | 없음(코드로 원을 그림) |
