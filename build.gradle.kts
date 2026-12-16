plugins {
    java
}

repositories {
    mavenCentral()
}

dependencies {
    // 창 포커스와 관계없이 키 읽기(Windows 저수준 키보드 훅). 한 PC에 클라이언트 둘을 띄울 때 필요
    implementation("net.java.dev.jna:jna-platform:5.17.0")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.register<JavaExec>("runServer") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("arena.server.Server")
}

tasks.register<JavaExec>("runClient") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("arena.client.App")
}
