plugins {
    java
}

group = "pixelarena"
version = "0.2.0"

repositories {
    mavenCentral()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

dependencies {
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

// server.bat / client.bat 이 쓰는 실행용 jar
tasks.jar {
    archiveFileName.set("pixel-arena.jar")
}
