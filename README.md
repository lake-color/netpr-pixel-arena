# Pixel Arena

네트워크 프로그래밍 텀프로젝트. Java Swing 클라이언트 + TCP 서버로 하는 실시간 1:1 대전 게임.

- 서버가 이동·충돌·피해·승패를 모두 판정하고, 클라이언트는 키 입력만 보내고 받은 상태를 그린다.
- 두 플레이어 모두 자기 캐릭터가 화면 아래에 보인다.
- 규칙은 [docs/NETWORK_GAME_AGENT_SPEC.md](docs/NETWORK_GAME_AGENT_SPEC.md).

## 실행

Java 21이 필요하다. 서버를 먼저 켜고, 클라이언트를 두 개 켠다.

```powershell
.\Server.bat      # 서버(7777 포트, 로그가 이 창에 찍힘)
.\Client.bat      # 클라이언트(플레이어마다 하나)
```

- 다른 PC의 서버에 붙을 때: `Game.HOST`(기본 127.0.0.1)를 서버 IP로 바꾸거나, 클라이언트를 `-Darena.host=<서버 IP>` 로 실행한다.
- 한 PC에서 창 두 개로 할 수 있다. 먼저 뜬 창이 1P, 다음 창이 2P다(Windows, 창 포커스와 관계없이 키를 읽음).

| | 이동 | 스킬 1·2·3 | 궁극기 |
|---|---|---|---|
| 1P | W A S D | H J K | L |
| 2P | 방향키 | 넘버패드 0 . Enter | 넘버패드 1 |

기본 공격은 쿨타임마다 자동으로 나간다. `Esc`는 기권이다. 키는 `키 설정`에서 바꿀 수 있다.

## 플레이 순서

1. 타이틀: 닉네임 입력 → 시작
2. 로비: 카드 3장 고르기 / 캐릭터 고르기 + 빠른 매칭 / 방 만들기·입장
3. 대전: 시작 연출(7.5초) → 3분 단판
4. 결과: 남은 체력 → 메인으로

## 폴더

```text
src/main/java/arena/
  common/   서버·클라이언트 공용: 규칙 상수(Game), 메시지(Net), 이펙트 종류(EffectKind), TCP 연결(Connection), 데이터 읽기(GameData)
  server/   Server(시작·로그), Lobby(닉네임·매칭·방), Match(경기 한 판 60Hz)
    battle/ 전투 판정: Battle, Fighter, Cards(카드 12장 동작), Projectile, Hitbox, character/(캐릭터 5종)
  client/   App(화면 전환·서버 메시지), Settings(내 설정 저장), ClientNet(송수신), Keys(키 설정·읽기)
    screen/ Screen(모든 화면의 부모, 로비 탭 틀), 타이틀, 로비(카드·매칭·방), 키 설정 창, 결과
    battle/ 대전 화면: BattleScreen(흐름), Field(전장), Hud, Overlay(연출)
      character/fx/ 이펙트: 캐릭터 5종 + 카드, Effects(주인별로 나눠 줌), Fx(주인 색 그림·진행도 칸 고르기)
    ui/     도구: Assets(그림·소리·색), Button(그림 버튼), DrawImage(그림 그리기), DrawText(글자 그리기), TextBox(글자 입력 칸), Sprites(그림 줄·동작)
src/main/resources/data/   캐릭터·기술·카드 수치, 화면 색
assets/                    그림·소리
```

## 정해진 값

| 항목 | 값 |
|---|---|
| 전장 | 264 × 552, 자기 진영(절반) 안에서만 이동 |
| 틱 | 60Hz |
| 경기 | 3분 단판. 체력 0이면 패배, 시간이 끝나면 체력 많은 쪽 승리 |
| 궁극기 | 쓰면 2초 동안 모두 멈추고 컷인 |
| 캐릭터 | 노바, 류헌, 오스카 크루시아, 페르세포네, 나자르 |
| 카드 | 12장 중 3장(중복 불가) |
| 하지 않는 것 | 전적 저장, 관전, 재대전 |

그림은 AI 도구로 만든 뒤 편집했다.
