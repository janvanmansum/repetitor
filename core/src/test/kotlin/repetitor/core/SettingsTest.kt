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
package repetitor.core

import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsTest {
    private val home = System.getProperty("user.home")
    private val file = Files.createTempFile("settings", ".yml")
    private val settings = Settings(musescore = "auto", scoresDir = "~/Koor", outputDir = "_mp3", renderSettingsDir = "_rendered")

    @AfterTest
    fun cleanUp() { Files.deleteIfExists(file) }

    private fun load(text: String): Settings = Settings.load(file.also { Files.writeString(it, text) })

    @Test
    fun `relative dirs are resolved against the scores dir`() {
        assertEquals(Path(home, "Koor"), settings.scoresPath)
        assertEquals(Path(home, "Koor", "_mp3"), settings.outputPath)
        assertEquals(Path(home, "Koor", "_rendered"), settings.renderSettingsPath)
    }

    @Test
    fun `absolute dirs are kept`() {
        val mp3 = Path("/data/mp3").toAbsolutePath() // with a drive letter on Windows
        val absolute = settings.copy(outputDir = mp3.toString(), renderSettingsDir = "~/rendered")
        assertEquals(mp3, absolute.outputPath)
        assertEquals(Path(home, "rendered"), absolute.renderSettingsPath)
    }

    @Test
    fun `auto finds MuseScore`() {
        assertNull(settings.museScorePath)
        assertEquals("/opt/mscore", settings.copy(musescore = "/opt/mscore").museScorePath)
    }

    @Test
    fun `the initial file is complete`() {
        val initial = load(Settings.initialText())
        assertEquals(MuseScoreSettings.defaultScoresDir(), initial.scoresPath)
        assertTrue(initial.scoresPath.endsWith(Path("MuseScore4", "Scores")), "${initial.scoresPath}")
        assertEquals(settings.copy(scoresDir = initial.scoresDir), initial)
    }

    @Test
    fun `without the file, config --init is needed`() {
        Files.delete(file)
        val e = assertFailsWith<RepetitorException> { Settings.load(file) }
        assertTrue(e.message!!.contains("config --init"), e.message)
    }

    @Test
    fun `every setting is required`() {
        val e = assertFailsWith<RepetitorException> { load("musescore: auto\nscoresDir: ~/Koor\noutputDir:\n") }
        assertTrue(e.message!!.contains(": outputDir, renderSettingsDir not set"), e.message)
        val empty = assertFailsWith<RepetitorException> { load("# scoresDir: ~/Koor\n") }
        assertTrue(empty.message!!.contains("musescore, scoresDir, outputDir, renderSettingsDir not set"), empty.message)
    }

    @Test
    fun `an unknown setting is refused, with the settings that are possible`() {
        val e = assertFailsWith<RepetitorException> {
            load("musescore: auto\nscoresDir: ~/Koor\noutputDir: _mp3\nrenderSettingsDir: _rendered\noutputdir: x\n")
        }
        val expected = "unknown setting \"outputdir\". Possible here: musescore, scoresDir, outputDir, renderSettingsDir"
        assertTrue(e.message!!.endsWith(expected), e.message)
    }

    @Test
    fun `documents dir from user-dirs`() {
        val text = "# XDG_DOCUMENTS_DIR=\"/nee\"\nXDG_MUSIC_DIR=\"\$HOME/Muziek\"\nXDG_DOCUMENTS_DIR=\"\$HOME/Documenten\"\n"
        assertEquals(Path(home, "Documenten"), MuseScoreSettings.documentsDir(text))
        assertEquals(Path("/data/docs"), MuseScoreSettings.documentsDir("XDG_DOCUMENTS_DIR=\"/data/docs\""))
        assertNull(MuseScoreSettings.documentsDir("XDG_MUSIC_DIR=\"/data\""))
    }
}
