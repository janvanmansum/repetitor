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
package repetitor.cli

import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import repetitor.core.config.ConfigFiles
import repetitor.core.musescore.MuseScore

/**
 * Does what the tutorial in the documentation says, and checks that the outcome is what it says. The commands, the settings
 * and the output shown are read from the page; what the text says about them is repeated here.
 */
class TutorialIntegrationTest {
    @TempDir
    lateinit var home: Path
    private val docs = Path(System.getProperty("docs"))
    private val page = docs.resolve("en/tutorial.md").readText().replace("\r\n", "\n")
    private val blocks = ArrayDeque(codeBlocks(page))
    private val scoresDir by lazy { home.resolve("Documents/MuseScore4/Scores") }
    private val outputDir by lazy { scoresDir.resolve("_mp3") }
    private val settingsFile by lazy { scoresDir.resolve("Greensleeves.repetitor.yml") }

    @Test
    fun `the commands of the tutorial do what it says`() {
        assumeMuseScore()
        repetitor("config", "--init") // the tutorial starts after the installation
        scoresDir.createDirectories()
        docs.resolve("resources/Greensleeves.mscz").copyTo(scoresDir.resolve("Greensleeves.mscz"))

        step("Step 1: look at the score") {
            val info = runNext("repetitor info Greensleeves.mscz")
            info shouldContain next("text")
            labels(info) shouldBe listOf("S1", "A", "T", "B")
        }
        val firstFiles = files("", "S1", "A", "T", "B", "TUTTI")
        step("Step 2: make the first files") {
            runNext("repetitor render Greensleeves.mscz")
            made() shouldContainExactlyInAnyOrder firstFiles
        }
        step("Step 3: make a settings file") {
            runNext("repetitor init Greensleeves.mscz")
            settingsFile.exists() shouldBe true
            change(next("yaml"))
            planned(runNext(DRY_RUN)).first() shouldBe "Greensleeves-S.mp3"
            made() shouldContainExactlyInAnyOrder firstFiles
        }
        step("Step 4: come in on time") {
            change(next("yaml"))
            val plan = run(DRY_RUN)
            plan shouldContain "part files 1 before, 0 after the score; tutti file none added"
            plan shouldContain "Beat track:  part files"
            plan shouldContain DROWNED_OUT
        }
        step("Step 5: hear yourself in soft passages") {
            change(next("yaml"))
            run(DRY_RUN) shouldNotContain DROWNED_OUT
        }
        val whole = files("", "S", "A", "T", "B", "TUTTI")
        val refrain = files("Refrain-", "S", "A", "T", "B", "TUTTI").flatMap { listOf(it, it.replace(".mp3", "_75pc.mp3")) }
        step("Step 6: practice one passage") {
            change(next("yaml"))
            planned(run(DRY_RUN)) shouldContainExactlyInAnyOrder whole + refrain
            clearOutput()
            runNext("""repetitor render --fragment "Refrain" -p A Greensleeves.mscz""")
            made() shouldContainExactlyInAnyOrder listOf("Greensleeves-Refrain-A.mp3", "Greensleeves-Refrain-A_75pc.mp3")
            clearOutput()
            runNext("""repetitor render --fragment "Refrain" -p A --speed 60% Greensleeves.mscz""")
            made() shouldContainExactlyInAnyOrder listOf("Greensleeves-Refrain-A_60pc.mp3")
        }
        step("Step 7: make it sound like your choir") {
            change(next("yaml"))
            val sections = run(DRY_RUN).lines().first { it.startsWith("Sections:") }
            for (section in listOf("sopranos 8", "altos 6", "tenors 3", "basses 4")) sections shouldContain section
        }
        step("The result") {
            val result = home.resolve("result.yml").also { it.writeText(next("yaml")) }
            ConfigFiles.load(settingsFile) shouldBe ConfigFiles.load(result)
            result.copyTo(settingsFile, overwrite = true)
            clearOutput()
            runNext("repetitor render Greensleeves.mscz")
            made() shouldContainExactlyInAnyOrder whole + refrain
        }
        withClue("Not in this test") { blocks.shouldBeEmpty() }
        withClue("MP3s in the text") {
            firstFiles + whole + refrain shouldContainAll Regex("""Greensleeves-\w+(-\w+)?\.mp3""").findAll(page).map { it.value }.toSet()
        }
    }

    /** Not in the tutorial, but it needs the same score and settings. */
    @Test
    fun `voices can be chosen with commas and by repeating the option`() {
        assumeMuseScore()
        repetitor("config", "--init")
        scoresDir.createDirectories()
        docs.resolve("resources/Greensleeves.mscz").copyTo(scoresDir.resolve("Greensleeves.mscz"))
        for (options in listOf("-p S1,A,B", "-p S1 -p A -p B", "-p S1,A --parts B")) withClue(options) {
            planned(run("$DRY_RUN $options")) shouldBe files("", "S1", "A", "B")
        }
        planned(run(DRY_RUN)) shouldBe files("", "S1", "A", "T", "B", "TUTTI")
    }

