# 스킬 카드 그림·이펙트 AI 프롬프트

> **문서 목적:** 스킬 카드 8장의 카드 그림·아이콘·투사체·이펙트를 AI로 만들 때 쓸 프롬프트. 크기·파일 규칙은 [ASSET_SPEC.md](ASSET_SPEC.md) 5장이 기준이다.
>
> **상태:** v1.0 (2026-12-08). 카드 8장(명세 v0.17).

---

## 0. 진행 방법: 대충 뽑기 → 규격 맞추기 (2단계)

AI는 "도트 64칸, 6프레임, 투명 배경, 정확히 이 크기"를 한 번에 요구하면 그림 자체가 망가지거나 규격이 틀린다. 그래서 두 번에 나눈다.

| 단계 | 하는 일 | 보는 것 |
|---|---|---|
| **1단계 러프** | 크기·칸·프레임 조건 없이 **모양과 색만** 자유롭게 뽑는다. 마음에 드는 것이 나올 때까지 여러 장 | 카드 느낌, 색, 실루엣이 한눈에 읽히는가 |
| **2단계 규격** | 1단계에서 고른 그림을 **참고 이미지로 첨부**하고, 규격 문장(칸 크기·N배 캔버스·프레임 수·투명 배경)을 붙여 다시 그리게 한다 | 크기·칸·투명이 맞는가 (ASSET_SPEC 6.7 확인 목록) |
| 후처리 | 1/N로 줄이고(nearest), 격자 칸을 한 줄로 이어 붙인다 (아래 5장 스크립트) | 게임에서 확인 |

- 1단계는 **"이 느낌으로"** 를 정하는 단계라 규격 단어(pixel grid, 64x64, frames …)를 **넣지 않는다**.
- 2단계 문장은 아래 **공통 규격 문장(1장)** 에 `[ ]` 칸만 바꿔 쓴다. 1단계 그림을 꼭 첨부한다.
- 2단계 결과가 1단계와 많이 달라지면 "Keep the attached design exactly; only change the size, grid and background." 를 앞에 한 줄 더 붙인다.
- 공통 화풍: 이 게임 캐릭터·전장과 같은 **어두운 판타지 도트**(보라·남색 바탕, 선명한 원색 빛). 1단계에도 `dark fantasy pixel art game` 정도는 넣는다.

---

## 1. 공통 규격 문장 (2단계에 붙임)

### 1.1 카드 그림 (`assets/ui/cards/<id>.png`)

카드 그림은 도트가 아니어도 된다(게임이 칸에 맞게 곱게 줄인다). **384 × 480 (4:5)**, 불투명.

```
Keep the attached design: same subject, colors and mood. Redraw it as a trading-card illustration.
Image size exactly 768x960 (portrait 4:5). Opaque background that belongs to the scene (no white, no transparency).
The main subject is centered and stays inside the middle 80% of the image (the edges get cropped by the card frame).
No card frame, no border, no text, no numbers, no logo, no watermark.
Dark fantasy game art, crisp edges, strong silhouette, readable when shrunk to 96 pixels wide.
```

받은 그림은 768 × 960 그대로 넣어도 되고(게임이 줄임), 1/2로 줄여 384 × 480으로 넣어도 된다.

### 1.2 아이콘 (`assets/skills/icon/<id>.png`) — 32 × 32, N = 32

```
Keep the attached design as a tiny symbol: same shape and colors.
Pixel art skill icon, transparent background (real alpha channel, no checkerboard, no solid color).
Canvas 1024x1024 that represents a 32x32 pixel grid: every pixel is an exact 32x32 block, aligned to the grid.
One simple readable symbol filling about 28x28 pixels, centered.
Hard pixel edges, no anti-aliasing, no blur, 1-pixel dark outline, max 16 colors, no text, no frame.
```

### 1.3 투사체 (`assets/skills/projectile/<id>.png`) — 16 × 16 또는 32 × 32

