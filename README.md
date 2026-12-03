# netpr-pixel-arena

네트워크 프로그래밍 텀프로젝트 — Java Swing + Java Socket(TCP) 기반 2D 탑다운 실시간 1:1 대전 게임.

## 개요

- **서버 1개(터미널) + 클라이언트 2개 이상(Swing 창)** 구조다. 우선 한 PC 안(127.0.0.1)에서만 접속한다.
- 클라이언트는 **키 입력과 선택만** 서버로 보낸다. 이동·발사·충돌·피해·승패는 **서버가 판정**하고 결과를 두 클라이언트에 보낸다.
- 대전은 1:1이고, 클라이언트가 많으면 여러 경기가 동시에 진행된다.
- 각 플레이어는 항상 **자기가 화면 아래쪽**, 상대가 위쪽(180도 뒤집힌 모습)으로 보인다.

자세한 요구사항은 [`docs/NETWORK_GAME_AGENT_SPEC.md`](docs/NETWORK_GAME_AGENT_SPEC.md)를 참고한다.

> `assets/`의 캐릭터·이펙트·전장 이미지는 GPT·Claude 등 AI 도구로 생성한 뒤 편집했다.

## 실행 방법

Java 21이 필요하다. 저장소 루트에서 터미널을 3개 연다.

```powershell
# 터미널 1: 서버 (로그가 이 터미널에 찍힌다)
.\server.bat

# 터미널 2, 3: 클라이언트 (플레이어마다 하나씩)
.\client.bat
```

- 서버를 먼저 켠다. 클라이언트는 `시작`을 누를 때 `127.0.0.1:7777`로 접속한다.
- 한 PC에서 두 창을 같이 조작할 수 있다. 대전 중 키는 창 포커스와 관계없이 읽고(Windows), 먼저 뜬 창이 **1P**(WASD 이동, J·K·L 스킬, H 궁극기), 다음 창이 **2P**(방향키 이동, 넘버패드 1·2·3 스킬, 넘버패드 0 궁극기)다. 창 제목에 1P/2P가 표시된다. 넘버패드는 Num Lock을 켠다.
- 두 스크립트는 실행 전에 자동으로 빌드한다(`gradlew jar`).
- macOS/Linux 또는 스크립트 없이: `./gradlew -q runServer`, `./gradlew -q runClient`
- 테스트: `.\gradlew.bat test`

### 플레이 순서

1. **타이틀**: 닉네임 입력 → `시작` (닉네임은 필수, 접속 중인 사람과 중복 불가)
2. **메인**: 하단 탭 3개
   - `캐릭터 · 스킬 · 키`: 캐릭터 1개, 스킬 카드 3장, 키 설정
   - `빠른 매칭`: 대기열에 먼저 온 두 명이 바로 경기
   - `방 목록`: 방 만들기 / 입장 → 둘 다 `준비`하면 경기
3. **대전**: 이동 `W A S D`, 스킬 `J K L`, 궁극기 `H`. 기본 공격은 쿨타임마다 자동 발사. `Esc` 기권
4. **결과**: 승패와 양쪽이 준 피해량 → `메인으로`

## 구조

