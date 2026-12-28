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
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.jackson.kotlin)
    implementation(libs.jackson.yaml)
    implementation(libs.snakeyaml)
    testImplementation(kotlin("test"))
    testImplementation(libs.kotest.assertions)
}

tasks.test {
    useJUnitPlatform()
}

// Exports with the MuseScore on this computer. Not a part of 'build', which only checks that it compiles.
testing.suites.register<JvmTestSuite>("integrationTest") {
    useJUnitJupiter()
    dependencies {
        implementation(project())
        implementation(libs.kotest.assertions)
    }
    targets.all {
        testTask.configure {
            description = "Exports tiny scores with MuseScore; skipped when there is no MuseScore."
            shouldRunAfter(tasks.test)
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

tasks.check { dependsOn("integrationTestClasses", "diagramsClasses") }

// --- A class diagram of each package, in the documentation that Dokka makes ---

val diagrams: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

dependencies {
    "diagramsImplementation"(kotlin("reflect"))
}

configurations.named("diagramsRuntimeOnly") { extendsFrom(configurations.implementation.get()) }

val classDiagrams by tasks.registering(JavaExec::class) {
    description = "Writes a class diagram of each package, from the compiled classes."
    val classes = tasks.compileKotlin.flatMap { it.destinationDirectory }
    val target = layout.buildDirectory.file("class-diagrams/packages.md")
    inputs.dir(classes)
    outputs.file(target)
    classpath = diagrams.runtimeClasspath
    mainClass = "repetitor.diagrams.ClassDiagramsKt"
    argumentProviders.add { listOf(classes.get().asFile.path, target.get().asFile.path) }
}

dokka {
    dokkaSourceSets.main { includes.from(classDiagrams) }
}
