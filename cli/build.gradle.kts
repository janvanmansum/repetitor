/*
 * Copyright (C) 2026 Jan van Mansum
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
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

// Follows the tutorial with the MuseScore on this computer. Not a part of 'build', which only checks that it compiles.
testing.suites.register<JvmTestSuite>("integrationTest") {
    useJUnitJupiter()
    dependencies {
        implementation(project())
        implementation(project(":core"))
        implementation(libs.kotest.assertions)
    }
    targets.all {
        testTask.configure {
            description = "Runs the commands of the tutorial; skipped when there is no MuseScore."
            systemProperty("docs", rootProject.file("docs"))
            outputs.upToDateWhen { false } // Gradle does not see it when another MuseScore is installed
            testLogging {
                events("passed", "skipped", "failed")
                showStandardStreams = true
            }
        }
    }
}

dependencies {
    "integrationTestImplementation"(kotlin("test-junit5"))
}

tasks.check { dependsOn("integrationTestClasses") }

application {
    mainClass.set("repetitor.cli.MainKt")
    applicationName = "repetitor"
}

tasks.jar {
    manifest { attributes("Implementation-Version" to project.version) }
}

distributions.main {
    contents { from(rootProject.file("LICENSE")) }
}

// For those who have Java themselves: without a runtime, for every system.
tasks.distZip { archiveClassifier.set("java21") }

// --- A bundle with its own Java runtime, for the system (and processor) this build runs on ---

val os = org.gradle.internal.os.OperatingSystem.current()
val platform = run {
    val name = if (os.isWindows) "windows" else if (os.isMacOsX) "macos" else "linux"
    val arch = System.getProperty("os.arch").let { if (it == "aarch64" || it == "arm64") "arm64" else "x64" }
    "$name-$arch"
}
val jdk = javaToolchains.launcherFor(java.toolchain).map { it.metadata.installationPath }
val imageDir = layout.buildDirectory.dir("jpackage")
val packagesDir = layout.buildDirectory.dir("packages")
val bundleName = "repetitor-$version-$platform"

/** repetitor/bin/repetitor on Linux, repetitor\repetitor.exe on Windows, repetitor.app/Contents/MacOS/repetitor on macOS. */
val jpackageImage = tasks.register<Exec>("jpackageImage") {
    val lib = tasks.installDist.map { it.destinationDir.resolve("lib") }
    dependsOn(tasks.installDist)
    inputs.dir(lib)
    inputs.property("jdk", jdk.map { it.toString() })
    outputs.dir(imageDir)
    // jpackage accepts only numbers, and on macOS none that start with 0. repetitor itself takes its version from the jar.
    val appVersion = version.toString().substringBefore('-').let { if (os.isMacOsX && it.startsWith("0.")) "1.0.0" else it }
    val image = imageDir.get().asFile
    doFirst { image.deleteRecursively() } // jpackage does not overwrite
    executable = jdk.get().file("bin/jpackage" + if (os.isWindows) ".exe" else "").toString()
    args("--type", "app-image", "--name", "repetitor", "--app-version", appVersion, "--dest", image)
    args("--input", lib.get(), "--main-jar", tasks.jar.get().archiveFileName.get(), "--main-class", application.mainClass.get())
    // From jdeps --print-module-deps; jdk.unsupported is for sun.misc.Unsafe, which libraries look up by name.
    args("--add-modules", "java.base,java.desktop,java.management,java.sql,jdk.unsupported")
    if (os.isWindows) args("--win-console")
}

val zipBundle = tasks.register<Zip>("zipBundle") {
    from(jpackageImage)
    destinationDirectory.set(packagesDir)
    archiveFileName.set("$bundleName.zip")
}

/** With tar itself, as Gradle's Tar follows symbolic links instead of keeping them. */
val tarBundle = tasks.register<Exec>("tarBundle") {
    dependsOn(jpackageImage)
    val archive = packagesDir.get().file("$bundleName.tar.gz").asFile
    inputs.dir(imageDir)
    outputs.file(archive)
    doFirst { archive.parentFile.mkdirs() }
    commandLine("tar", "-czf", archive, "-C", imageDir.get().asFile, if (os.isMacOsX) "repetitor.app" else "repetitor")
}

tasks.register("packageBundle") {
    group = "distribution"
    description = "Makes an archive of repetitor with its own Java runtime, for this operating system."
    dependsOn(if (os.isWindows) zipBundle else tarBundle)
}
