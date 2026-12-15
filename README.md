# netpr-pixel-arena

네트워크 프로그래밍 텀프로젝트 — Java Swing + Java Socket(TCP) 기반 2D 탑다운 실시간 1:1 대전 게임.

## 개요

- **서버 1개(터미널) + 클라이언트 2개 이상(Swing 창)** 구조다. 한 PC 안(127.0.0.1:7777)에서만 접속한다.
- 클라이언트는 **키 입력과 선택만** 서버로 보낸다. 이동·발사·충돌·피해·승패는 **서버가 판정**하고 결과를 두 클라이언트에 보낸다.
- 대전은 1:1이고, 클라이언트가 많으면 여러 경기가 동시에 진행된다.
- 각 플레이어는 항상 **자기가 화면 아래쪽**, 상대가 위쪽(180도 뒤집힌 모습)으로 보인다.

자세한 요구사항은 [`docs/NETWORK_GAME_AGENT_SPEC.md`](docs/NETWORK_GAME_AGENT_SPEC.md)를 참고한다.

> `assets/`의 캐릭터·이펙트·전장 이미지는 GPT·Claude 등 AI 도구로 생성한 뒤 편집했다.
> 에셋 추가는 끝났다. 지금 `assets/`에 있는 그림이 최종이고, 그림이 없을 때 대신 그리는 코드는 두지 않는다.

## 실행 방법

Java 21이 필요하다. 저장소 루트에서 터미널을 3개 연다.

```powershell
# 터미널 1: 서버 (로그가 이 터미널에 찍힌다)
.\server.bat

# 터미널 2, 3: 클라이언트 (플레이어마다 하나씩)
.\client.bat
```

- 서버를 먼저 켠다. 클라이언트는 이 PC의 서버(`127.0.0.1:7777`)에 접속한다.
- 닉네임·키·덱·캐릭터·소리 설정은 다음 실행에도 남는다.
- 한 PC에서 두 창을 같이 조작할 수 있다. 대전 중 키는 창 포커스와 관계없이 읽고(Windows), 먼저 뜬 창이 **1P**(WASD 이동, J·K·L 스킬, H 궁극기), 다음 창이 **2P**(방향키 이동, 넘버패드 1·2·3 스킬, 넘버패드 0 궁극기)다. 창 제목에 1P/2P가 표시된다. 넘버패드는 Num Lock을 켠다.
- 두 스크립트는 실행 전에 자동으로 빌드한다(`gradlew jar`).
- macOS/Linux 또는 스크립트 없이: `./gradlew -q runServer`, `./gradlew -q runClient`
- 테스트: `.\gradlew.bat test`
- 개발 확인용 판정 사각형: `java -Dpixelarena.debug=true -jar build\libs\pixel-arena.jar`

### 배포본 만들기

| 명령 | 결과 | 받는 사람 |
|---|---|---|
| `.\gradlew.bat packageWindows` | `build/distributions/PixelArena-windows-<버전>.zip` — `PixelArena.exe`(게임), `PixelArenaServer.exe`(서버), Java 포함 | Java 설치 불필요 (Windows) |
| `.\gradlew.bat distZip` | `build/distributions/PixelArena-<버전>.zip` — jar, 그림, `PixelArena.bat`, `PixelArena-Server.bat` | Java 21 필요 |

압축을 풀고 실행하면 된다. 플레이어용 안내는 `dist/README.txt`(배포본에 같이 들어감). 버전은 `build.gradle.kts`의 `version`이고 타이틀 화면 오른쪽 아래에 보인다.

### 플레이 순서

1. **타이틀**: 닉네임 입력 → `시작` (닉네임은 필수, 접속 중인 사람과 중복 불가)
2. **메인**: 위쪽 바(닉네임·전적·`키 설정`·음소거) + 하단 탭 3개
   - `카드`: 스킬 카드 12장 중 3장 고르기(덱 1·2·3번 칸 = 스킬 1·2·3 키)
   - `캐릭터 · 매칭`: 캐릭터 1개 고르기 + 빠른 매칭(대기열에 먼저 온 두 명이 바로 경기)
   - `방 목록`: 방 만들기 / 입장 → 둘 다 `준비`하면 경기
3. **대전**: 이동 `W A S D`, 스킬 `J K L`, 궁극기 `H`. 기본 공격은 쿨타임마다 자동 발사. `Esc` 기권
4. **결과**: 결과 그림(`assets/ui/result_*.png`) 위에 양쪽 남은 체력 → `메인으로`

## 구조

