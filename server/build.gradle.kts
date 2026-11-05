plugins {
    application
}

dependencies {
    implementation(project(":shared"))
}

application {
    mainClass.set("pixelarena.server.ServerMain")
}
