# netpr-pixel-arena

네트워크 프로그래밍 텀프로젝트 — Java Swing + Java Socket(TCP) 기반 2D 탑다운 실시간 1:1 대전 게임.

## 개요

- 두 플레이어가 캐릭터 1개와 스킬 카드 3장을 선택해 세로형 전장에서 대전한다.
- **로컬 모드:** PC 1대 / 클라이언트 1개 / 키보드 1개로 2인 플레이.
- **멀티 모드:** PC 2대 / 클라이언트 2개가 동일 서버 세션에 접속해 플레이.
- 모든 게임 판정은 **서버 권한**으로 처리하며, 각 플레이어는 항상 **자기 진영이 화면 아래쪽**에 보인다.

자세한 요구사항은 [`docs/NETWORK_GAME_AGENT_SPEC.md`](docs/NETWORK_GAME_AGENT_SPEC.md)를 참고한다.

## 기술 스택

- Java
- Java Swing (GUI)
- Java Socket (TCP)

## 디렉터리 구조

```text
assets/
  arenas/      전장 스킨 이미지
  characters/  캐릭터 이미지
  skills/      스킬·투사체 이미지
  ui/          HUD 및 UI 이미지
docs/          요구사항 및 설계 문서
```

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