```text
src/main/java/pixelarena/
  common/   서버·클라이언트 공용
    Game.java        규칙 상수(전장 크기, 틱, 제한 시간, 궁극기 정지 2초), 입력 행동(Action), 상태 자료형(Snapshot, PlayerView, EffectView/EffectKind …)
    GameData.java    data/*.properties 읽기, 선택(Loadout) 검증. 기술의 표준 칸 밖의 키는 params 로(skill.param("키"))
    Net.java         메시지 정의(record, Msg 로 묶음)
    Connection.java  TCP 연결 하나: 수신·송신 스레드, Java 직렬화 + 허용 클래스 필터
  server/
    GameServer.java      진입점. 서버에 하나씩 있는 객체(접속자 목록·매칭·틱 스레드·로비 잠금)를 만들고 접속을 받는다
    ServerLog.java       서버 터미널 로그(시각, 터미널 인코딩)
    PlayerRegistry.java  닉네임 검사·등록, 접속자 목록
    Matchmaker.java      빠른 매칭 + 방. 두 명이 모이면 MatchRunner 시작 (잠금 순서: 로비 → MatchRunner)
    ClientSession.java   접속 하나: 받은 메시지를 로비(로비 잠금 안)나 진행 중인 경기(잠금 없이)로 넘긴다
    MatchRunner.java     경기 한 판: 60Hz로 Battle 진행, 받는 사람별 상태·이벤트 전송(숨은 상대 정보 걸러냄), 기권·끊김, 결과
    battle/              전투 규칙 (네트워크를 모른다)
      Battle.java          전장: 캐릭터 둘(id → 캐릭터 클래스)·투사체·잠깐 이펙트를 매 틱 움직임, 궁극기 정지·컷신, 승패, 받는 사람별 상태(snapshot).
                           캐릭터가 쓰는 도구도 여기: damage(받는 피해 계산 순서는 명세 5장), fireProjectile, addTimedEffect, effect, markOpponent(상대 자리 예고, 숨었으면 무작위)
      GameCharacter.java   캐릭터 공통 부모: 위치·체력·보호막·이동, 누르는 키, 버프/디버프, 쿨타임, 기본 공격 시전(castMs), 카드 3칸.
                           자식이 구현: basicAttack, ultimateAttack, update, onStatusEnded, addEffects, incomingDamage
      Projectile.java      투사체(카드 스킬): 스스로 날아가고 닿으면 피해(폭발·둔화·밀쳐냄)
      StatusEffect.java    버프/디버프 종류(ROOT, SLOW, HIDDEN, VULNERABLE …)와 다시 걸 때 규칙
      Hitbox.java          충돌 계산(원, 직선 띠, 선분 띠, 세로 기둥, 가로 띠)
      character/           캐릭터별 기본 공격·궁극기 (Nova, Ryuheon, OscarCrucia, Persephone, Nazar)
  client/
    ClientMain.java      진입점. 화면 전환(타이틀 → 메인 → 대전 → 결과), 서버 연결·메시지 처리, 그림 폴더 찾기, 전적, 음소거
    Settings.java        다음 실행에도 남는 설정(닉네임·키·덱·캐릭터·소리)
    Keys.java            키 설정, 동시 입력 추적, 포커스 없이 키 읽기(한 PC 두 창)
    Outcome.java         경기 결과(승리·패배·무승부) 판정과 그에 딸린 문구·효과음·결과 그림·색
    screen/              대전 밖 화면
      TitleScreen.java     타이틀: 캔버스 528×990, 배경 그림 + 구운 판·버튼 + 닉네임 입력 칸(Swing)
      MainScreen.java      메인: 고정 캔버스 528×990, 위쪽 바 + 가운데 탭 + 아래 탭 버튼 3개, 매칭·방 동안 잠금
      Tab.java             가운데 탭 공통(바탕 그림, 버튼 목록, 마우스)
      CardTab.java         카드 탭: 구운 카드 앞면 12장 + 덮개(장착 중·고름·마우스) + 설명 칸
      MatchTab.java        캐릭터·매칭 탭: 캐릭터마다 구운 화면 한 장 + ◀ ▶ · 빠른 매칭
      RoomTab.java         방 탭: 방 목록·만들기·입장 / 방 안(두 사람, 준비, 나가기)
      KeyPanel.java        키 설정 창
      ResultScreen.java    결과: 캔버스 528×990, 결과 그림 + 구운 줄 판 위에 양쪽 남은 체력
    battle/              대전 화면
      BattleScreen.java    대전 화면: 화면 갱신, 시점 변환(viewX/viewY), 캐릭터 동작 선택(pose), 피격 번쩍임
      BattleOverlay.java   대전 연출: 시작(두 사람 컷인 띠 + VS → READY → FIGHT!), 상대 체력 막대, 피해 숫자, 흔들림, 위험 표시, 끝 문구 + 리본
      Hud.java             대전 화면 아래 HUD: 틀은 구운 그림, 체력·보호막 막대, 남은 시간, 기술 칸 쿨타임
      EffectRenderer.java  기술 이펙트: 주인 색 테두리 그림(blue/·red/) 고르기, 투사체, 그림 놓기 공통, 한 자리에 그림 한 장인 것은 표(effects.properties)대로
      NovaFx.java …        캐릭터별 이펙트(NovaFx, RyuheonFx, OscarFx, PersephoneFx, NazarFx, 서버 character/ 와 짝): 빔·띠·역장·궁극기 칸
      CutinRenderer.java   궁극기 컷인·시작 연출 띠: 기운 띠 + 미리 기울여 구운 키프레임(cutin/tilt/)
    asset/               그림·소리
      Assets.java          그림 읽기·캐시(assets/), 캐릭터 그림(Sprites), 데이터에 적힌 캐릭터·카드 색
      Sprites.java         캐릭터 그림 한 벌(동작 줄 + motion.json, 이펙트). 일부 캐릭터는 정면 그림 좌우 반전
      Sound.java           효과음 재생: assets/sounds/*.wav 를 읽어 출력 하나에 여러 소리를 섞음
    ui/                  화면 공통
      Ui.java              Swing 위젯(키 설정 창·대화상자의 버튼·입력 칸·판)
      Draw.java            그리기 도구: 글자 맞춤(text·centered·middle), 테두리·그림자 글자, 표, 깎은 모서리, 색 섞기, 선명한 축소
      Colors.java          화면 색 모음(코드가 직접 칠하는 색, 캐릭터·카드 색은 데이터)
      Canvas.java          고정 크기 캔버스를 창에 맞춰 키워 그리기 + 마우스 좌표 변환 + 버튼 마우스 처리
      Button.java          캔버스 위 버튼: 구운 그림을 상태(기본·마우스·누름·꺼짐·고름)별로
      ScreenFx.java        창 전체 위 층: 화면 전환 페이드, 위쪽 알림
src/main/resources/data/
  characters.properties        캐릭터 5종: 이름, 그림 폴더(art), 체력, 이동 속도, 기본 공격·궁극기 ID
  character_skills.properties  캐릭터 기술 수치. 기술별 키 설명은 파일 안 주석
  cards.properties             스킬 카드 12장 수치(kind = 쓰는 방식)
  effects.properties           한 자리에 그림 한 장인 이펙트: 그림, 칸, 자리, 크기, 투명도(클라이언트)
assets/              이미지 에셋. raw/ = 원본 시트·초안(게임이 읽지 않음)
tools/export_character_art.py  원본 시트 → assets/characters/<id>/motion·fx 내보내기(이펙트 이름 ↔ 시트 칸 표 FX)
```

