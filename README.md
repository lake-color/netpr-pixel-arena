# netpr-pixel-arena

네트워크 프로그래밍 텀프로젝트 — Java Swing + Java Socket(TCP) 기반 2D 탑다운 실시간 1:1 대전 게임.

## 개요

- 두 플레이어가 캐릭터 1개와 스킬 카드 3장을 선택해 세로형 전장에서 대전한다.
- **로컬 모드:** PC 1대 / 클라이언트 1개 / 키보드 1개로 2인 플레이.
- **멀티 모드:** PC 2대 / 클라이언트 2개가 동일 서버 세션에 접속해 플레이.
- 모든 게임 판정은 **서버 권한**으로 처리하며, 각 플레이어는 항상 **자기 진영이 화면 아래쪽**에 보인다.

자세한 요구사항은 [`docs/NETWORK_GAME_AGENT_SPEC.md`](docs/NETWORK_GAME_AGENT_SPEC.md)를 참고한다.

## 기술 스택

- Java 21
- Java Swing (GUI)
- Java Socket (TCP)
- Gradle 9 (Wrapper 포함, Kotlin DSL) / JUnit 5

## 실행 방법

```bash
# 클라이언트 (모드 선택 화면부터 시작, 자동 접속 없음)
./gradlew :client:run

# 멀티 모드 전용 서버 (기본 포트 7777)
./gradlew :server:run
./gradlew :server:run --args="9000"   # 포트 지정

# 테스트
./gradlew test
```

Windows에서는 `gradlew.bat`를 사용한다.

- **로컬 모드:** 클라이언트 하나만 실행 → `로컬 모드` 선택. 같은 프로세스 안에 내장 서버가 자동으로 뜬다.
- **멀티 모드:** 서버를 먼저 실행 → 각 PC에서 클라이언트 실행 → `멀티 모드` → 서버 주소 입력 → 접속.

## 모듈 구조

```text
shared/   클라이언트·서버 공용
  data/       CharacterDefinition, SkillDefinition, SkillCardDefinition, GameData(데이터 파일 로더)
  model/      Side, InputAction, AbilitySlot, 스냅숏(GameSnapshot 등)
  protocol/   Message(메시지 정의), MessageCodec(길이 접두 프레이밍), Connection(송수신 스레드)
  rules/      GameRules(임시값 모음), FacingMode
  resources/data/*.properties   캐릭터·스킬·카드 정의 데이터
server/   서버 권위 게임 엔진 + TCP 서버
  engine/     GameWorld(규칙·판정), PlayerState, ProjectileState, LoadoutValidator
  GameSession(대기실→전투→종료), GameServer(접속·매칭), ServerMain
client/   Swing 클라이언트
  input/      KeyBinding(넘버패드 구분), KeyMappings(프로필별 매핑·충돌 검사), KeyboardState(동시 입력)
  net/        ClientSeat(플레이어 1명분 연결), Match(로컬: 내장 서버+좌석 2 / 멀티: 좌석 1)
  render/     ViewTransform(시점 변환), GameView(전장+HUD), Assets(에셋 로더)
  ui/         메인 메뉴, 키 설정, 접속, 대기실(선택), 전투 화면
assets/   에셋 (없으면 임시 도형으로 그림)
docs/     요구사항 및 설계 문서
```

### 핵심 설계

