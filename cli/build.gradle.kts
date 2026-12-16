plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.clikt)
}

application {
    mainClass.set("repetitor.cli.MainKt")
    applicationName = "repetitor"
}

tasks.jar {
    manifest { attributes("Implementation-Version" to project.version) }
}
