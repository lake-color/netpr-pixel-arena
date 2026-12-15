# 에셋 규격서 — 이미지 형식·크기·기준점·AI 제작 프롬프트

> **문서 목적:** 캐릭터·전장·스킬 이미지를 만들거나 AI에게 맡길 때 따를 기준. 게임에 넣었을 때 크기·위치가 맞고 도트가 깨지지 않게 한다.
>
> **상태:** v1.6 (2026-12-14). v1.6: 에셋 추가 끝 — 지금 들어 있는 그림이 최종이다. 그림이 없을 때 대신 그리던 코드를 없앴고, 캐릭터 HUD 아이콘(`icon/basic·ult.png`)은 얼굴 원 그림으로 구워 넣었다. 코드로 만들던 효과음을 `sounds/<이름>.wav` 17개로 구워 넣음.
> v1.5 (2026-12-08). v1.5: 결과 화면 그림(`ui/result_win·lose·draw.png`)과 효과음(`sounds/<이름>.wav`, 선택) 자리를 정함.
> v1.4 (2026-12-08). v1.4: 스킬 카드 8장의 카드 그림(384 × 480)·이펙트 줄(`skills/fx/`) 규격을 정함(5장), AI 프롬프트는 [CARD_ART_PROMPTS.md](CARD_ART_PROMPTS.md)(1단계 러프 → 2단계 규격).
> 이전: v1.3 (2026-12-03). v1.3: 기술 이펙트 그림(시트 칸·크기·겹치는 순서)과 컷신 그림 규칙을 요구사항 명세 5.1·5.2에서 이 문서 4.4로 옮김.
> 이전: v1.2 (2026-11-21). v1.2: 게임이 읽는 그림을 캐릭터별 폴더(`assets/characters/<id>/`)로 정리, `raw/`는 원본 보관용(게임이 읽지 않음). 스킬 그림을 아이콘·투사체로 분리. 화면을 직접 배율로 그림(흐림 해결).
> 이전: v1.1 (2026-11-19). v1.1: 캐릭터 시트를 12열 + JSON 형식으로 변경, 그림자는 그림에 포함, 줄인 그림(완전한 도트가 아님)도 허용.
> 이전: v1.0 (2026-11-18). 요구사항 명세서([NETWORK_GAME_AGENT_SPEC.md](NETWORK_GAME_AGENT_SPEC.md)) 3.3·8장의 상세판.
>
> **단위:** 이 문서의 px는 모두 **게임 px**(이미지 파일의 실제 픽셀)이다. 화면에서는 창에 맞게 커진다(정수배가 맞으면 정수배, 아니면 소수배).

---

## 1. 한눈에 보기

