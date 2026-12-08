# temporary — 받은 임시 결과물 보관 (지우지 않음)

| 폴더 | 내용 | 적용한 곳 |
|---|---|---|
| `01_ryuheon_fx_rows9-12` | 류헌 이펙트 시트 9~12행(비도·궁극기 베기/단검/수리검). 코드로 그린 임시 그림 + 생성 스크립트 | `assets/raw/ryuheon/ryuheon_64.png`(12행), `ryuheon_fx_*.png`, `assets/characters/ryuheon/icon/basic.png`·`ult.png` |
| `02_ryuheon_cutin_4frames` | 류헌 궁극기 컷신 4컷(1920×1080 투명). 컨셉 그림을 오려 코드로 효과를 더한 임시 그림 | 03으로 교체됨 |
| `03_ryuheon_cutin_6frames` | 류헌 궁극기 컷신 6컷(1920×1080 투명). 02와 같은 방식. 스크립트 `_1` = 처음 버전, `_2` = 6컷째를 고친 최종본 | `assets/characters/ryuheon/cutin/1~6.png`, 스크립트(`_2`)는 `assets/raw/ryuheon/gen_ryuheon_cutin.py` |
| `04_nova_cutin_6frames` | 노바 궁극기 컷신 6컷(1920×1080 투명). 컨셉 그림을 오려 렌즈·조준선·빛 조각을 코드로 더한 임시 그림 | `assets/characters/nova/cutin/1~6.png`, 스크립트는 `assets/raw/nova/gen_nova_cutin.py` |
| `05_persephone_cutin_6frames` | 페르세포네 궁극기 컷신 6컷(1920×1080 투명). 장미 채찍을 휘두르는 임시 그림 | `assets/characters/persephone/cutin/1~6.png`, 스크립트는 `assets/raw/persephone/gen_persephone_cutin.py` |
| `06_nova_cutin_v2_persephone_slash` | 노바 궁극기 컷신 v2 6컷(1920×1080 투명) + 페르세포네 참격 그림 `persephone_fx_slash_sheet.png`(2172×724, 3줄: 나타남/가득/사라짐) | 노바: `assets/characters/nova/cutin/1~6.png`(이전 v1은 `assets/raw/nova/cutin_v1/`). 참격: 원본 `assets/raw/persephone/persephone_fx_slash_sheet.png` → `characters/persephone/fx/slash_1~3.png` |
| `07_character_illust_gallery` | 캐릭터 5명 소개 일러스트 갤러리 한 장(1122×1402, 받은 이름 `紫色のゴシックキャラクターギャラリー.png` → `character_illust_gallery.png`). 칸별로 4:5로 잘라 832×1040으로 저장, 스크립트 `gen_character_illust.py` | `assets/characters/<id>/illust.png` (노바·류헌·오스카 크루시아·페르세포네·나자르) |
