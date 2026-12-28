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
package repetitor.core.render

import io.kotest.assertions.withClue
import io.kotest.matchers.paths.shouldExist
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.DynamicsConfig
import repetitor.core.config.HighNotesConfig
import repetitor.core.config.Instruments
import repetitor.core.config.MixConfig
import repetitor.core.config.PartFileConfig
import repetitor.core.config.SoundConfig
import repetitor.core.config.Speed
import repetitor.core.config.TuttiDynamicsConfig
import repetitor.core.config.TuttiFileConfig
import repetitor.core.score.Score
import repetitor.core.score.testScore

class RenderRecordTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val scorePath = testScore(dir)
    private val score = Score.open(scorePath)
    private val rendered = dir.resolve("rendered")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun header(at: String = "2026-12-16T21:30:05+01:00") =
        RenderRecord.Header(
            OffsetDateTime.parse(at),
            "repetitor render Stuk.mscz",
            "test",
            Path("/opt/mscore"),
            dir,
            listOf(dir.resolve("Stuk-S1.mp3"))
        )

    private fun text(config: Config, at: String = "2026-12-16T21:30:05+01:00") =
        RenderRecord.text(scorePath, RenderRecord.settingsUsed(config, score), header(at))

    @Test
    fun `render yml read as the score's settings gives the same settings`() {
        val config = ConfigFiles.DEFAULTS.overriddenBy(
            Config(
                part = PartFileConfig(
                    speeds = listOf("100%", "0.75").map(Speed::parse),
                    leadInMeasures = 2,
                    fillIncompleteMeasures = "always",
                    mix = MixConfig(pan = 0.6),
                    dynamics = DynamicsConfig(others = "cap", highNotes = HighNotesConfig(from = "B4")),
                    beat = true
                ),
                tutti = TuttiFileConfig(dynamics = TuttiDynamicsConfig(range = "p-f")),
                bitrate = 192,
                sound = SoundConfig(font = "FluidR3_GM"),
            )
        )
        val used = RenderRecord.settingsUsed(config, score)
        val file = dir.resolve("copy.yml")
        Files.writeString(file, RenderRecord.text(scorePath, used, header()))
        val reread = ConfigFiles.load(file)!!
        reread shouldBe used
        withClue("copied, it renders the same") { RenderRecord.settingsUsed(ConfigFiles.DEFAULTS.overriddenBy(reread), score) shouldBe used }
    }

    @Test
    fun `only the parts of the score are in it`() {
        val used = RenderRecord.settingsUsed(ConfigFiles.DEFAULTS, score)
        used.voices shouldBe listOf("Soprano", "Alto")
        used.labels.keys shouldBe setOf("Soprano", "Alto")
        used.sections!!.keys shouldBe setOf("sopranos", "altos")
        used.sound!!.instruments shouldBe Instruments(mapOf("Soprano" to "Voice Oohs", "Alto" to "Voice Oohs", "Piano" to "fromScore"))
    }

    private fun write(config: Config, at: String, scorePath: Path = this.scorePath) =
        RenderRecord.write(scorePath, text(config, at), OffsetDateTime.parse(at), rendered)

    private fun names() = rendered.listDirectoryEntries().map { it.name }.sorted()

    private val other = ConfigFiles.DEFAULTS.overriddenBy(Config(bitrate = 192))

    @Test
    fun `every render with other settings gets a file, named after its time`() {
        val first = write(ConfigFiles.DEFAULTS, "2026-12-16T21:30:05+01:00")
        first shouldBe rendered.resolve("${score.baseName}-2026-12-16_213005.render.yml")
        val second = write(other, "2026-12-17T10:00:00+01:00")
        val third = write(ConfigFiles.DEFAULTS, "2026-12-18T10:00:00+01:00")
        names() shouldBe listOf(first, second, third).map { it.name }
        withClue("nothing next to the score") { dir.listDirectoryEntries("*.{mscz,yml}").map { it.name } shouldBe listOf(scorePath.name) }
    }

    @Test
    fun `the same settings again replace the previous file`() {
        write(other, "2026-12-15T10:00:00+01:00")
        write(ConfigFiles.DEFAULTS, "2026-12-16T21:30:05+01:00")
        val last = write(ConfigFiles.DEFAULTS, "2026-12-17T10:00:00+01:00")
        names() shouldBe listOf("${score.baseName}-2026-12-15_100000.render.yml", last.name)
        last.readText() shouldContain "2026-12-17T10:00"
    }

    @Test
    fun `the file of a score with a longer name is left alone`() {
        val longer = write(ConfigFiles.DEFAULTS, "2026-12-16T21:30:05+01:00", Files.copy(scorePath, dir.resolve("${score.baseName}-2.mscz")))
        write(ConfigFiles.DEFAULTS, "2026-12-17T10:00:00+01:00")
        longer.shouldExist()
        names().size shouldBe 2
    }

    @Test
    fun `two renders at the same time get a number, and the highest is the last`() {
        val at = "2026-12-16T21:30:05+01:00"
        write(ConfigFiles.DEFAULTS, at)
        write(other, at)
        write(ConfigFiles.DEFAULTS, at)
        names() shouldBe listOf("", "-2", "-3").map { "${score.baseName}-2026-12-16_213005$it.render.yml" }.sorted()
    }
}
