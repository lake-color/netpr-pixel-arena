plugins {
    java
}

group = "pixelarena"
version = "0.3.0"

repositories {
    mavenCentral()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

dependencies {
    // 창 포커스와 관계없이 키 상태 읽기(Windows GetAsyncKeyState). 한 PC에 클라이언트 둘을 띄워 시연할 때 필요
    implementation("net.java.dev.jna:jna:5.17.0")
    testImplementation(platform("org.junit:junit-bom:5.14.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("java.awt.headless", "true")
}

// 서버: 터미널 1개에서 실행. 로그는 Gradle 콘솔(UTF-8)로 넘기기 위해 UTF-8로 출력한다.
tasks.register<JavaExec>("runServer") {
    group = "application"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("pixelarena.server.GameServer")
    jvmArgs("-Dstdout.encoding=UTF-8")
    standardInput = System.`in`
}

// 클라이언트: 터미널마다 하나씩 실행 (2개 이상)
tasks.register<JavaExec>("runClient") {
    group = "application"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("pixelarena.client.ClientMain")
    workingDir = projectDir
}

// server.bat / client.bat 이 쓰는 실행용 jar. 라이브러리(JNA)까지 한 파일에 넣는다.
tasks.jar {
    archiveFileName.set("pixel-arena.jar")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(configurations.runtimeClasspath.map { files -> files.map { if (it.isDirectory) it else zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class")
    manifest {
        // jar 를 더블클릭하면 클라이언트가 뜬다. 버전은 타이틀 화면 오른쪽 아래에 보인다.
        attributes("Main-Class" to "pixelarena.client.ClientMain", "Implementation-Version" to project.version)
    }
}

