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
package repetitor.core.musescore

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.createParentDirectories
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.RepetitorException
import repetitor.core.musescore.MuseScore.Companion.Os

/** Searches a temporary directory with empty files as executables, for each operating system on any of them. */
class MuseScoreFinderTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val home = dir.resolve("home")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun executable(path: String): Path =
        dir.resolve(path).createParentDirectories().createFile().also { it.toFile().setExecutable(true) }

    private fun finder(os: Os, vararg env: Pair<String, Any>) =
        MuseScoreFinder(os, "$home", "$dir") { name -> env.toMap()[name]?.toString() }

    private fun path(vararg dirs: String) = "PATH" to dirs.joinToString(File.pathSeparator) { "${dir.resolve(it)}" }

    @Test
    fun `the configured path goes before the environment variable, and that before the PATH`() {
        val configured = executable("configured/mscore")
        val variable = executable("variable/mscore")
        val onPath = executable("bin/mscore")
        val finder = finder(Os.LINUX, "MUSESCORE" to variable, path("bin"))
        finder.locate("$configured") shouldBe configured
        finder.locate() shouldBe variable
        finder(Os.LINUX, path("bin")).locate() shouldBe onPath
    }

    @Test
    fun `a tilde is the home directory`() {
        val inHome = executable("home/mscore")
        finder(Os.LINUX).locate("~/mscore") shouldBe inHome
        finder(Os.LINUX, "MUSESCORE" to "~/mscore").locate() shouldBe inHome
    }

    @Test
    fun `a configured path that does not exist is refused, also when MuseScore is found elsewhere`() {
        executable("bin/mscore")
        val e = shouldThrow<RepetitorException> { finder(Os.LINUX, path("bin")).locate("${dir.resolve("none")}") }
        e.message shouldBe "MuseScore not found at ${dir.resolve("none")}"
    }

    @Test
    fun `the PATH is searched in its own order, and goes before installed versions`() {
        val installed = executable("opt/MuseScore-Studio-4.7.6-x86_64.AppImage")
        val second = executable("second/mscore4portable")
        val firstOther = executable("first/musescore")
        val first = executable("first/mscore4portable")
        dir.resolve("first/mscore").createDirectories() // a directory is not an executable
        finder(Os.LINUX, path("first", "second", "first")).candidates() shouldBe listOf(first, firstOther, second, installed)
    }

    @Test
    fun `on Linux the newest AppImage goes first, wherever it is`() {
        val old = executable("opt/musescore/MuseScore-Studio-4.6.5.251234567-x86_64.AppImage")
        val newest = executable("home/Downloads/MuseScore-Studio-4.10.0.271234567-x86_64.AppImage")
        val middle = executable("home/.local/bin/musescore-studio-4.7.6.appimage")
        executable("opt/Other-5.0.0.AppImage")
        executable("opt/MuseScore-5.0.0.zip")
        finder(Os.LINUX).candidates() shouldBe listOf(newest, middle, old)
    }

    @Test
    fun `newest MuseScore version first`() {
        val names = listOf(
            "MuseScore-Studio-4.6.5.253511702-x86_64.AppImage",
            "MuseScore-Studio-4.7.6.261022093-x86_64.AppImage",
            "MuseScore-Studio-4.7.10.1-x86_64.AppImage",
        )
        val sorted =
            names.sortedWith { a, b -> MuseScoreFinder.versionComparator.compare(MuseScoreFinder.versionOf(b), MuseScoreFinder.versionOf(a)) }
        sorted shouldBe listOf(names[2], names[1], names[0])
    }

    @Test
    fun `installed versions on Windows`() {
        val old = executable("Program Files/MuseScore 4/bin/MuseScore4.exe")
        val studio = executable("Program Files/MuseScore Studio 4/bin/MuseScore4.exe")
        val x86 = executable("Program Files (x86)/MuseScore 4/bin/MuseScore4.exe")
        val env = arrayOf("ProgramFiles" to dir.resolve("Program Files"), "ProgramFiles(x86)" to dir.resolve("Program Files (x86)"))
        finder(Os.WINDOWS, *env).candidates() shouldBe listOf(studio, old, x86)
    }

    @Test
    fun `installed versions on macOS`() {
        val inHome = executable("home/Applications/MuseScore Studio 4.app/Contents/MacOS/mscore")
        val old = executable("Applications/MuseScore 4.app/Contents/MacOS/mscore")
        val studio = executable("Applications/MuseScore Studio 4.app/Contents/MacOS/mscore")
        finder(Os.MAC).candidates() shouldBe listOf(studio, old, inHome)
    }

    @Test
    fun `without MuseScore, the message says how to set it`() {
        for (os in Os.entries) {
            finder(os).candidates().shouldBeEmpty()
            val e = shouldThrow<RepetitorException> { finder(os).locate() }
            e.message shouldContain "MuseScore Studio 4 not found. Set 'musescore:' in "
        }
    }
}