```
Keep the attached design: same shape and colors.
Pixel art game projectile sprite, transparent background (real alpha, no checkerboard).
Canvas 1024x1024 that represents a [16x16 / 32x32] pixel grid: every pixel is an exact [64x64 / 32x32] block.
The projectile points straight UP (its front is at the top of the image), centered in the canvas,
about [N] pixels long and [M] pixels wide. Any trail goes DOWN from it.
Hard pixel edges, no anti-aliasing, no blur, 1-pixel dark outline, max 16 colors, no text.
```

### 1.4 이펙트 줄 (`assets/skills/fx/<이름>.png`) — 칸 F × F, 프레임 K개

AI에게 한 줄로 길게 그리게 하면 칸이 어긋난다. **격자(행 × 열)** 로 그리게 하고 5장 스크립트로 한 줄로 이어 붙인다.

```
Keep the attached design: same shapes and colors. Turn it into an animation sheet.
Pixel art effect animation, transparent background (real alpha, no checkerboard).
Canvas [W]x[H] split into a grid of [C] columns x [R] rows of equal square cells; each cell is one frame.
Each cell represents a [F]x[F] pixel grid: every pixel is an exact [B]x[B] block.
Frames are read left to right, top to bottom: [프레임 설명].
The effect is centered in every cell and never touches the cell edges (leave 2 pixels empty around).
Same scale and same center point in every frame. Top-down 3/4 view.
Hard pixel edges, no anti-aliasing, no blur, no soft glow outside the shapes, max 24 colors, no text, no grid lines.
```

| 칸 F | 프레임 K | 격자 C × R | 캔버스 W × H | 블록 B |
|---|---|---|---|---|
| 32 | 4 | 2 × 2 | 1024 × 1024 | 16 |
| 64 | 4 | 2 × 2 | 1024 × 1024 | 8 |
| 64 | 6 | 3 × 2 | 1536 × 1024 | 8 |
| 96 | 6 | 3 × 2 | 1728 × 1152 | 6 |

---

## 2. 카드별 1단계(러프) 프롬프트

카드 하나에 **카드 그림 · 아이콘 · 투사체/이펙트**를 따로 뽑는다. 아이콘·투사체·이펙트도 1단계에서는 크기 조건 없이 "큰 그림 한 장"으로 받는다.

### 2.1 파이어볼 `fireball` — 투사체, 닿거나 벽에서 폭발(반경 60)

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a roaring fireball flying toward the viewer out of a sorcerer's open palm, orange and yellow flames with a white-hot core, embers, dark purple stone temple behind. Dramatic lighting, no text.` |
| 아이콘 | `Simple bold game skill icon: a single orange fireball with a short flame tail, white-hot center, dark outline, on plain dark background. Flat, readable, no text.` |
| 투사체 | `Pixel art sprite of a small fireball flying upward: round orange core, flickering flame tail trailing downward, bright yellow center. Single object on plain background, no text.` |
| 이펙트 `fireball_explode` | `Pixel art explosion animation idea, 6 stages in a row: small bright flash, expanding orange fireball ring, big burst with flying embers, smoke ring, fading smoke puffs, last sparks. Top-down view, plain background, no text.` |

### 2.2 아이스 샤드 `ice_shard` — 빠른 투사체, 맞으면 둔화 35% 1.5초

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: sharp crystal ice shards shooting forward through cold mist, pale cyan and white, frost forming on the ground, deep blue night background. No text.` |
| 아이콘 | `Simple bold game skill icon: three sharp light-blue ice crystals fanning upward, white highlights, dark outline, plain dark background. No text.` |
| 투사체 | `Pixel art sprite of one thin ice shard flying upward: diamond-shaped pale cyan crystal with a white tip, tiny frost sparkles trailing down. Plain background, no text.` |
| 이펙트 `ice_shard_hit` | `Pixel art hit effect idea, 4 stages: ice shard cracks, splinters burst outward, small frost cloud, fading sparkles. Pale cyan and white, plain background, no text.` |
| 이펙트 `slowed` (둔화 표시, 공용) | `Pixel art status effect idea, 4 looping frames: a thin icy ring on the ground under a character's feet with small frost crystals slowly circling, pale blue. Top-down 3/4 view, plain background, no text.` |

