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
package repetitor.core.planning

import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.config.BeatConfig
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.DynamicsConfig
import repetitor.core.config.HighNotesConfig
import repetitor.core.config.MixConfig
import repetitor.core.config.PartFileConfig
import repetitor.core.config.Speed
import repetitor.core.config.TuttiFileConfig
import repetitor.core.config.YamlDocument
import repetitor.core.render.RenderRecord
import repetitor.core.score.Score
import repetitor.core.score.testScore

class ScoreConfigFileTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val score = Score.open(testScore(dir))

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun load(text: String): Config = ConfigFiles.load(dir.resolve("copy.yml").also { Files.writeString(it, text) })!!

    /** [text] with the commented-out settings from the line "# [key]:" to the end as real settings. */
    private fun uncommentFrom(key: String, text: String): String {
        val lines = text.lines()
        return lines.drop(lines.indexOfFirst { it.startsWith("# $key:") }).joinToString("\n") { it.removePrefix("# ") }
    }

    @Test
    fun `as written, it changes nothing`() {
        val config = ConfigFiles.DEFAULTS
        val reread = config.overriddenBy(load(ScoreConfigFile.text(score, config)))
        RenderRecord.settingsUsed(reread, score) shouldBe RenderRecord.settingsUsed(config, score)
    }

    @Test
    fun `a voice without a label gets its name as the label, with a comment`() {
        val config = ConfigFiles.DEFAULTS.copy(labels = mapOf("Soprano" to "S1"))
        val text = ScoreConfigFile.text(score, config)
        text shouldContain "choose a label: Alto\n"
        load(text).labels shouldBe mapOf("Soprano" to "S1", "Alto" to "Alto")
    }

    @Test
    fun `the commented-out settings have the current values`() {
        val config = ConfigFiles.DEFAULTS.overriddenBy(
            Config(
                part = PartFileConfig(
                    speeds = listOf("100%", "72.5%").map(Speed::parse),
                    mix = MixConfig(otherVoicesDb = -20.5),
                    dynamics = DynamicsConfig(range = "p-f", capLevels = 1, highNotes = HighNotesConfig(from = "Bb4", lowerBy = 1, notBelow = "p")),
                    piano = true
                ),
                tutti = TuttiFileConfig(leadOutMeasures = 1, beat = true),
                beat = BeatConfig(mapOf("7/8" to "3+2+2")),
            )
        )
        val reread = load(uncommentFrom("part", ScoreConfigFile.text(score, config)))
        reread.part shouldBe config.part
        reread.tutti shouldBe config.tutti
        reread.beat shouldBe config.beat
    }

    @Test
    fun `the comments come from the defaults and are lined up`() {
        val lines = ScoreConfigFile.text(score, ConfigFiles.DEFAULTS).lines()
        val defaults = ConfigFiles.DEFAULTS_TEXT.lines()
        for (key in listOf("part:", "tutti:", "beat:")) {
            val block = defaults.dropWhile { !it.startsWith(key) }.takeWhile { it.isNotBlank() }.map { "# $it" }
            block.size shouldBeGreaterThan 1
            lines.dropWhile { !it.startsWith("# $key") }.takeWhile { it.isNotBlank() } shouldBe block
        }
    }

    @Test
    fun `values are quoted when needed, and a hash in a value is not a comment`() {
        val document = YamlDocument().apply {
            entry("a", YamlDocument.plain("x # y"), "Why")
            entry("b", YamlDocument.quoted(mapOf("""No "1"""" to "é: b")), commentedOut = true)
        }
        document.toString() shouldBe """
            # Why
            a: 'x # y'

            # b:
            #   "No \"1\"": "é: b"

        """.trimIndent()
    }
}
