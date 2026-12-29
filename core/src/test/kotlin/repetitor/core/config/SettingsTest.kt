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
package repetitor.core.config

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.RepetitorException
import repetitor.core.musescore.MuseScoreSettings

class SettingsTest {
    private val home = System.getProperty("user.home")
    private val file = Files.createTempFile("settings", ".yml")
    private val settings = Settings(musescore = "auto", scoresDir = "~/Koor", outputDir = "_mp3", renderSettingsDir = "_rendered")

    @AfterTest
    fun cleanUp() {
        Files.deleteIfExists(file)
    }

    private fun load(text: String): Settings = Settings.load(file.also { Files.writeString(it, text) })

    @Test
    fun `relative dirs are resolved against the scores dir`() {
        settings.scoresPath shouldBe Path(home, "Koor")
        settings.outputPath shouldBe Path(home, "Koor", "_mp3")
        settings.renderSettingsPath shouldBe Path(home, "Koor", "_rendered")
    }

    @Test
    fun `absolute dirs are kept`() {
        val mp3 = Path("/data/mp3").toAbsolutePath() // with a drive letter on Windows
        val absolute = settings.copy(outputDir = mp3.toString(), renderSettingsDir = "~/rendered")
        absolute.outputPath shouldBe mp3
        absolute.renderSettingsPath shouldBe Path(home, "rendered")
    }

    @Test
    fun `auto means no configured MuseScore path`() {
        settings.museScorePath.shouldBeNull()
        settings.copy(musescore = "/opt/mscore").museScorePath shouldBe "/opt/mscore"
    }

    @Test
    fun `the initial file is complete`() {
        val initial = load(Settings.initialText())
        initial.scoresPath shouldBe MuseScoreSettings.defaultScoresDir()
        initial.scoresPath.toList().takeLast(2) shouldBe listOf(Path("MuseScore4"), Path("Scores"))
        initial shouldBe settings.copy(scoresDir = initial.scoresDir)
    }

    @Test
    fun `without the file, config --init is needed`() {
        Files.delete(file)
        val e = shouldThrow<RepetitorException> { Settings.load(file) }
        e.message shouldContain "config --init"
    }

    @Test
    fun `every setting is required`() {
        val e = shouldThrow<RepetitorException> {
            load(
                """
                musescore: auto
                scoresDir: ~/Koor
                outputDir:
                """.trimIndent()
            )
        }
        e.message shouldContain ": outputDir, renderSettingsDir not set"
        val empty = shouldThrow<RepetitorException> { load("# scoresDir: ~/Koor") }
        empty.message shouldContain "musescore, scoresDir, outputDir, renderSettingsDir not set"
    }

    @Test
    fun `an unknown setting is refused, with the settings that are possible`() {
        val e = shouldThrow<RepetitorException> {
            load(
                """
                musescore: auto
                scoresDir: ~/Koor
                outputDir: _mp3
                renderSettingsDir: _rendered
                outputdir: x
                """.trimIndent()
            )
        }
        val expected = """unknown setting "outputdir". Possible here: musescore, scoresDir, outputDir, renderSettingsDir"""
        e.message!!.lines()[1].trim() shouldBe expected
    }

    @Test
    fun `documents dir from user-dirs`() {
        // With $$, a single $ is an ordinary character.
        val text = $$"""
            # XDG_DOCUMENTS_DIR="/nee"
            XDG_MUSIC_DIR="$HOME/Muziek"
            XDG_DOCUMENTS_DIR="$HOME/Documenten"
            """.trimIndent()
        MuseScoreSettings.documentsDir(text) shouldBe Path(home, "Documenten")
        MuseScoreSettings.documentsDir("""XDG_DOCUMENTS_DIR="/data/docs"""") shouldBe Path("/data/docs")
        MuseScoreSettings.documentsDir("""XDG_MUSIC_DIR="/data"""").shouldBeNull()
    }
}