### 2.3 트리플 샷 `triple_shot` — 30도 부채꼴 3발

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: three glowing green-gold energy arrows fired at once in a fan shape from an ornate crossbow, motion streaks, forest ruins at dusk behind. No text.` |
| 아이콘 | `Simple bold game skill icon: three small arrows spreading upward in a fan, green and gold, dark outline, plain dark background. No text.` |
| 투사체 | `Pixel art sprite of one small glowing energy arrowhead flying upward, green-gold, short light trail downward. Plain background, no text.` |
| 이펙트 `triple_shot_hit` | `Pixel art small hit spark idea, 4 stages: green-gold star flash, cross-shaped sparks, small ring, fading dots. Plain background, no text.` |

### 2.4 랜스 `lance` — 아주 빠르고 멀리 가는 빛의 창, 20 피해

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a long spear made of holy golden light hurled forward, piercing through darkness, bright white tip, light streak behind, cathedral ruins. No text.` |
| 아이콘 | `Simple bold game skill icon: a diagonal golden light spear with a sharp white tip, dark outline, plain dark background. No text.` |
| 투사체 | `Pixel art sprite of a long thin golden light spear flying straight upward, sharp white spearhead at the top, short glowing trail downward. Plain background, no text.` |
| 이펙트 `lance_hit` | `Pixel art hit effect idea, 4 stages: sharp white-gold flash, light shards bursting outward, thin ring, fading glints. Plain background, no text.` |

### 2.5 스파크 `spark` — 짧은 사거리 큰 번개 구슬, 맞으면 40px 밀쳐냄

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a crackling ball of violet lightning held between two hands, arcs of electricity jumping out, purple storm clouds behind. No text.` |
| 아이콘 | `Simple bold game skill icon: a zigzag lightning bolt inside a violet energy orb, white core, dark outline, plain dark background. No text.` |
| 투사체 | `Pixel art sprite of a large round ball of violet lightning: white core, small electric arcs sticking out in all directions. Plain background, no text.` |
| 이펙트 `spark_hit` | `Pixel art electric impact idea, 4 stages: bright violet burst, lightning arcs shooting outward like a shockwave, crackling ring, fading sparks. Plain background, no text.` |

### 2.6 메테오 `meteor` — 상대가 선 자리에 0.8초 뒤 낙하(반경 76, 24 피해)

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a flaming meteor falling from a dark red sky onto a battlefield, glowing magic circle marking the impact point on the ground, sparks and smoke. No text.` |
| 아이콘 | `Simple bold game skill icon: a burning rock falling diagonally with a fire tail toward a small target ring, red and orange, dark outline, plain dark background. No text.` |
| 이펙트 `meteor_warn` (바닥 예고, 반복) | `Pixel art ground warning marker idea, 4 looping frames: a red-orange magic circle on the ground with runes, pulsing brighter, small embers rising. Top-down view (seen from above), plain background, no text.` |
| 이펙트 `meteor_impact` | `Pixel art meteor impact idea, 6 stages seen from above: rock hits ground with white flash, big fiery shockwave ring, cracked crater with flames, debris flying, smoke ring, fading embers. Plain background, no text.` |