| 에셋 | 파일 | 크기 | 기준점 / 배치 | 배경 |
|---|---|---|---|---|
| 전장 | `assets/arenas/<id>.png` (5장) | **384 × 624** 한 장 (그린 그림은 정확히 2배 768 × 1248) | 바닥 = (60, 36)부터 264 × 552, 중앙선 y = 312 | 불투명 |
| 캐릭터 동작 | `assets/characters/<id>/motion/<facing>_<동작>.png` + `motion.json` | 64칸 프레임을 가로로 이은 한 줄 | 발바닥 **(32, 60)** | 투명 |
| 캐릭터 이펙트 | `assets/characters/<id>/fx/<이름>.png` | 64칸 프레임을 가로로 이은 한 줄 | 칸 중심 기준 | 투명 |
| 궁극기 컷신 원본 | `assets/raw/characters/<id>/cutin/1.png`, `2.png` …(게임은 구운 `characters/<id>/cutin/tilt/`를 읽음) | 16:9 (1920 × 1080) | 얼굴 중심 = 가로 50%, 세로 420/1080 | 투명 |
| 캐릭터 기술 아이콘 | `assets/characters/<id>/icon/basic.png`, `ult.png` | 32 × 32 권장 | HUD 기술 칸 | 투명 |
| 캐릭터 소개 일러스트 | `assets/characters/<id>/illust.png` | **4:5** (832 × 1040 권장) | 칸 안에 전부 보이게 줄여 가운데(잘리지 않음, 남는 곳은 여백) | 불투명(배경까지 그림) |
| 카드 스킬 아이콘 | `assets/skills/icon/<skill>.png` | 32 × 32 (지금 그림은 128 × 128) | HUD 기술 칸 | 투명 |
| 카드 스킬 투사체 | `assets/skills/projectile/<skill>.png` | 16 × 16 / 32 × 32 (그림 크기 그대로 그림). 정사각형 칸을 가로로 이으면 칸마다 80ms 로 반복 | 중심 = 투사체 위치, **위쪽 = 진행 방향** | 투명 |
| 캐릭터 시트 (원본, 게임이 읽지 않음) | `assets/raw/characters/<id>/<id>_64.png` + `<id>_64.json` | 64칸 **12열** × 필요한 행 (가로 768) | 칸마다 발바닥 (32, 60) | 투명 |
| 카드 스킬 이펙트 | `assets/skills/fx/<카드>_<이름>.png` | 정사각형 칸을 가로로 이은 한 줄(칸 = 그림 높이) | 칸 중심 기준 | 투명 |
| 카드 그림 원본 | `assets/raw/cards/<card>.png` (12장, 게임은 구운 `ui/cards/face·deck/`를 읽음) | **384 × 480** (4:5, 또는 2배 768 × 960) | 가운데 80% 안에 주제, 가장자리는 잘림 | 불투명 |
| 결과 화면 | `assets/ui/result_win.png`, `result_lose.png`, `result_draw.png` | 세로 화면 **8:15 (768 × 1440 = 캔버스의 2배, 창과 같은 비율)**. 지금 그림은 `raw/result/result_set.png`(3칸 한 장)에서 칸별로 잘라 만든 것 | 화면을 꽉 채움(넘치면 가장자리 잘림). **아래 약 30%는 비워 둔다**: 체력 판(높이 118)과 '메인으로' 버튼이 그 위에 올라간다. 승패 글자는 그림에 넣는다 | 불투명 |
| 효과음 | `assets/sounds/<이름>.wav` — `click`, `hit`(상대 맞힘), `hurt`(내가 맞음), `defeated`, `ready`, `fight`, `match_start`, `win`, `lose`, `draw`, `heal`, `cast`, `meteor`, `blink`, `barrier`, `haste`, `tick` | PCM WAV 44.1kHz 모노 16비트 | — | — |

**폴더 한눈에 보기**

```
assets/
  characters/<id>/        게임이 읽는 캐릭터 그림 (원본 시트에서 내보냄 + 손으로 넣는 것)
    motion/               back_idle.png, back_walk_left.png … front_down.png, motion.json  ← 내보냄
    fx/                   기술 이펙트(이름별)                                                ← 내보냄
    cutin/tilt/           solo_<n>.png(내 것 -30도) · solo_foe_<n>.png(상대 것 +30도), 1.5배   ← 구움
    fx/blue/ · fx/red/    fx 그림에 주인 색 1px 테두리(내 것 파랑, 상대 것 빨강)                ← 구움
    fx/beam_body.png      빔 칸에서 늘릴 몸통만 잘라 둔 것(오스카·나자르)                        ← 구움
    fx/field_*.png        오스카 역장 마법진·결정 조각을 파랑·보라로 색 입힌 것                   ← 구움
    motion/hit/           동작 줄과 같은 이름, 맞을 때 겹치는 붉은 실루엣                         ← 구움
    icon/                 basic.png, ult.png (HUD 기술 칸, 류헌 외에는 얼굴 원 그림)           ← 손으로 넣음
    illust.png            캐릭터 탭 소개 일러스트(4:5). 없으면 비워 둠                           ← 손으로 넣음
  skills/icon/            카드 스킬 아이콘
  skills/projectile/      카드 스킬 투사체
  skills/fx/              카드 스킬 이펙트(폭발, 메테오, 블링크, 결계, 둔화, 적중)
  skills/*/blue/ · red/   투사체·이펙트의 주인 색 테두리 그림                                    ← 구움
  ui/main/                메인 화면 바탕(bg, cards, match_<id>, rooms, room)·카드 덮개·방 목록 줄(room_row*), button/ 버튼 상태별  ← 구움(2배)
  ui/cards/face/          카드 앞면 12장(115×149의 2배), deck/ 덱 칸용(154×136의 2배)              ← 구움
  ui/result/              결과 화면 머리말(head_*)·줄 판(row_<결과>_<0 나|1 상대>)·K.O. 도장        ← 구움
  ui/title_panel.png      타이틀 판(닉네임 글자 포함)                                              ← 구움
  ui/battle/              HUD 틀(hud, hud_warn, hud_top), 상대 체력 판(foe_bar), 시작 글자(matched, vs, ready, count_1~3, fight), 끝 문구(end_*), 3배  ← 구움
  arenas/                 전장
  ui/                     그 밖의 UI (title_bg.png, result_win/lose/draw.png, app_icon.png 256×256 창 아이콘)
  sounds/                 효과음(wav 17개)
  raw/characters/<id>/    원본(시트·설정화·생성 스크립트, 컷신 원본 cutin/). 게임은 읽지 않는다
  raw/cards/              카드 그림 원본(구운 카드 앞면의 재료). 게임은 읽지 않는다
  temporary/              받은 임시 결과물 보관
```

