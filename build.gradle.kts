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
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.spotless)
}

allprojects {
    version = "0.1.0"
}

// The license goes along in every jar, and so also in the bundles.
subprojects {
    tasks.withType<Jar>().configureEach {
        from(rootProject.file("LICENSE")) { into("META-INF") }
    }
}

// License headers: 'build' fails if one is missing, 'spotlessApply' adds them. Spotless replaces everything above the
// first line that matches the last argument of licenseHeader. A year that is already in a header is kept.
spotless {
    val header = file("gradle/license-header.txt").readLines()
    val block = header.joinToString("\n", "/*\n", "\n */") { " * $it".trimEnd() }
    val hashes = (listOf("") + header + "").joinToString("\n") { "# $it".trimEnd() }

    format("kotlin") {
        target("*/src/**/*.kt")
        licenseHeader(block, "(package |@file)")
    }
    format("gradle") {
        target("*.gradle.kts", "*/*.gradle.kts")
        licenseHeader(block, "(plugins |rootProject)")
    }
    // Not the YAML in src/main/resources: 'repetitor config --init' copies that to the settings of the user.
    format("yaml") {
        target("mkdocs.yml", ".github/workflows/*.yml")
        licenseHeader(hashes, "(site_name|name):")
    }
}
