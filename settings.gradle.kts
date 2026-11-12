rootProject.name = "netpr-pixel-arena"

// shared : 클라이언트·서버가 함께 쓰는 데이터 정의, 프로토콜, 규칙 상수
// server : 서버 권위 게임 엔진과 루프백 전용 내장 TCP 서버 (클라이언트가 자동 실행)
// client : Swing 클라이언트 (메뉴, 선택 화면, 렌더링, 키 설정) — 실행 진입점
include("shared", "server", "client")