'구움' 표시는 예전에 코드로 그리던 모습을 그대로 PNG로 만든 것이다(새 원화 아님). 게임은 상태에 따라 이 그림을 골라 쓰고, 바뀌는 글자·숫자·막대만 코드로 그린다.

원본 시트를 고치면 `python tools/export_character_art.py [<id>]`로 `characters/<id>/motion`, `fx`를 다시 내보낸다. 이펙트 이름 ↔ 시트 칸 대응은 그 스크립트의 `FX` 표에 있다.

`<id>`는 데이터 파일의 캐릭터 ID다. 확정 5종: `nova`(노바), `ryuheon`(류헌), `oscar_crucia`(오스카 크루시아), `persephone`(페르세포네), `nazar`(나자르). 파일 이름은 **영문 소문자 + 밑줄**만 쓴다.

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

## 3. 전장 (`assets/arenas/<id>.png`)

![배치 안내](../assets/arenas/template_guide.png)

`assets/arenas/template_guide.png` — 분홍 = 활동 영역, 하늘색 = 중앙선. **AI에 줄 때 참고 이미지로 함께 첨부한다.**

| 항목 | 값 |
|---|---|
| 크기 | **384 × 624** PNG 한 장. 바닥·벽·주변 배경을 모두 포함. 도트가 아닌 그린 그림은 **정확히 2배(768 × 1248)** 로 넣으면 게임이 화면 크기로 곱게 줄여 그린다(아래 좌표는 모두 1배 기준) |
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

이미지가 없으면 배경 없이(창 바탕색 위에) 그린다.

**지금 전장 5곳** (모두 768 × 1248, 규격에 맞게 새로 그린 그림이라 따로 맞추지 않고 그대로 쓴다):

| id | 이름 |
|---|---|
| `temple` | 보랏빛 신전 |
| `astral_sanctum` | 별빛 성소 |
| `frost_citadel` | 서리 성채 |
| `lava_fortress` | 용암 요새 |
| `moss_ruins` | 이끼 유적 |

전장을 더하려면 그림을 `assets/arenas/<id>.png`로 넣고 `Game.ARENAS`에 한 줄 추가한다. 전장은 그림만 다르고 규칙은 같다.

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

**`assets/raw/characters/<id>/` 파일 이름 규칙:** `<id>_64.png` + `<id>_64.json`(원본 시트, 내보내기 스크립트가 읽음), `<id>_anim_x1.gif`·`_x3.gif`(동작 미리보기, 노바는 `nova_walk_x1/x4.gif`도), `<id>_concept_sprites.*`(스프라이트 기획 시트, 여러 장이면 `_1`, `_2`), `<id>_concept_art.*`(캐릭터 설정화·일러스트, 컷신 원본), `<id>_fx_*.png`(이펙트 줄 원본), `gen_<id>_*.py`(코드로 그린 그림의 생성 스크립트).

