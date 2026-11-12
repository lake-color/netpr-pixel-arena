plugins {
    java
}

// 내장 서버 모듈: 클라이언트 프로그램 안에서 자동 실행되는 루프백 전용 TCP 서버와 게임 엔진.
// 단독 실행 진입점은 없다.
dependencies {
    implementation(project(":shared"))
}
