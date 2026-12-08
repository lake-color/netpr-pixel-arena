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

// ===== 배포 =====
// 플레이어에게 줄 폴더: 실행 jar + 그림(assets, 원본 raw·견본 제외) + 실행 스크립트 + 안내.
val distDir = layout.buildDirectory.dir("dist/PixelArena")

val assembleDist = tasks.register<Sync>("assembleDist") {
    group = "distribution"
    description = "build/dist/PixelArena 에 배포 폴더를 만든다(Java 21 필요)."
    from(tasks.jar)
    from("assets") {
        into("assets")
        exclude("raw/**", "arenas/template_*")
    }
    from("dist")
    into(distDir)
}

tasks.register<Zip>("distZip") {
    group = "distribution"
    description = "배포 폴더를 build/distributions/PixelArena-<버전>.zip 으로 묶는다(Java 21 필요)."
    from(assembleDist)
    into("PixelArena")
    archiveFileName.set("PixelArena-${project.version}.zip")
}

// Windows용: Java 를 함께 넣은 실행 파일(PixelArena.exe, PixelArenaServer.exe). 받는 사람은 Java 설치가 필요 없다.
// JDK 21 의 jpackage 를 쓴다(Windows 에서 실행).
val jpackageInput = layout.buildDirectory.dir("jpackage/input")
val jpackageOut = layout.buildDirectory.dir("jpackage/out")

val prepareJpackage = tasks.register<Sync>("prepareJpackage") {
    from(tasks.jar)
    from("assets") {
        into("assets")
        exclude("raw/**", "arenas/template_*")
    }
    into(jpackageInput)
}

val jpackageImage = tasks.register<Exec>("jpackageImage") {
    group = "distribution"
    dependsOn(prepareJpackage)
    val out = jpackageOut.get().asFile
    val serverProps = layout.buildDirectory.file("jpackage/server.properties").get().asFile
    doFirst {
        delete(out)
        serverProps.parentFile.mkdirs()
        val ico = file("packaging/PixelArena.ico").absolutePath.replace('\\', '/')
        serverProps.writeText(listOf("main-class=pixelarena.server.GameServer", "win-console=true", "icon=$ico")
            .joinToString("\n"))
    }
    val javaHome = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) }
        .map { it.metadata.installationPath.asFile.absolutePath }
    executable = File(javaHome.get(), "bin/jpackage").absolutePath
    args(
        "--type", "app-image",
        "--name", "PixelArena",
        "--app-version", project.version.toString().substringBefore('-'),
        "--vendor", "Pixel Arena",
        "--input", jpackageInput.get().asFile.absolutePath,
        "--main-jar", "pixel-arena.jar",
        "--main-class", "pixelarena.client.ClientMain",
        "--add-launcher", "PixelArenaServer=" + serverProps.absolutePath,
        "--icon", file("packaging/PixelArena.ico").absolutePath,
        // 필요한 모듈만 넣어 크기를 줄인다(jdk.charsets = 한글 Windows 콘솔 인코딩, jdk.unsupported = JNA)
        "--add-modules", "java.base,java.desktop,java.prefs,java.logging,jdk.unsupported,jdk.charsets",
        "--jlink-options", "--strip-debug --no-man-pages --no-header-files --compress=zip-6",
        "--dest", out.absolutePath,
    )
}

tasks.register<Zip>("packageWindows") {
    group = "distribution"
    description = "Java 를 넣은 Windows 배포본 build/distributions/PixelArena-windows-<버전>.zip 을 만든다."
    dependsOn(jpackageImage)
    from(jpackageOut.map { it.dir("PixelArena") })
    from("dist") {
        include("*.txt")
    }
    into("PixelArena")
    archiveFileName.set("PixelArena-windows-${project.version}.zip")
}