류헌 8 ~ 11행(명세 표기 9 ~ 12행)은 코드로 그린 그림이다(`assets/raw/characters/ryuheon/gen_ryuheon_fx.py`). 이 표의 행 번호는 0부터, 4.4의 "N열 M행"은 1부터 센다.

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
  - `motion/<facing>_<동작>.png`: 동작 한 줄(64칸 프레임을 가로로). 동작 = `idle`·`walk_left`·`walk_right`·`attack`·`hit`·`down`, facing = `back`(내 캐릭터)·`front`(상대). 12장 모두 있어야 한다.
  - `motion/motion.json`: 동작별 `durations_ms`, `fire_frame`. 없으면 기본 시간.
  - `fx/<이름>.png`: 기술 이펙트 한 줄. 이름은 내보내기 스크립트 `FX` 표(예: 노바 `aim`·`laser`·`blast`, 류헌 `dagger`·`hit`·`ult_shuriken`, 페르세포네 `beam`·`burst`·`root`·`throne`). 시트 칸에 안 들어가는 긴 이펙트는 큰 원본을 줄여 `fx/<이름>_1.png` …로 내보낸다(스크립트 `BIG_FX` 표, 예: 페르세포네 참격 `slash_1~3`).
  - `cutin/tilt/`: 궁극기 컷신을 띠 각도로 기울여 구운 것(4.4). 원본 `1.png` …은 `assets/raw/characters/<id>/cutin/`.
  - `icon/basic.png`, `ult.png`: HUD 기술 칸 그림(`character_skills.properties`의 `icon`).
- 이 파일들은 `tools/export_character_art.py`가 원본 시트에서 잘라 만든다. 원본을 고치면 다시 돌린다.

### 4.4 기술 이펙트 그림 (기술 규칙은 요구사항 명세 5.1)

이펙트 위치는 원본 시트(`assets/raw/characters/<id>/<id>_64.png`)의 **N열 M행**(1부터 셈, 열 = 가로, 행 = 세로). 게임은 이 칸들을 이름 붙여 내보낸 `assets/characters/<id>/fx/<이름>.png`를 읽는다(칸 ↔ 이름은 `tools/export_character_art.py`의 `FX` 표). 그리는 코드는 `client/battle/EffectRenderer.java`(한 장짜리는 표 `data/effects.properties`)와 캐릭터별 `client/battle/<캐릭터>Fx.java`.

**공통**

- 모든 기술 그림에 주인 색 1px 테두리(내 것 파랑, 상대 것 빨강).
- 노바·페르세포네·류헌의 정면 그림은 시트 그대로면 뒷모습과 무기 든 손이 반대라서 **정면 그림을 좌우 반전**해서 쓴다(걷기 왼쪽/오른쪽도 서로 바뀜, 노바 오라도 반전, `Sprites.MIRROR_FRONT`).
- 빔 그림은 그 화면에 보이는 손끝·총구에서 시작한다(판정선은 뒷모습·정면 위치의 가운데, 명세 5.1 `muzzleX`).

**노바**

| 기술 | 그림 |
|---|---|
| 조준선 | 1열 7행, 캐릭터 위에. 격발이 가까울수록 진해진다 |
| 레이저 | 5열 7행(가로 그림을 길이만큼 늘림). 시작점 = 공격 동작 발사 프레임(2·5행의 6열, JSON `events.fire_frame` = 5)의 총구 반짝임 위치(칸 안 좌표: 뒷모습 (45, 9), 정면 (51, 49) → 좌우 반전해서 (13, 49), `NovaFx.MUZZLE_*`) |
| 타격 | 8열 7행, 궁극기 강화 중엔 10열 7행 |
| 궁극기 오라 | 4열 8행 / 5열 8행 번갈아, 불투명도 45% |

- 공격 동작 맞추기: 클라이언트가 격발까지 남은 시간이 "동작 시작 → 발사 프레임"(0.38초)과 같아질 때 공격 동작을 시작한다(`NovaFx.syncShot`). 그래서 조준선이 생길 때(`ABILITY_USED`)는 노바 공격 동작을 재생하지 않는다.

**류헌**

| 기술 | 그림 |
|---|---|
| 비도(날아감·돌아옴) | 9행 1~6열(독 빛·꼬리 포함, 반복) + 옅은 잔상. 칸 위쪽(칼끝) = 진행 방향 |
| 박힌 비도 | 6열 7행 |
| 적중 / 베기 | 9~12열 8행 / 5~8열 8행 |
| 피격선 | 코드가 그림(붉은 띠, 테두리 = 주인 색) |
| 궁극기 9칸 | 크림슨. 칸(행 × 3 + 열)마다 그림을 나눈다: 수리검 1·3·8번(12행 1~4열, 오래 남아 1.5바퀴 돌며 가름), 단검 0·4·6번(11행 1~6열, 바닥에 꽂힘), 베기 2·5·7번(10행 1~6열). 칸마다 방향·반전을 다르게 |