### 새 기술을 넣는 방법

1. `character_skills.properties`에 기술과 필요한 키를 추가한다(새 키는 자동으로 `params`).
2. 판정: 그 캐릭터의 `server/battle/character/Xxx.java`에 넣는다. 사용은 `basicAttack`·`ultimateAttack`, 진행 중인 기술은 `update`. 피해·투사체·이펙트는 `Battle`의 `damage`·`fireProjectile`·`addTimedEffect`로 남긴다. 화면에 보일 상태는 `Game.EffectKind`에 종류를 추가하고 `addEffects`에서 `Battle.effect(...)`로 내보낸다. 버프/디버프는 `StatusEffect`에 추가하고 `apply`로 건다. 충돌 계산은 `Hitbox`.
   - 새 캐릭터: `Xxx extends GameCharacter`를 만들고 `Battle.create()`와 `GameCharacter`의 `UPDATE_ORDER`·`EFFECT_ORDER`에 ID를 넣는다. `EFFECT_ORDER`는 클라이언트가 겹쳐 그리는 순서다.
3. 그리기: 한 자리에 그림 한 장이면 `effects.properties`에 한 줄을 추가한다. 길이·각도가 바뀌면 `client/battle/EffectRenderer.java`의 `draw` 안 `switch`에서 그 캐릭터 클래스(`XxxFx`)로 넘기고 거기에 그리기를 추가한다. 바닥에 깔리는 것이면 `onGround`에도 넣는다. 그림은 `tools/export_character_art.py`의 `FX` 표에 이름과 시트 칸을 적고 내보낸 뒤 `Sprites.fx("이름", 프레임)`으로 읽는다.
4. 꼭 필요하면 `server/battle/BattleTest`에 판정 테스트를 추가한다.

### 화면 확인 방법