### 2.7 블링크 `blink` — 누르는 방향으로 90px 순간이동

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a mage vanishing into violet light particles on one side and reappearing on the other side, afterimage silhouette, arcane purple runes. No text.` |
| 아이콘 | `Simple bold game skill icon: a dotted-outline circle on the left, a curved arrow, and a solid glowing violet circle on the right. Dark outline, plain dark background. No text.` |
| 이펙트 `blink` | `Pixel art teleport effect idea, 6 stages: violet rune circle appears at the feet, column of light particles rises, figure-sized flash, particles burst outward, ring shrinks, last few particles fade. Top-down 3/4 view, plain background, no text.` (게임은 떠난 자리에 1→6, 나타난 자리에 6→1 순서로 그린다) |

### 2.8 수호 결계 `barrier` — 4초 동안 피해 20 막는 보호막

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a knight-mage raising a hand, a golden hexagon-patterned dome barrier forming around them, incoming dark bolts shattering on it. No text.` |
| 아이콘 | `Simple bold game skill icon: a golden shield shape made of light with a vertical line in the middle, dark outline, plain dark background. No text.` |
| 이펙트 `barrier` (캐릭터를 감싸는 반복) | `Pixel art shield bubble idea, 4 looping frames: a translucent golden oval barrier around a small character, hexagon pattern shimmering, a bright highlight sliding around the edge. Empty inside (the character is drawn under it). Top-down 3/4 view, plain background, no text.` |

### 2.9 속박 덩굴 `vine_snare` — 느린 씨앗, 맞으면 1초 속박

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: thorny green vines bursting from the ground and wrapping around a running warrior's legs, glowing seed pod in the foreground, forest magic sparks. No text.` |
| 아이콘 | `Simple bold game skill icon: two twisting green vines with three small leaves, dark outline, plain dark background. No text.` |
| 투사체 | `Pixel art projectile idea: a dark green seed pod with two short curling vine tendrils trailing behind it, top-down view, pointing up, plain background, no text.` |
| 이펙트 `vine_snare_hit` | `Pixel art hit effect idea, 4 stages: seed cracks open, vines snap outward, leaves scatter, small green sparkles fade. Top-down 3/4 view, plain background, no text.` |

### 2.10 추적 구체 `homing_orb` — 상대 쪽으로 휘어 오는 구체

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a glowing teal orb with a curved dotted light trail bending around a pillar toward a fleeing target, arcane runes in the air. No text.` |
| 아이콘 | `Simple bold game skill icon: a teal glowing sphere at the end of a curved dotted trail, dark outline, plain dark background. No text.` |
| 투사체 | `Pixel art projectile idea: a small teal energy sphere with a bright white core and one tiny orbiting spark, plain background, no text.` |
| 이펙트 `homing_orb_hit` | `Pixel art hit effect idea, 4 stages: teal flash, ring of light expands, small shards scatter, fade. Top-down 3/4 view, plain background, no text.` |

### 2.11 회복의 빛 `heal` — 체력 16 회복

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a wounded adventurer kneeling inside a pillar of soft green-white light, small glowing crosses rising around them. No text.` |
| 아이콘 | `Simple bold game skill icon: a bright green-white cross inside a soft green circle of light, dark outline, plain dark background. No text.` |
| 이펙트 `heal` | `Pixel art heal effect idea, 6 stages: green ring appears at the feet, light column rises, small crosses float up, bright glow around the body, crosses drift higher, last sparkles fade. Top-down 3/4 view, plain background, no text.` |

### 2.12 질풍 `haste` — 3초 동안 이동 속도 40% 증가

| 그림 | 1단계 프롬프트 |
|---|---|
| 카드 그림 | `Dark fantasy pixel art game card illustration: a rogue dashing forward wrapped in pale blue wind streaks, dust kicked up behind, motion lines. No text.` |
| 아이콘 | `Simple bold game skill icon: three pale blue wind streaks ending in an arrow tip pointing right, dark outline, plain dark background. No text.` |
| 이펙트 `haste` (발밑 반복) | `Pixel art wind aura idea, 4 looping frames: pale blue wind arcs circling an oval on the ground around a character's feet, small leaves and dust swirling. Empty center. Top-down 3/4 view, plain background, no text.` |

---