- 9~12행(`fx/dagger`, `ult_slash`, `ult_dagger`, `ult_shuriken`)은 **코드로 그린 그림**(생성 스크립트 `assets/raw/characters/ryuheon/gen_ryuheon_fx.py`). 줄 단위 원본은 `assets/raw/characters/ryuheon/ryuheon_fx_*.png`.
- 게임은 `fx/blue·red/`에 구운 것을 읽는다: `dagger_trail`(비도 + 뒤 잔상 두 겹, 92px 칸), `ult_slash_2·5·7`(궁극기 베기를 칸마다 돌리고 뒤집어 둔 것).

**오스카 크루시아**

| 기술 | 그림 |
|---|---|
| 레이저 | 빔 몸통(3열 7행)을 줄기 길이만큼 늘리고, 시작점에 발사구 구체(1열 7행), 끝에 착탄(4열 7행) |
| 적중 | 공간 파열(5~7열 7행) |
| 궁극기 역장 | 상대 진영을 남색으로 어둡게 덮고, 진영보다 큰 마법진(7열 6행, 보라)과 그 안의 작은 마법진(파랑)이 서로 반대로 천천히 돌며 밝아졌다 어두워지기를 반복(진영 밖은 잘라 냄). 그 위로 짙은 파랑·보라로 물들인 결정 조각(4열 8행) 13개가 자리마다 시간차를 두고 떠오르듯 반짝인다 |
| 역장 지속 피해 | 발밑에서 결정 분출(8~11열 7행) |

**페르세포네**

| 기술 | 그림 |
|---|---|
| 빔 | 장미 한 줄기(1열 7행, 1.5배): 손끝에 꽃(칸 x 49 ~ 63), 벽 쪽 끝은 가늘어지는 부분(x 1 ~ 12), 그 사이는 줄기 한 줄(x 30)을 늘려 이음매 없이. 손끝 = 발사 프레임(5번째 칸) 칸 안 좌표 뒷모습 (43, 26), 정면 (52, 30) → 좌우 반전 |
| 적중 꽃 / 속박 | 5열 7행 / 상대 위에 7열 7행. 둘 다 캐릭터 앞에 진하게(두 번 겹쳐) |
| 왕좌 | 6열 8행, 캐릭터 뒤에(대전 화면이 캐릭터 그림을 바꿔 그림) |
| 참격 | `characters/persephone/fx/slash_1~3.png`(나타남 / 가득 / 사라짐, 원본 `raw/persephone/persephone_fx_slash_sheet.png`를 1/4로 줄임). 덩굴 띠가 판정 폭에 맞게 그리고, 선 길이만큼 가운데를 잘라 쓴다. 마지막 큰 참격은 같은 그림 5줄. 예고선은 코드가 그린다 |
| 보호막 | HUD 체력바 아래·상대 머리 위 체력바 위에 흰 막대 |

**나자르**

| 기술 | 그림 |
|---|---|
| 촉수 예고 | 고정한 자리 발밑에 눈 마법진(5~8열 6행) + 촉수가 솟아오름(7행 촉수 소환 0~3번) |
| 촉수 타격 | 촉수가 내려치고(4~7번), 벽 → 고정한 위치(판정 기둥)를 따라 작은 촉수(같은 4~7번, 작게)가 벽 쪽부터 차례로 솟았다 사라진다 |
| 받는 피해 증가 | 상대 발밑에 눈 마법진(5열 6행) |
| 궁극기 실 | 나자르 → 상대로 이어진 눈 빔 몸통(2열 8행, 반투명) |

**궁극기 컷신 일러스트** (연출 규칙은 명세 5.2)

