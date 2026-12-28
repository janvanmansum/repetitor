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

tasks.check { dependsOn("integrationTestClasses") }

// The descriptions of the packages, in the documentation that Dokka makes.
dokka {
    dokkaSourceSets.main { includes.from("packages.md") }
}

val checkPackageDescriptions by tasks.registering {
    group = "verification"
    description = "Fails if a package has no description in packages.md, or a description there is not of a package."
    val sources = sourceSets.main.get().kotlin.asFileTree.matching { include("**/*.kt") }
    val descriptions = file("packages.md")
    val stamp = layout.buildDirectory.file("package-descriptions/checked.txt")
    inputs.files(sources).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(descriptions)
    outputs.file(stamp)
    doLast {
        val packages = sources.mapNotNull { file -> file.useLines { lines -> lines.firstOrNull { it.startsWith("package ") } } }
            .map { it.removePrefix("package ").trim() }.toSet()
        // The name of each package in the file, with the text below it.
        val described = descriptions.readText().split(Regex("^# ", RegexOption.MULTILINE)).filter { it.startsWith("Package ") }
            .associate { it.lineSequence().first().removePrefix("Package ").trim() to it.substringAfter("\n", "").trim() }
        val problems = (packages - described.filterValues { it.isNotEmpty() }.keys).sorted().map { "Package $it has no description" } +
                (described.keys - packages).sorted().map { "There is no package $it" }
        if (problems.isNotEmpty()) throw GradleException("Wrong in $descriptions:\n" + problems.joinToString("\n") { "  $it" })
        stamp.get().asFile.writeText("")
    }
}

tasks.check { dependsOn(checkPackageDescriptions) }