## 3. 2단계 규격 표 (카드별로 1장 문장에 채울 값)

| 파일 | 종류(1장) | 최종 크기 | 프레임 | 2단계 `[ ]` 값 |
|---|---|---|---|---|
| `ui/cards/<id>.png` (12장) | 1.1 | 384 × 480 (또는 768 × 960) | — | — |
| `skills/icon/<id>.png` (12장) | 1.2 | 32 × 32 | — | — |
| `skills/projectile/vine_snare.png` | 1.3 | 16 × 16 | — | grid 16, block 64, about 12 long 10 wide |
| `skills/projectile/homing_orb.png` | 1.3 | 16 × 16 | — | grid 16, block 64, about 12 long 12 wide (둥근 공) |
| `skills/projectile/fireball.png` | 1.3 | 32 × 32 | — | grid 32, block 32, about 22 long 18 wide |
| `skills/projectile/ice_shard.png` | 1.3 | 16 × 16 | — | grid 16, block 64, about 14 long 7 wide |
| `skills/projectile/triple_shot.png` | 1.3 | 16 × 16 | — | grid 16, block 64, about 12 long 8 wide |
| `skills/projectile/lance.png` | 1.3 | 32 × 32 | — | grid 32, block 32, about 30 long 6 wide |
| `skills/projectile/spark.png` | 1.3 | 32 × 32 | — | grid 32, block 32, about 28 long 28 wide (둥근 공) |
| `skills/fx/fireball_explode.png` | 1.4 | 64칸 × 6 | 6 | 3 × 2, 1536 × 1024, B 8 |
| `skills/fx/ice_shard_hit.png` | 1.4 | 32칸 × 4 | 4 | 2 × 2, 1024 × 1024, B 16 |
| `skills/fx/triple_shot_hit.png` | 1.4 | 32칸 × 4 | 4 | 2 × 2, 1024 × 1024, B 16 |
| `skills/fx/lance_hit.png` | 1.4 | 32칸 × 4 | 4 | 2 × 2, 1024 × 1024, B 16 |
| `skills/fx/spark_hit.png` | 1.4 | 64칸 × 4 | 4 | 2 × 2, 1024 × 1024, B 8 |
| `skills/fx/slowed.png` | 1.4 | 32칸 × 4 (반복) | 4 | 2 × 2, 1024 × 1024, B 16 |
| `skills/fx/meteor_warn.png` | 1.4 | 64칸 × 4 (반복) | 4 | 2 × 2, 1024 × 1024, B 8 |
| `skills/fx/meteor_impact.png` | 1.4 | 96칸 × 6 | 6 | 3 × 2, 1728 × 1152, B 6 |
| `skills/fx/blink.png` | 1.4 | 64칸 × 6 | 6 | 3 × 2, 1536 × 1024, B 8 |
| `skills/fx/barrier.png` | 1.4 | 64칸 × 4 (반복) | 4 | 2 × 2, 1024 × 1024, B 8 |
| `skills/fx/vine_snare_hit.png` | 1.4 | 32칸 × 4 | 4 | 2 × 2, 1024 × 1024, B 16 |
| `skills/fx/homing_orb_hit.png` | 1.4 | 32칸 × 4 | 4 | 2 × 2, 1024 × 1024, B 16 |
| `skills/fx/heal.png` | 1.4 | 64칸 × 6 | 6 | 3 × 2, 1536 × 1024, B 8 |
| `skills/fx/haste.png` | 1.4 | 48칸 × 4 (반복) | 4 | 2 × 2, 1536 × 1536, B 16 |

`[프레임 설명]`은 2장의 1단계 이펙트 문장의 단계 설명을 그대로 옮긴다(예: "frame 1 small bright flash, frame 2 expanding ring, …").

**2단계 예시 — 파이어볼 폭발** (1단계에서 고른 폭발 그림을 첨부):