```text
src/main/java/pixelarena/
  common/   서버·클라이언트 공용
    Game.java        규칙 상수, 입력 행동(Action), 능력 칸(Ability), 상태 스냅숏
    GameData.java    캐릭터·스킬·카드 정의와 로더, 선택(Loadout) 검증
    Net.java         메시지 정의 + TCP 연결(Connection)
  server/
    GameServer.java      진입점. 서버에 하나씩 있는 객체를 만들어 연결하고 접속을 받는다
    ServerLog.java       서버 터미널 로그
    PlayerRegistry.java  닉네임 검사·등록, 접속자 목록
    Matchmaker.java      빠른 매칭 + 방
    net/                 클라이언트와 메시지를 주고받는 쪽
      ClientSession.java  접속 하나: 받은 메시지를 로비나 경기로 넘긴다
      MatchRunner.java    경기 한 판 돌리기: 60Hz로 Battle 진행, 입력 반영, 상태 전송
    battle/              전투 규칙 (네트워크를 모른다)
      Battle.java          전장: 캐릭터·투사체·이펙트를 매 틱 순서대로 움직임, 궁극기 정지, 피해, 승패, 화면 정보
      BattleTools.java     캐릭터가 쓰는 전투 도구(인터페이스, Battle이 구현): 피해·투사체·이펙트·상대 찾기
      GameCharacter.java   캐릭터 공통 부모: 위치·체력·이동, 버프/디버프, 쿨타임, 카드 슬롯 3칸
      CardSkill.java       카드 스킬 한 장: 쿨타임 + 투사체
      Projectile.java      투사체: 스스로 날아가고 닿으면 피해
      StatusEffect.java    버프/디버프 종류 (숨음·속박·둔화·이속 강화 …)
      Hitbox.java          충돌 계산
      character/           캐릭터별 클래스 (Nova.java 등, extends GameCharacter): 기본 공격·궁극기
  client/
    ClientMain.java  진입점. 화면 전환, 서버 연결, 음소거 상태
    TitleScreen / MainScreen / CardTab / KeyPanel / ResultScreen
    Keys.java        키 설정, 동시 입력 추적, 포커스 없이 키 읽기(한 PC 두 창)
    Ui.java          공통 색·위젯
    Sprites.java     캐릭터 그림 한 벌(동작·이펙트) 읽기
    battle/          대전 화면
      BattleScreen.java    화면 갱신, 시점 변환, 캐릭터 그리기(동작 선택), 피격 번쩍임
      CutinRenderer.java   궁극기 컷인(그림 미리 준비 포함)
      Hud.java             아래 HUD: 체력, 시간, 기술 칸
      ArenaArt.java        임시 전장 배경
      effect/              기술 이펙트
        EffectRenderer.java  이펙트 종류별로 캐릭터 클래스에 넘김, 주인 색 테두리, 투사체
        FxDraw.java          그림 놓기 공통(칸, 빔, 발밑, 회전)
        CharacterFx.java     캐릭터 이펙트 공통(서버 character/ 와 짝)
        NovaFx / RyuheonFx / OscarCruciaFx / PersephoneFx / NazarFx
src/main/resources/data/*.properties   캐릭터·스킬·카드 수치
assets/              이미지 에셋 (없으면 임시 도형으로 그림). raw/ = 원본 시트·JSON·미리보기
```

### 핵심 설계

- **서버 권한:** 클라이언트는 누르고 있는 행동의 비트 마스크(`Net.Input`)만 보낸다. 누가 보냈는지는 서버가 TCP 연결로 판단하므로 남의 입력을 흉내 낼 수 없다.
- **시점 변환은 두 곳에서 한 번씩만:** 입력 방향은 *내 화면 기준*(위 = 상대 쪽)으로 보내고, 서버(`GameCharacter.move`)가 월드 방향으로 바꾼다. 그릴 때는 클라이언트(`BattleScreen.viewX/viewY`)가 위쪽 플레이어 화면만 180도 돌린다.
- **메시지:** `Net`의 record를 Java 직렬화(ObjectStream)로 주고받는다. 받을 때는 허용한 클래스만 역직렬화한다.
- **스레드:** 연결마다 수신·송신 스레드를 따로 둔다. 서버 틱은 스레드 하나가 모든 경기를 60Hz로 돌린다. 클라이언트 화면 갱신은 EDT에서만 한다.
- **서버 로그:** `[시:분:초.밀리초] [종류] 내용` 형식. 터미널 인코딩을 자동으로 따른다. 입력은 키 상태가 바뀔 때만 찍는다.

```text
[15:57:51.084] 서버 시작: 127.0.0.1:7777 (틱 60Hz) · 종료: Ctrl+C
[15:58:02.311] [입장] alice (/127.0.0.1:50570) · 접속 1명
[15:58:10.120] [매치#1 시작] alice(스트라이커 / 파이어볼,랜스,스파크) vs bob(가디언 / ...)
[15:58:11.004] [입력] 매치#1 alice: 위+스킬 1
[15:58:11.530] [피격] 매치#1 alice → bob 파이어볼 14 피해 (남은 체력 126)
[15:58:40.918] [매치#1 종료] alice 승리 · 체력 0으로 쓰러짐 (남은 체력 alice 63 / bob 0, 피해량 alice 140 / bob 37)
```