- **같은 엔진, 다른 접속 형태:** 로컬 모드도 내장 `GameServer`에 P1·P2가 각각 TCP로 접속한다. 로컬과 멀티는 서버 코드·프로토콜·규칙을 완전히 공유한다.
- **서버 권한:** 클라이언트는 입력 비트 마스크만 보낸다. 이동·발사·쿨타임·충돌·피해·승패는 `GameWorld`가 결정하고, 30Hz로 `GAME_STATE`를 전송한다.
- **시점 변환은 한 곳에서만:** 입력 방향은 *플레이어 화면 기준*(위 = 상대 진영)으로 보내고, 서버가 진영에 따라 월드 방향으로 한 번만 바꾼다. 클라이언트는 `ViewTransform`으로 그릴 때만 좌표를 바꾼다(NORTH 진영은 180도 회전).
- **메시지 경계:** `[int32 길이][uint8 타입][필드...]` 프레임. 최대 1MB.
- **스레드:** 소켓마다 수신/송신 스레드를 따로 둬서 EDT와 서버 틱이 I/O 때문에 막히지 않는다. UI 갱신은 `SwingUtilities.invokeLater`로 EDT에서 한다.

## 에셋 교체

데이터 파일의 `image` 경로(`assets/` 기준)에 PNG를 넣으면 그대로 적용된다.

| 대상 | 경로 예 |
|---|---|
| 전장 스킨 | `assets/arenas/default.png` (이미지 아래쪽 = 내 진영으로 그려짐) |
| 캐릭터 | `assets/characters/striker.png` (이미지 위쪽 = 정면) |
| 스킬·투사체 | `assets/skills/fireball.png` (이미지 위쪽 = 진행 방향) |
| 카드 | `assets/ui/cards/fireball.png` |

새 캐릭터나 카드를 추가하려면 `shared/src/main/resources/data/*.properties`에 항목을 추가하면 된다.

## 임시값 / 임시 결정 (명세 10장 미결정 항목)

| 항목 | 현재 임시 처리 | 위치 |
|---|---|---|
| 캐릭터 수 / 카드 수 / 수치 | 캐릭터 2종, 카드 5장, 모든 수치 임시 | `data/*.properties` |
| 기본 공격 키 | **기본 매핑 없음**. 설정 화면에서 직접 지정 가능 | `KeyMappings` |
| 스킬 '앞쪽' 기준 | 상대 진영 방향 고정 (`LAST_MOVE_DIRECTION`도 구현됨) | `GameRules.FACING_MODE` |
| 로컬 화면 구성 | 좌우 2분할, 각 시점 자기 진영 아래 | `GameScreen` |
| 로컬 서버 방식 | 같은 프로세스 안 내장 서버(루프백, 임의 포트) | `Match.startLocal` |
| 카드 중복 장착 | 금지 | `GameRules.ALLOW_DUPLICATE_CARDS` |
| 전장 크기 / 틱 | 600×1000, 30Hz, 보간·예측 없음 | `GameRules` |
| 승리 조건 | 단판, 체력 0이면 패배, 동시면 무승부 | `GameWorld.checkFinish` |
| 연결 끊김 | 전투 중 끊기면 남은 플레이어 승리 | `GameSession.leave` |
| 키 설정 저장 | 실행 중에만 유지(파일 저장 없음) | `KeyMappings` |
| 전장 스킨 선택 | 고정 `default` | `GameRules.DEFAULT_ARENA_SKIN` |
| HUD 궁극기·기본 공격 표시 | 스킬 1·2·3 오른쪽에 나란히 | `GameView.drawHud` |

## 수동 검수가 필요한 항목

자동 테스트로 확인할 수 없는 부분이다.

- 실제 키보드에서 로컬 P1·P2 동시 입력, **넘버패드 Enter**와 Num Lock 켜짐/꺼짐 상태의 넘버패드 `0` · `.`
- 서로 다른 PC 2대에서의 멀티 대전(방화벽/포트 개방 포함)

## 커밋 메시지 규칙

`<타입>: <한글 설명>` 형식을 사용한다.

| 타입 | 용도 |
|---|---|
| `feat` | 새 기능 |
| `fix` | 버그 수정 |
| `refactor` | 동작 변경 없는 구조 개선 |
| `docs` | 문서 변경 |
| `test` | 테스트 추가·수정 |
| `chore` | 빌드·설정·저장소 관리 |

예: `chore: 초기 저장소 구성`
