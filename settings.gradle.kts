rootProject.name = "netpr-pixel-arena"

// shared : 클라이언트·서버가 함께 쓰는 데이터 정의, 프로토콜, 규칙 상수
// server : 서버 권위 게임 엔진과 TCP 서버 (멀티 전용 서버 / 로컬 내장 서버 공용)
// client : Swing 클라이언트 (모드 선택, 선택 화면, 렌더링, 키 설정)
include("shared", "server", "client")
