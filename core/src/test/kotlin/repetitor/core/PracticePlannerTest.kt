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
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PracticePlannerTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val score = Score.open(testScore(dir))

    /** The defaults without sounds, so the tests of levels and files can compare whole mixes. */
    private val noSounds = Config.DEFAULTS.copy(sounds = emptyMap())

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    @Test
    fun `one file per voice plus tutti`() {
        val variants = PracticePlanner(noSounds).plan(score)
        assertEquals(listOf("S1", "A", "TUTTI"), variants.map { it.label })
    }

    @Test
    fun `focus mix uses the configured levels and pan`() {
        val config = noSounds.overriddenBy(Config(part = PartFileConfig(mix = MixConfig(pan = 0.8))))
        val soprano = PracticePlanner(config).plan(score).first()
        assertEquals(TrackSetting(0.0, -0.8), soprano.mix["1"])
        assertEquals(TrackSetting(-16.0, 0.8), soprano.mix["2"])
        assertEquals(TrackSetting(-3.0, null), soprano.mix["3"])
    }

    @Test
    fun `without pan the balance in the score is kept`() {
        val soprano = PracticePlanner(noSounds).plan(score).first()
        assertEquals(null, soprano.mix.getValue("2").balance)
    }

    @Test
    fun `only the part files, only the tutti file or only some voices`() {
        val planner = PracticePlanner(noSounds)
        assertEquals(listOf("TUTTI"), planner.plan(score, parts = false).map { it.label })
        assertEquals(listOf("S1", "A"), planner.plan(score, tutti = false).map { it.label })
        assertEquals(listOf("S1"), planner.plan(score, only = listOf("S1")).map { it.label }, "no tutti file with chosen voices")
        assertFailsWith<RepetitorException>("tutti is not a voice") { planner.plan(score, only = listOf("tutti")) }
        assertFailsWith<RepetitorException>("the old SATB-style label is gone") { planner.plan(score, only = listOf("SA")) }
    }

    @Test
    fun `only the tutti file with one voice is refused`() {
        val config = noSounds.overriddenBy(Config(voices = listOf("Soprano")))
        assertFailsWith<RepetitorException> { PracticePlanner(config).plan(score, parts = false) }
    }

    @Test
    fun `the tutti file has the voices as in the score and its own accompaniment level`() {
        val tutti = PracticePlanner(noSounds).plan(score, parts = false).single()
        assertEquals(mapOf("1" to TrackSetting(), "2" to TrackSetting(), "3" to TrackSetting()), tutti.mix, "accompaniment 0 dB by default")
        val softer = noSounds.overriddenBy(Config(
            part = PartFileConfig(mix = MixConfig(accompanimentDb = -20.0)),
            tutti = TuttiFileConfig(mix = TuttiMixConfig(accompanimentDb = -12.0)),
        ))
        assertEquals(TrackSetting(-12.0), PracticePlanner(softer).plan(score, parts = false).single().mix["3"])
        assertEquals(TrackSetting(-20.0), PracticePlanner(softer).plan(score, only = listOf("S1"), tutti = false).single().mix["3"])
    }

    @Test
    fun `skipped parts are muted everywhere and voices can be chosen explicitly`() {
        val config = noSounds.overriddenBy(Config(voices = listOf("Soprano"), skip = listOf("Piano")))
        val variants = PracticePlanner(config).plan(score)
        assertEquals(listOf("S1"), variants.map { it.label }, "a single voice gets no tutti file")
        assertEquals(TrackSetting(mute = true), variants[0].mix["3"])
        assertEquals(TrackSetting(-3.0), variants[0].mix["2"], "Alto is now accompaniment")
    }

    @Test
    fun `duplicate labels are refused`() {
        val s = Score.open(testScore(dir, "Dup.mscz", listOf("Soprano 1" to "voice.soprano", "Soprano 2" to "voice.soprano", "Sopranino 2" to "voice.soprano")))
        assertFailsWith<RepetitorException> { PracticePlanner(noSounds).plan(s) }
    }

    @Test
    fun `unknown voice is refused`() {
        assertFailsWith<RepetitorException> { PracticePlanner(noSounds).plan(score, only = listOf("Tenor")) }
    }

    private val splitScore by lazy {
        Score.open(testScore(dir, "Split.mscz", listOf("Soprano" to "voice.soprano", "Mezzo-soprano" to "voice.mezzo-soprano", "Alto" to "voice.alto")))
    }

    private fun gain(v: Variant, partId: String) = v.mix.getValue(partId).gainDb

    @Test
    fun `a split section is shared out, but the practised voice keeps its level`() {
        val variants = PracticePlanner(noSounds).plan(splitScore)
        assertEquals(listOf("S1", "S2", "A", "TUTTI"), variants.map { it.label })
        val (soprano, mezzo, _, tutti) = variants
        assertEquals(0.0, gain(soprano, "1"))
        assertEquals(-16 - 3.0103, gain(soprano, "2"), 0.001)
        assertEquals(-16.0, gain(soprano, "3"), 0.001)
        assertEquals(0.0, gain(mezzo, "2"))
        assertEquals(-3.0103, gain(tutti, "1"), 0.001)
        assertEquals(-3.0103, gain(tutti, "2"), 0.001)
        assertEquals(0.0, gain(tutti, "3"), 0.001)
    }

    @Test
    fun `section sizes set the balance between sections`() {
        val config = noSounds.copy(sections = mapOf(
            "sopranos" to SectionConfig(12.0, listOf("Soprano", "Mezzo-soprano")),
            "altos" to SectionConfig(4.0, listOf("Alto")),
        ))
        val sections = PracticePlanner(config).sections(splitScore)
        assertEquals(listOf("sopranos", "altos"), sections.map { it.name })
        assertEquals(10 * kotlin.math.log10(12.0 / 8) - 3.0103, sections[0].gainDb, 0.001)
        assertEquals(10 * kotlin.math.log10(4.0 / 8), sections[1].gainDb, 0.001)
        val tutti = PracticePlanner(config).plan(splitScore, parts = false).single()
        assertEquals(sections[0].gainDb, gain(tutti, "1"), 0.001)
        assertEquals(sections[1].gainDb, gain(tutti, "3"), 0.001)
    }

    @Test
    fun `sections are validated`() {
        fun fails(sections: Map<String, SectionConfig>, text: String) {
            val e = assertFailsWith<RepetitorException> { PracticePlanner(noSounds.copy(sections = sections)).plan(splitScore) }
            assertTrue(text in e.message!!, e.message)
        }
        fails(mapOf("sopranos" to SectionConfig(1.0, listOf("Soprano", "Mezzo-soprano"))), "Not in a section: Alto")
        fails(mapOf("all" to SectionConfig(1.0, listOf("Soprano", "Mezzo-soprano", "Alto")), "altos" to SectionConfig(1.0, listOf("Alto"))),
            "'Alto' is in several sections")
        fails(mapOf("all" to SectionConfig(null, listOf("Soprano", "Mezzo-soprano", "Alto"))), "Section 'all' has no size")
        fails(mapOf("all" to SectionConfig(0.0, listOf("Soprano", "Mezzo-soprano", "Alto"))), "must be more than 0")
    }

    @Test
    fun `sections are read from yaml and replace the ones before`() {
        val file = dir.resolve("s.yml")
        Files.writeString(file, "sections:\n  women:\n    size: 60\n    voices:\n      - \"Soprano\"\n      - \"Alto\"\n")
        val config = Config.DEFAULTS.overriddenBy(Config.load(file))
        assertEquals(mapOf("women" to SectionConfig(60.0, listOf("Soprano", "Alto"))), config.sections)
    }

    @Test
    fun abbreviations() {
        assertEquals("S2", PracticePlanner.abbreviate("Soprano 2"))
        assertEquals("MS", PracticePlanner.abbreviate("Mezzo-Soprano"))
    }

    @Test
    fun `a voice may not get the label of the tutti file`() {
        val config = noSounds.overriddenBy(Config(labels = mapOf("Soprano" to "Tutti")))
        assertFailsWith<RepetitorException> { PracticePlanner(config).plan(score) }
    }

    @Test
    fun `newest MuseScore version first`() {
        val names = listOf(
            "MuseScore-Studio-4.6.5.253511702-x86_64.AppImage",
            "MuseScore-Studio-4.7.6.261022093-x86_64.AppImage",
            "MuseScore-Studio-4.7.10.1-x86_64.AppImage",
        )
        val sorted = names.sortedWith { a, b -> MuseScore.versionComparator.compare(MuseScore.versionOf(b), MuseScore.versionOf(a)) }
        assertEquals(listOf(names[2], names[1], names[0]), sorted)
    }

    @Test
    fun `sounds come from the settings, unless the score's sounds are asked for`() {
        val score = Score.open(testScore(dir))
        val soprano = score.parts.first { it.name == "Soprano" }
        val alto = score.parts.first { it.name == "Alto" }
        val config = Config.DEFAULTS.overriddenBy(Config(sounds = mapOf("Alto" to "score", "Piano" to "Church Organ")))
        val planner = PracticePlanner(config)
        assertEquals(Sound(53), planner.sound(soprano), "built-in default for Soprano")
        assertNull(planner.sound(alto), "\"score\" keeps the sound in the score")

        val mix = planner.plan(score, tutti = false).first().mix
        assertEquals(Sound(53), mix.getValue("1").sound)
        assertEquals(Sound(19), mix.getValue("3").sound, "accompaniment too")

        val keep = PracticePlanner(config.overriddenBy(Config(scoreSounds = true)))
        assertTrue(keep.plan(score, tutti = false).first().mix.values.all { it.sound == null })
    }

    @Test
    fun `the files have the sound profile of their kind`() {
        val config = Config.DEFAULTS.overriddenBy(Config(tutti = TuttiFileConfig(soundProfile = "MuseSounds")))
        val variants = PracticePlanner(config).plan(Score.open(testScore(dir)))
        assertEquals(listOf(null, null, "MuseSounds"), variants.map { it.soundProfile })
    }

    @Test
    fun `an unknown sound is reported before rendering`() {
        val config = Config.DEFAULTS.overriddenBy(Config(sounds = mapOf("Piano" to "Grand Pianola")))
        assertFailsWith<RepetitorException> { PracticePlanner(config).plan(Score.open(testScore(dir))) }
    }
}
