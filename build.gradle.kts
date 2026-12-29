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
    alias(libs.plugins.dokka)
    alias(libs.plugins.axion.release)
}

// The version comes from the tags in git: 1.2.0 on a commit with the tag v1.2.0, and 1.2.1-SNAPSHOT on the commits after it.
scmVersion {
    versionCreator("simple") // without the name of the branch
}

allprojects {
    version = rootProject.scmVersion.version
}

// The license goes along in every jar, and so also in the bundles.
subprojects {
    tasks.withType<Jar>().configureEach {
        from(rootProject.file("LICENSE")) { into("META-INF") }
    }
}

// The documentation of the code: 'dokkaGenerate' puts that of all subprojects in build/dokka/html.
subprojects {
    apply(plugin = "org.jetbrains.dokka")
    configure<org.jetbrains.dokka.gradle.DokkaExtension> {
        dokkaSourceSets.configureEach {
            if (name == "main") includes.from(file("packages.md")) // the descriptions of the packages
            // Not a library: what is internal is as interesting as what is public.
            documentedVisibilities(
                org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier.Public,
                org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier.Internal,
            )
        }
    }
}

subprojects {
    val checkPackageDescriptions = tasks.register("checkPackageDescriptions") {
        group = "verification"
        description = "Fails if a package has no description in packages.md, or a description there is not of a package."
        val sources = fileTree("src/main/kotlin") { include("**/*.kt") }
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

    tasks.matching { it.name == "check" }.configureEach { dependsOn(checkPackageDescriptions) }
}

dependencies {
    dokka(project(":core"))
    dokka(project(":cli"))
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

// Formatting with the formatter of IntelliJ IDEA and the code style in docs/resources/code-style.xml, which is an export from
// the IDE. An .editorconfig would override the code style. 'build' checks only the files that are new or changed since the last
// commit, so IntelliJ IDEA is not needed to build a clean checkout, as in the workflows on GitHub.
abstract class IdeaFormat : DefaultTask() {
    @get:Inject
    abstract val execs: ExecOperations

    /** All files, or only the ones that are new or changed since the last commit. */
    @get:Internal
    abstract val all: Property<Boolean>

    /** Changes nothing, but fails if a file is not formatted. */
    @get:Internal
    abstract val checkOnly: Property<Boolean>

    private val root = project.rootDir
    private val workDir = project.layout.buildDirectory.dir("idea-format").get().asFile
    private val codeStyle = root.resolve("docs/resources/code-style.xml")
    private val ideaProperty = project.providers.gradleProperty("idea").orNull
    private val windows = System.getProperty("os.name").startsWith("Windows")

    @TaskAction
    fun run() {
        val names = kotlinFiles("ls-files", "-z", "--others", "--exclude-standard") +
                if (all.get()) kotlinFiles("ls-files", "-z") else kotlinFiles("diff", "-z", "--name-only", "--no-renames", "HEAD")
        if (names.isEmpty()) return logger.lifecycle("No Kotlin files to format")
        if (checkOnly.get()) check(names) else reformat(names)
    }

    private fun reformat(names: List<String>) {
        // Sometimes the formatter needs a second time to finish a file.
        var changed = names
        repeat(3) { if (changed.isNotEmpty()) changed = format(changed, root) }
        logger.lifecycle("Formatted ${names.size} Kotlin file(s)")
    }

    /** Formats copies of the files, to see whether that changes them. */
    private fun check(names: List<String>) {
        val stamp = workDir.resolve("checked.txt")
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        for (file in listOf(codeStyle) + names.map(root::resolve)) {
            digest.update(file.path.toByteArray())
            digest.update(file.readBytes())
        }
        val checked = digest.digest().joinToString("") { "%02x".format(it) }
        if (stamp.isFile && stamp.readText() == checked) return logger.info("Nothing changed since the last check")
        val copies = workDir.resolve("copies")
        copies.deleteRecursively()
        names.forEach { root.resolve(it).copyTo(copies.resolve(it)) }
        val wrong = format(names, copies)
        if (wrong.isNotEmpty()) {
            throw GradleException(
                "These files are not formatted:\n" + wrong.joinToString("") { "  $it\n" } + "Run './gradlew reformatChanged' to format them."
            )
        }
        stamp.writeText(checked)
    }

    private fun kotlinFiles(vararg command: String): List<String> = git(*command).split('\u0000')
        .filter { (it.endsWith(".kt") || it.endsWith(".kts")) && root.resolve(it).isFile }

    private fun git(vararg command: String): String {
        val out = java.io.ByteArrayOutputStream()
        execs.exec {
            workingDir = root
            commandLine(listOf("git") + command)
            standardOutput = out
        }
        return out.toString(Charsets.UTF_8)
    }

    /** Formats the files in [dir], and returns the ones that this changed. */
    private fun format(names: List<String>, dir: File): List<String> {
        val before = names.associateWith { dir.resolve(it).readText() }
        // Directories of its own, as the formatter does not start when an open IDE uses the same ones. They are new every time,
        // because the formatter remembers files that are no longer there, such as an .editorconfig.
        val ideaDir = workDir.resolve("idea")
        ideaDir.deleteRecursively()
        ideaDir.mkdirs()
        val properties = ideaDir.resolve("idea.properties")
        properties.writeText(
            listOf("config", "system", "log", "plugins").joinToString("") { "idea.$it.path=${ideaDir.invariantSeparatorsPath}/$it\n" }
        )
        // Not too many at a time: the length of a command is limited on Windows.
        for (some in names.chunked(50)) {
            val out = java.io.ByteArrayOutputStream()
            val result = execs.exec {
                workingDir = dir
                environment("IDEA_PROPERTIES", properties.path)
                // On Windows, 'idea' can be a script, which only cmd can start.
                commandLine((if (windows) listOf("cmd", "/c") else emptyList()) + listOf(findIdea(), "format", "-s", codeStyle.path) + some)
                standardOutput = out
                errorOutput = out
                isIgnoreExitValue = true
            }
            // The formatter can report success without having done anything.
            if (result.exitValue != 0 || "${some.size} file(s) formatted" !in out.toString()) {
                throw GradleException("IntelliJ IDEA could not format the files:\n$out")
            }
        }
        return names.filter { dir.resolve(it).readText() != before[it] }
    }

    /** The program given with -Pidea, or else 'idea' on the PATH or among the scripts of JetBrains Toolbox. */
    private fun findIdea(): String {
        ideaProperty?.let { return it }
        val home = System.getProperty("user.home")
        val toolbox = listOfNotNull(
            "$home/.local/share/JetBrains/Toolbox/scripts",
            "$home/Library/Application Support/JetBrains/Toolbox/scripts",
            System.getenv("LOCALAPPDATA")?.let { "$it/JetBrains/Toolbox/scripts" },
        )
        val names = if (windows) listOf("idea.cmd", "idea.bat", "idea64.exe") else listOf("idea")
        return (System.getenv("PATH").orEmpty().split(File.pathSeparator) + toolbox)
            .flatMap { dir -> names.map { File(dir, it) } }
            .firstOrNull { it.isFile && it.canExecute() }?.path
            ?: throw GradleException("IntelliJ IDEA not found; put 'idea' on the PATH, or add -Pidea=<path of the program>")
    }
}

tasks.withType<IdeaFormat>().configureEach { group = "formatting" }

tasks.register<IdeaFormat>("reformat") {
    description = "Formats all Kotlin code with IntelliJ IDEA."
    all = true
    checkOnly = false
}

tasks.register<IdeaFormat>("reformatChanged") {
    description = "Formats the Kotlin files that are new or changed since the last commit with IntelliJ IDEA."
    all = false
    checkOnly = false
}

val checkFormat = tasks.register<IdeaFormat>("checkFormat") {
    description = "Fails if a Kotlin file that is new or changed since the last commit is not formatted."
    all = false
    checkOnly = true
    val gitDir = file(".git")
    onlyIf("the project is in a git working tree") { gitDir.exists() }
}

tasks.named("check") { dependsOn(checkFormat) }