- 키프레임 여러 장(C안): `assets/raw/characters/<id>/cutin/1.png`, `2.png` …(원본, 게임은 구운 `cutin/tilt/`)(16:9, 투명 배경, 얼굴 중심 = 가로 50% · 세로 420/1080).
- 큰 그림은 화면 크기로 미리 곱게 줄여서 그린다. 한 장당 X초씩 넘기고 마지막 장은 끝까지 유지. 없으면 캐릭터 색 띠만 그린다. 배경 그라데이션·집중선·띠 가장자리는 코드가 그린다.
- 페르세포네 컷신 원본 `cutin/1~6.png`는 장미 채찍을 휘두르는 그림(코드로 그림, 생성 스크립트 `assets/raw/characters/persephone/cutin_v1/gen_persephone_cutin.py`).

---

## 5. 스킬 · 투사체 · 이펙트 · 아이콘

| 종류 | 크기 | 규칙 |
|---|---|---|
| 투사체 | 작은 것 **16 × 16**, 큰 것 **32 × 32** | **이미지 위쪽 = 진행 방향**(게임이 날아가는 방향으로 회전). 중심 = 투사체 위치 |
| 피격·총구 이펙트 | 32 × 32 또는 64 × 64 칸 | 칸 중심 = 효과 위치. 프레임은 가로로 나열 |
| 궁극기·광역 이펙트 | 128 × 128 칸 | 같음 |
| 긴 선(저격선 등) | 이미지 X | 길이가 매번 달라서 코드로 그린다 |
| 스킬 아이콘 | **32 × 32** | HUD 스킬 칸에 표시 |

**카드 12장 파일 목록** (지금 들어 있는 카드 그림·아이콘은 카드 색 빛 + 문양으로, 투사체·이펙트는 예전 코드 도형을 구워 만든 그림이다(최종). 칸 수·크기가 아래 표와 다를 수 있다. 프롬프트·게임이 그리는 크기는 [CARD_ART_PROMPTS.md](CARD_ART_PROMPTS.md))

| 카드 | 투사체 | 이펙트 (`skills/fx/`) |
|---|---|---|
| `fireball` | 32 × 32 | `fireball_explode` 64칸 × 6 |
| `ice_shard` | 16 × 16 | `slowed` 32칸 × 4 반복(둔화 공용) |
| `triple_shot` | 16 × 16 | — |
| `lance` | 32 × 32 | — |
| `spark` | 32 × 32 | — |
| `meteor` | — | `meteor_warn` 64칸 × 4 반복, `meteor_impact` 96칸 × 6 |
| `blink` | — | `blink` 64칸 × 6 (떠난 자리 정방향, 나타난 자리 역방향) |
| `barrier` | — | `barrier` 64칸 × 4 반복 |
| `vine_snare` | 16 × 16 | — (속박 표시는 기존 `PERSEPHONE_ROOT` 공용) |
| `homing_orb` | 16 × 16 | — |
| `heal` | — | `heal` 64칸 × 6 |
| `haste` | — | `haste` 48칸 × 4 반복(발밑) |

아이콘 `skills/icon/<id>.png`(32 × 32)과 카드 그림 원본 `raw/cards/<id>.png`은 12장 모두.

투사체는 그림 원본 크기 그대로 그린다(늘리거나 줄이지 않음). 그림 크기는 판정 지름(데이터 `radius` × 2)보다 약간 크게(약 1.2배) 만들면 자연스럽다.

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

## 7. 규격과 지금 그림·코드의 차이

| 항목 | 규격 | 지금 코드 |
|---|---|---|
| 캐릭터 기준점 | 64칸, 발바닥 y = 60 | 맞춤(v1.1). 64 × 64 그림은 y = 60, 그 외 그림은 맨 아래를 발바닥으로 그림 |
| 캐릭터 애니메이션 | 12열 시트 + JSON | 시트 + JSON 프레임 시간으로 재생(4.3) |
| 투사체 크기 | 원본 크기 그대로 | 맞춤: 그림 크기 그대로 그림(판정 크기와 무관) |
| 스킬 아이콘 | 별도 32 × 32 | 아이콘 그림(카드 128 × 128, 캐릭터 64 × 64)을 HUD 칸에 맞춰 그림 |
| 카드 그림 | 384 × 480 | 카드 탭이 그림 |
| 카드 이펙트 | `skills/fx/` 줄 | 맞춤: 그림 줄로 그림(예전 코드 도형을 구운 그림). 반복 그림은 칸마다 80ms |