## 에셋 교체

데이터 파일의 `image` 경로(`assets/` 기준)에 PNG를 넣으면 적용된다. 크기·기준점 규격과 AI 프롬프트는 [docs/ASSET_SPEC.md](docs/ASSET_SPEC.md).

| 대상 | 경로 예 |
|---|---|
| 전장 | `assets/arenas/default.png` (384×624, 바닥·벽 포함 한 장, 아래쪽 = 내 진영. 배치는 `template_guide.png`) |
| 캐릭터 | `assets/characters/<id>/` — `motion/`(동작 한 줄씩 + `motion.json`), `fx/`(기술 이펙트), `cutin/`(궁극기 컷신 `1.png` …), `icon/`(`basic.png`·`ult.png`). 64칸, 발바닥 y = 60. 내 캐릭터는 뒷모습, 상대는 정면 |
| 원본 시트 | `assets/raw/<id>/` (게임은 읽지 않음). 고치면 `python tools/export_character_art.py`로 `motion/`·`fx/`를 다시 내보낸다 |
| 카드 스킬 | `assets/skills/icon/<id>.png`(HUD 칸), `assets/skills/projectile/<id>.png`(투사체, 이미지 위쪽 = 진행 방향) |

## 임시값 / 아직 안 정한 것

| 항목 | 현재 처리 | 위치 |
|---|---|---|
| 캐릭터·카드 수와 수치 | 캐릭터 5종 확정(노바·류헌·오스카 크루시아·페르세포네·나자르), 5종 모두 데이터·그림 있음. 카드 5장, 모든 수치 임시 | `data/*.properties` |
| 기술 수치 | 5종 모두 기술 동작은 명세 5.1대로, 수치는 모두 임시값(조준 지연, 강화 시간·비율, 비도 박힘·피격선 시간, 역장·실·보호막 수치 등) | `character_skills.properties` |
| 궁극기 정지 | 2초(확정), 컷신 연출 시간은 임시값 | `Game.ULT_FREEZE_MS`, `CutinRenderer` |
| 이동 속도 | 데이터 값 × 1.5 | `Game.MOVE_SPEED_SCALE`, `GameCharacter.move` |
| 스킬 '앞쪽' | 상대 진영 방향 고정 | `BattleTools.fireProjectile` (구현 `Battle`) |
| 카드 중복 장착 | 금지(확정), 3장 | `Game.ALLOW_DUPLICATE_CARDS` |
| 전장 크기 / 틱 | 활동 영역 264×552(확정), 60Hz (120Hz는 테스트 후) | `Game` |
| 스킬 사거리·크기 | 예전 600×1000 전장 기준이라 다시 맞춰야 함 | `character_skills.properties`, `cards.properties` |
| 충돌 범위 | 몸통 사각형 24×38(확정), 투사체는 원 | `Game.BODY_HALF_W/H`, `Projectile.tick` |
| 승리 조건 | 단판. 체력 0이면 패배(동시면 무승부), 3분 지나면 체력 많은 쪽 승리(같으면 무승부) — 확정 | `Battle.checkFinish` |
| 음소거 | 버튼과 상태만 있음. 소리 에셋은 아직 없음 | `ClientMain.playSound` |
| 후속 기능 | 닉네임 저장, 키 설정 저장, 관전, 다른 PC 접속 | - |

## 직접 확인이 필요한 항목

자동 테스트(엔진 규칙, 실제 소켓으로 매칭·방·경기 흐름, 키 처리, 시점 렌더링)로 확인하지 못하는 부분이다.

- 실제 창 3개(서버 터미널 + 클라이언트 2)로 타이틀 → 매칭/방 → 대전 → 결과 → 메인 흐름
- 실제 키보드에서 이동 + 스킬 동시 입력, 키 변경
- 60Hz에서 화면 움직임이 부드러운지, 이동 속도 1.5배(`Game.MOVE_SPEED_SCALE`) 체감
- 서버 터미널(PowerShell / cmd)에서 한글 로그가 깨지지 않는지

## 커밋 메시지 규칙

`<타입>: <한글 설명>` — `feat` / `fix` / `refactor` / `docs` / `test` / `chore`