    @Test
    fun `the translations have the same commands and settings`() {
        val translations = docs.listDirectoryEntries().filter { it.name != "en" && it.resolve("tutorial.md").exists() }
        for (translation in translations) withClue(translation.name) {
            codeBlocks(translation.resolve("tutorial.md").readText().replace("\r\n", "\n")) shouldBe blocks
        }
    }

    private fun assumeMuseScore() {
        // A MUSESCORE that points to nothing is an error, not a reason to skip.
        val found = System.getenv("MUSESCORE") != null || MuseScore.candidates().isNotEmpty()
        if (!found) println("Skipped: no MuseScore 4 found. Set the MUSESCORE environment variable to its path to run this test.")
        assumeTrue(found, "no MuseScore 4 found")
    }

    /** A code block on the page: its language and the text in it. */
    private data class Block(val language: String, val text: String)

    private fun codeBlocks(markdown: String): List<Block> =
        Regex("""^```(\w+)\n(.*?)\n```$""", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL)).findAll(markdown)
            .map { Block(it.groupValues[1], it.groupValues[2]) }.toList()

    /** Checks a step of the page; a failure then says which one. */
    private fun step(heading: String, check: () -> Unit) {
        page shouldContain "\n## $heading\n"
        println(heading)
        withClue(heading) { check() }
    }

    /** The text of the next code block on the page, which has to be in this [language]. */
    private fun next(language: String): String {
        val block = blocks.removeFirst()
        withClue(block.text) { block.language shouldBe language }
        return block.text
    }

    /** Runs the next command on the page, which has to be the [expected] one, and returns its output. */
    private fun runNext(expected: String): String {
        val command = next("bash")
        command shouldBe expected
        return run(command)
    }

    private fun run(command: String): String {
        val words = Regex(""""([^"]*)"|\S+""").findAll(command).map { it.value.removeSurrounding("\"") }.toList()
        words.first() shouldBe "repetitor"
        return repetitor(*words.drop(1).toTypedArray())
    }

    /** Runs `repetitor` as a program of its own, with [home] as the home directory: the user's own settings are not used. */
    private fun repetitor(vararg args: String): String {
        val java = Path(System.getProperty("java.home"), "bin", "java").toString()
        val command = listOf(java, "-Duser.home=$home", "-cp", System.getProperty("java.class.path"), "repetitor.cli.MainKt") + args
        val process = ProcessBuilder(command).redirectErrorStream(true)
            .directory((if (scoresDir.exists()) scoresDir else home).toFile())
            .apply {
                environment()["XDG_CONFIG_HOME"] = home.resolve(".config").toString() // Linux
                environment()["APPDATA"] = home.resolve("AppData").toString() // Windows
                environment()["MUSESCORE"] = MuseScore.locate().executable.toString() // may be in the real home directory
            }.start()
        process.outputStream.close()
        val output = process.inputStream.bufferedReader().readText().replace("\r\n", "\n")
        withClue("repetitor ${args.joinToString(" ")}\n$output") { process.waitFor() shouldBe 0 }
        return output
    }

    /** Puts [setting] in the settings file as a reader would: in place of what is there for it, or else at the end. */
    private fun change(setting: String) {
        val name = setting.substringBefore(':')
        val present = Regex("""^$name:.*\n(?:[ \t]+.*\n)*""", RegexOption.MULTILINE)
        val text = settingsFile.readText().replace("\r\n", "\n").trimEnd() + "\n"
        val changed = if (present.containsMatchIn(text)) present.replace(text) { "$setting\n" } else "$text\n$setting\n"
        settingsFile.writeText(changed)
    }

    /** The labels in the table of `repetitor info`. */
    private fun labels(info: String): List<String> =
        Regex("""^\d+ +\S+ +voice +(\S+)""", RegexOption.MULTILINE).findAll(info).map { it.groupValues[1] }.toList()

    /** The files `repetitor render` says it will make. */
    private fun planned(output: String): List<String> =
        Regex("""-> (.+\.mp3)$""", RegexOption.MULTILINE).findAll(output).map { it.groupValues[1] }.toList()

    private fun files(fragment: String, vararg labels: String) = labels.map { "Greensleeves-$fragment$it.mp3" }

    /** The names of the files in the output directory, none of which may be empty. */
    private fun made(): List<String> = outputDir.listDirectoryEntries()
        .onEach { withClue(it.name) { it.fileSize() shouldBeGreaterThan 0 } }.map { it.name }

    private fun clearOutput() = outputDir.listDirectoryEntries().forEach { it.deleteExisting() }

    private companion object {
        const val DRY_RUN = "repetitor render -n Greensleeves.mscz"
        const val DROWNED_OUT = "may be drowned out"
    }
}
