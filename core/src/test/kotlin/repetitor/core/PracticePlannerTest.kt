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
        assertEquals(listOf("S1", "A", "SA"), variants.map { it.label })
    }

    @Test
    fun `focus mix uses the configured levels and pan`() {
        val config = noSounds.overriddenBy(Config(mix = MixConfig(pan = 0.8)))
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
    fun `minus one mutes the voice and leaves the rest as in the score`() {
        val variants = PracticePlanner(noSounds).plan(score, only = listOf("alto"), tutti = false, minusOne = true)
        assertEquals(listOf("A", "A-minus"), variants.map { it.label })
        assertEquals(mapOf("1" to TrackSetting(), "2" to TrackSetting(mute = true), "3" to TrackSetting()), variants[1].mix)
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

    @Test
    fun abbreviations() {
        assertEquals("S2", PracticePlanner.abbreviate("Soprano 2"))
        assertEquals("MS", PracticePlanner.abbreviate("Mezzo-Soprano"))
        assertEquals("SATB", PracticePlanner.tuttiLabel(listOf("B", "Bar", "T", "A2", "A1", "S1")))
        assertEquals("tutti", PracticePlanner.tuttiLabel(listOf("S1", "S2")))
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
    fun `an unknown sound is reported before rendering`() {
        val config = Config.DEFAULTS.overriddenBy(Config(sounds = mapOf("Piano" to "Grand Pianola")))
        assertFailsWith<RepetitorException> { PracticePlanner(config).plan(Score.open(testScore(dir))) }
    }
}
