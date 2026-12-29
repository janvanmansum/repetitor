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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.inspectors.forAll
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.Instruments
import repetitor.core.config.MixConfig
import repetitor.core.config.PLAIN_DEFAULTS
import repetitor.core.config.PartFileConfig
import repetitor.core.config.SectionConfig
import repetitor.core.config.SoundConfig
import repetitor.core.config.TuttiFileConfig
import repetitor.core.config.TuttiMixConfig
import repetitor.core.score.Score
import repetitor.core.score.Sound
import repetitor.core.score.TrackSetting
import repetitor.core.score.testScore

class PracticeFilePlannerTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val score = Score.open(testScore(dir))

    /** The defaults without sounds, so the tests of levels and files can compare whole mixes. */
    private val noSounds = PLAIN_DEFAULTS.copy(sound = null)

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    @Test
    fun `one file per voice plus tutti`() {
        val variants = PracticeFilePlanner(noSounds).plan(score)
        variants.map { it.label } shouldBe listOf("S1", "A", "TUTTI")
    }

    @Test
    fun `focus mix uses the configured levels and pan`() {
        val config = noSounds.overriddenBy(Config(part = PartFileConfig(mix = MixConfig(pan = 0.8))))
        val soprano = PracticeFilePlanner(config).plan(score).first()
        soprano.mix["1"] shouldBe TrackSetting(0.0, -0.8)
        soprano.mix["2"] shouldBe TrackSetting(-16.0, 0.8)
        soprano.mix["3"] shouldBe TrackSetting(-3.0, null)
    }

    @Test
    fun `without pan the balance in the score is kept`() {
        val soprano = PracticeFilePlanner(noSounds).plan(score).first()
        soprano.mix.getValue("2").balance.shouldBeNull()
    }

    @Test
    fun `only the part files, only the tutti file or only some voices`() {
        val planner = PracticeFilePlanner(noSounds)
        planner.plan(score, parts = false).map { it.label } shouldBe listOf("TUTTI")
        planner.plan(score, tutti = false).map { it.label } shouldBe listOf("S1", "A")
        withClue("no tutti file with chosen voices") { planner.plan(score, only = listOf("S1")).map { it.label } shouldBe listOf("S1") }
        withClue("tutti is not a voice") { shouldThrow<RepetitorException> { planner.plan(score, only = listOf("tutti")) } }
        withClue("the old SATB-style label is gone") { shouldThrow<RepetitorException> { planner.plan(score, only = listOf("SA")) } }
    }

    @Test
    fun `only the tutti file with one voice is refused`() {
        val config = noSounds.overriddenBy(Config(voices = listOf("Soprano")))
        shouldThrow<RepetitorException> { PracticeFilePlanner(config).plan(score, parts = false) }
    }

    @Test
    fun `the tutti file has the voices as in the score and its own accompaniment level`() {
        val tutti = PracticeFilePlanner(noSounds).plan(score, parts = false).single()
        withClue("accompaniment 0 dB by default") {
            tutti.mix shouldBe mapOf("1" to TrackSetting(), "2" to TrackSetting(), "3" to TrackSetting())
        }
        val softer = noSounds.overriddenBy(
            Config(
                part = PartFileConfig(mix = MixConfig(accompanimentDb = -20.0)),
                tutti = TuttiFileConfig(mix = TuttiMixConfig(accompanimentDb = -12.0)),
            )
        )
        PracticeFilePlanner(softer).plan(score, parts = false).single().mix["3"] shouldBe TrackSetting(-12.0)
        PracticeFilePlanner(softer).plan(score, only = listOf("S1"), tutti = false).single().mix["3"] shouldBe TrackSetting(-20.0)
    }

    @Test
    fun `skipped parts are muted everywhere and voices can be chosen explicitly`() {
        val config = noSounds.overriddenBy(Config(voices = listOf("Soprano"), skip = listOf("Piano")))
        val variants = PracticeFilePlanner(config).plan(score)
        withClue("a single voice gets no tutti file") { variants.map { it.label } shouldBe listOf("S1") }
        variants[0].mix["3"] shouldBe TrackSetting(mute = true)
        withClue("Alto is now accompaniment") { variants[0].mix["2"] shouldBe TrackSetting(-3.0) }
    }

    @Test
    fun `duplicate labels are refused`() {
        val s = Score.open(
            testScore(
                dir,
                "Dup.mscz",
                listOf("Soprano 1" to "voice.soprano", "Soprano 2" to "voice.soprano", "Sopranino 2" to "voice.soprano")
            )
        )
        val config = noSounds.overriddenBy(Config(labels = mapOf("Soprano 1" to "S1", "Soprano 2" to "S2", "Sopranino 2" to "S2")))
        shouldThrow<RepetitorException> { PracticeFilePlanner(config).plan(s) }.message shouldContain "Several voices get the label S2"
    }

    @Test
    fun `unknown voice is refused`() {
        shouldThrow<RepetitorException> { PracticeFilePlanner(noSounds).plan(score, only = listOf("Tenor")) }
    }

    private val splitScore by lazy {
        Score.open(
            testScore(
                dir,
                "Split.mscz",
                listOf("Soprano" to "voice.soprano", "Mezzo-soprano" to "voice.mezzo-soprano", "Alto" to "voice.alto")
            )
        )
    }

    private fun gain(v: Variant, partId: String) = v.mix.getValue(partId).gainDb

    @Test
    fun `a split section is shared out, but the practiced voice keeps its level`() {
        val variants = PracticeFilePlanner(noSounds).plan(splitScore)
        variants.map { it.label } shouldBe listOf("S1", "S2", "A", "TUTTI")
        val (soprano, mezzo, _, tutti) = variants
        gain(soprano, "1") shouldBe 0.0
        gain(soprano, "2") shouldBe ((-16 - 3.0103) plusOrMinus 0.001)
        gain(soprano, "3") shouldBe (-16.0 plusOrMinus 0.001)
        gain(mezzo, "2") shouldBe 0.0
        gain(tutti, "1") shouldBe (-3.0103 plusOrMinus 0.001)
        gain(tutti, "2") shouldBe (-3.0103 plusOrMinus 0.001)
        gain(tutti, "3") shouldBe (0.0 plusOrMinus 0.001)
    }

    @Test
    fun `section sizes set the balance between sections`() {
        val config = noSounds.copy(
            sections = mapOf(
                "sopranos" to SectionConfig(12.0, listOf("Soprano", "Mezzo-soprano")),
                "altos" to SectionConfig(4.0, listOf("Alto")),
            )
        )
        val sections = PracticeFilePlanner(config).sections(splitScore)
        sections.map { it.name } shouldBe listOf("sopranos", "altos")
        sections[0].gainDb shouldBe (10 * kotlin.math.log10(12.0 / 8) - 3.0103 plusOrMinus 0.001)
        sections[1].gainDb shouldBe (10 * kotlin.math.log10(4.0 / 8) plusOrMinus 0.001)
        val tutti = PracticeFilePlanner(config).plan(splitScore, parts = false).single()
        gain(tutti, "1") shouldBe (sections[0].gainDb plusOrMinus 0.001)
        gain(tutti, "3") shouldBe (sections[1].gainDb plusOrMinus 0.001)
    }

    @Test
    fun `sections are validated`() {
        fun fails(sections: Map<String, SectionConfig>, text: String) {
            val e = shouldThrow<RepetitorException> { PracticeFilePlanner(noSounds.copy(sections = sections)).plan(splitScore) }
            e.message shouldContain text
        }
        fails(mapOf("sopranos" to SectionConfig(1.0, listOf("Soprano", "Mezzo-soprano"))), "Not in a section: Alto")
        fails(
            mapOf("all" to SectionConfig(1.0, listOf("Soprano", "Mezzo-soprano", "Alto")), "altos" to SectionConfig(1.0, listOf("Alto"))),
            "'Alto' is in several sections"
        )
        fails(mapOf("all" to SectionConfig(null, listOf("Soprano", "Mezzo-soprano", "Alto"))), "Section 'all' has no size")
        fails(mapOf("all" to SectionConfig(0.0, listOf("Soprano", "Mezzo-soprano", "Alto"))), "must be more than 0")
    }

    @Test
    fun `sections are read from yaml and replace the ones before`() {
        val file = dir.resolve("s.yml")
        Files.writeString(
            file, """
            sections:
              women:
                size: 60
                voices:
                  - "Soprano"
                  - "Alto"
        """.trimIndent()
        )
        val config = PLAIN_DEFAULTS.overriddenBy(ConfigFiles.load(file))
        config.sections shouldBe mapOf("women" to SectionConfig(60.0, listOf("Soprano", "Alto")))
    }

    @Test
    fun `a voice without a label is refused`() {
        val s = Score.open(testScore(dir, "NoLabel.mscz", listOf("Alto" to "voice.alto", "Boy Soprano 2" to "voice.soprano")))
        val config = noSounds.copy(sections = mapOf("all" to SectionConfig(1.0, listOf("Alto", "Boy Soprano 2"))))
        val planner = PracticeFilePlanner(config)
        val all = PracticeFilePlanner.Selection(emptyList(), parts = true, tutti = true)
        shouldThrow<RepetitorException> { planner.plan(s) }.message shouldContain "No label for: Boy Soprano 2."
        shouldThrow<RepetitorException> { planner.select(s, null, all) }.message shouldContain "No label for: Boy Soprano 2."
        val labeled = config.overriddenBy(Config(labels = mapOf("Boy Soprano 2" to "BS2")))
        PracticeFilePlanner(labeled).plan(s).map { it.label } shouldBe listOf("A", "BS2", "TUTTI")
        withClue("accompaniment needs no label") {
            PracticeFilePlanner(config.overriddenBy(Config(voices = listOf("Alto")))).plan(s).map { it.label } shouldBe listOf("A")
        }
    }

    @Test
    fun `every voice in the default sections has a default label`() {
        val names = ConfigFiles.DEFAULTS.sections!!.values.flatMap { it.voices }
        (names - ConfigFiles.DEFAULTS.labels.keys) shouldBe emptyList()
    }

    @Test
    fun `a voice may not get the label of the tutti file`() {
        val config = noSounds.overriddenBy(Config(labels = mapOf("Soprano" to "Tutti")))
        shouldThrow<RepetitorException> { PracticeFilePlanner(config).plan(score) }
    }

    @Test
    fun `sounds come from the settings, unless the score's sounds are asked for`() {
        val score = Score.open(testScore(dir))
        val soprano = score.parts.first { it.name == "Soprano" }
        val alto = score.parts.first { it.name == "Alto" }
        val config = PLAIN_DEFAULTS.overriddenBy(
            Config(
                sound = SoundConfig(
                    instruments = Instruments(
                        mapOf(
                            "Alto" to "fromScore",
                            "Piano" to "Church Organ"
                        )
                    )
                )
            )
        )
        val planner = PracticeFilePlanner(config)
        withClue("built-in default for Soprano") { planner.sound(soprano) shouldBe Sound(53) }
        withClue("fromScore keeps the sound in the score") { planner.sound(alto).shouldBeNull() }

        val mix = planner.plan(score, tutti = false).first().mix
        mix.getValue("1").sound shouldBe Sound(53)
        withClue("accompaniment too") { mix.getValue("3").sound shouldBe Sound(19) }

        val keep = PracticeFilePlanner(config.overriddenBy(Config(sound = SoundConfig(instruments = Instruments.FROM_SCORE))))
        keep.plan(score, tutti = false).first().mix.values.forAll { it.sound.shouldBeNull() }
    }

    @Test
    fun `an unknown sound is reported before rendering`() {
        val config = PLAIN_DEFAULTS.overriddenBy(Config(sound = SoundConfig(instruments = Instruments(mapOf("Piano" to "Grand Pianola")))))
        shouldThrow<RepetitorException> { PracticeFilePlanner(config).plan(Score.open(testScore(dir))) }
    }
}
