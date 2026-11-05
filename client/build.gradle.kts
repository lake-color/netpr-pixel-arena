plugins {
    application
}

dependencies {
    implementation(project(":shared"))
    // 로컬 모드에서 같은 프로세스 안에 서버를 띄우기 위해 서버 모듈을 사용한다.
    implementation(project(":server"))
}

application {
    mainClass.set("pixelarena.client.ClientMain")
}

tasks.named<JavaExec>("run") {
    // assets/ 폴더를 저장소 루트 기준으로 찾도록 작업 디렉터리를 루트로 둔다.
    workingDir = rootProject.projectDir
}