```
Keep the attached design: same shapes and colors. Turn it into an animation sheet.
Pixel art effect animation, transparent background (real alpha, no checkerboard).
Canvas 1536x1024 split into a grid of 3 columns x 2 rows of equal square cells; each cell is one frame.
Each cell represents a 64x64 pixel grid: every pixel is an exact 8x8 block.
Frames are read left to right, top to bottom: frame 1 small bright flash, frame 2 expanding orange fireball ring,
frame 3 big burst with flying embers, frame 4 smoke ring, frame 5 fading smoke puffs, frame 6 last sparks.
The effect is centered in every cell and never touches the cell edges (leave 2 pixels empty around).
Same scale and same center point in every frame. Top-down 3/4 view.
Hard pixel edges, no anti-aliasing, no blur, no soft glow outside the shapes, max 24 colors, no text, no grid lines.
```

---

## 4. 게임이 그리는 크기 (확인용)

| 그림 | 화면 크기(게임 px) | 비고 |
|---|---|---|
| 카드 그림 | 덱 칸 약 96 × 113, 목록 칸 약 72 × 78 | 가운데 맞춰 꽉 채우고 넘치는 가장자리는 자름 |
| 아이콘 | HUD 칸 약 64 × 40 | 칸에 늘려 그림 |
| 투사체 | 판정 지름 × 2.2 (파이어볼 26, 아이스 샤드·트리플 샷 15, 랜스 13, 스파크 48) | 위쪽 = 진행 방향으로 돌림. ASSET_SPEC 7장: 원본 크기로 그리게 바꿀 예정 |
| `fireball_explode` | 폭발 반지름 × 2.6 = 78 | |
| `meteor_warn` / `meteor_impact` | 반지름 × 2.2 = 84 / × 2.6 = 99 | |
| `blink`, `barrier` | 64 | 캐릭터 중심 기준 |
| `*_hit` | 그림 원래 크기 | 맞은 자리 중심, 0.32초 |
| `slowed` | 40 | 캐릭터 발밑 |

지금 `ui/cards/`·`skills/icon/`에는 카드 색 빛 + 문양으로 만든 임시 그림, `skills/projectile/`·`skills/fx/`에는 예전 코드 도형을 구운 임시 그림이 들어 있다. 같은 이름으로 덮어쓴다. 파일을 넣으면 다시 빌드할 필요 없이 다음 실행부터 보인다.

---

## 5. 후처리 스크립트 (2단계 결과 → 게임 파일)

격자 시트를 1/B로 줄이고(nearest) 칸을 왼쪽 → 오른쪽, 위 → 아래 순서로 한 줄로 이어 붙인다.

```python
# python grid_to_strip.py <AI 결과.png> <열 C> <행 R> <칸 F> <저장할 파일.png> [프레임 수 K]
import sys
from PIL import Image

src, cols, rows, cell, out = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), sys.argv[5]
frames = int(sys.argv[6]) if len(sys.argv) > 6 else cols * rows
im = Image.open(src).convert("RGBA")
im = im.resize((cols * cell, rows * cell), Image.NEAREST)   # 블록 → 1픽셀
strip = Image.new("RGBA", (cell * frames, cell), (0, 0, 0, 0))
for i in range(frames):
    x, y = i % cols, i // cols
    strip.paste(im.crop((x * cell, y * cell, (x + 1) * cell, (y + 1) * cell)), (i * cell, 0))
strip.save(out)
```

예: `python grid_to_strip.py explode_ai.png 3 2 64 assets/skills/fx/fireball_explode.png`

- 아이콘·투사체는 격자가 1칸이라 `1 1 32` / `1 1 16` 으로 같은 스크립트를 쓴다.
- AI 결과의 블록이 격자와 어긋나 있으면 먼저 잘라 맞춘다(ASSET_SPEC 6.6).
- 넣은 뒤 ASSET_SPEC 6.7 확인 목록을 본다(실제 알파, 크기, 위쪽 = 진행 방향).