- `server.bat` 후 `client.bat` 두 번. 또는 `gradlew runServer` / `gradlew runClient`.
- 자동으로 확인할 때는 클라이언트 창의 컴포넌트를 직접 눌러 매칭하고, 키 입력은 `KeyboardFocusManager`의 디스패처에 보내고, 창 내용을 PNG로 저장하는 작은 Java 드라이버를 썼다(저장소에는 없음). 궁극기 연출은 이렇게 시각을 정해 캡처해서 확인했다.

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

데이터 파일의 `image` 경로(`assets/` 기준)에 PNG를 넣으면 적용된다. 크기·기준점 규격과 AI 프롬프트는 [docs/ASSET_SPEC.md](docs/ASSET_SPEC.md), 스킬 카드 그림·이펙트 프롬프트는 [docs/CARD_ART_PROMPTS.md](docs/CARD_ART_PROMPTS.md).

| 대상 | 경로 예 |
|---|---|
| 전장 | `assets/arenas/<id>.png` 5장: `temple`, `astral_sanctum`, `frost_citadel`, `lava_fortress`, `moss_ruins` (384×624, 그린 그림은 2배 768×1248. 바닥·벽 포함 한 장, 아래쪽 = 내 진영. 배치는 `template_guide.png`). 목록은 `Game.ARENAS`. 경기마다 서버가 무작위로 고른다 |
| 캐릭터 | `assets/characters/<id>/` — `motion/`(동작 한 줄씩 + `motion.json`), `fx/`(기술 이펙트), `cutin/tilt/`(기울여 구운 궁극기 컷신, 원본 `1.png` …은 `assets/raw/characters/<id>/cutin/`), `icon/`(`basic.png`·`ult.png`). 64칸, 발바닥 y = 60. 내 캐릭터는 뒷모습, 상대는 정면 |
| 원본 시트 | `assets/raw/characters/<id>/` (게임은 읽지 않음). 고치면 `python tools/export_character_art.py`로 `motion/`·`fx/`를 다시 내보낸다 |
| 카드 스킬 | `assets/skills/icon/<id>.png`(HUD 칸), `assets/skills/projectile/<id>.png`(투사체, 이미지 위쪽 = 진행 방향) |

## 정해진 값

| 항목 | 값 | 위치 |
|---|---|---|
| 캐릭터·카드 | 캐릭터 5종(노바·류헌·오스카 크루시아·페르세포네·나자르), 카드 12장(명세 5.3) | `data/*.properties` |
| 기술·카드 수치 | 명세 5.1·5.3, 체력·이동 속도·사거리·크기 포함 | `character_skills.properties`, `cards.properties` |
| 궁극기 정지 | 2초, 컷신 키프레임 한 장 0.12초 | `Game.ULT_FREEZE_MS`, `CutinRenderer` |
| 이동 속도 | 데이터 값 × 1.5 | `Game.MOVE_SPEED_SCALE`, `GameCharacter.move` |
| 스킬 '앞쪽' | 상대 진영 방향 고정 | `Battle.fireProjectile` |
| 카드 장착 | 3장, 중복 금지 | `Game.ALLOW_DUPLICATE_CARDS` |
| 전장 크기 / 틱 | 활동 영역 264×552, 60Hz | `Game` |
| 충돌 범위 | 몸통 사각형 24×38, 투사체는 원 | `Game.BODY_HALF_W/H`, `Projectile.tick` |
| 승리 조건 | 단판. 체력 0이면 패배(동시면 무승부), 3분 지나면 체력 많은 쪽 승리(같으면 무승부) | `Battle.checkFinish` |
| 효과음 | `assets/sounds/` wav 17종(버튼·피격·카드·시작·결과·초읽기). 피격음은 작게, 기본 공격·궁극기는 소리 없음 | `Sound`, `ClientMain.playSound` |
| 하지 않는 것 | 전적 저장, 관전, 다른 PC 접속(한 PC 안에서만), 재대전 | - |

## 직접 확인이 필요한 항목

자동 테스트(핵심 전투 규칙, 실제 소켓으로 매칭·방·경기 흐름, 키 입력, 시점 렌더링)로 확인하지 못하는 부분이다.

- 실제 창 3개(서버 터미널 + 클라이언트 2)로 타이틀 → 매칭/방 → 대전 → 결과 → 메인 흐름
- 실제 키보드에서 이동 + 스킬 동시 입력, 키 변경
- 60Hz에서 화면 움직임이 부드러운지, 이동 속도 1.5배(`Game.MOVE_SPEED_SCALE`) 체감
- 서버 터미널(PowerShell / cmd)에서 한글 로그가 깨지지 않는지

## 커밋 메시지 규칙

`<타입>: <한글 설명>` — `feat` / `fix` / `refactor` / `docs` / `test` / `chore`
