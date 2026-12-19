package repetitor.core

import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConfigTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    private fun load(text: String): Config? = dir.resolve("Stuk.repetitor.yml").also { Files.writeString(it, text) }.let(Config::load)

    @Test
    fun `part and tutti sections, with yes and no`() {
        val config = Config.DEFAULTS.overriddenBy(load("""
            part:
              mix:
                accompanimentDb: -32
              piano: yes
              beat: no
            tutti:
              mix:
                accompanimentDb: -20
              dynamics:
                range: p-f
              beat: true
            beat:
              groups:
                "7/8": 3+2+2
        """.trimIndent()))
        assertTrue(config.pianoEnabled)
        assertTrue(!config.beatInParts)
        assertTrue(config.beatInTutti)
        assertEquals(-32.0, config.levels.accompanimentDb)
        assertEquals(-20.0, config.tuttiLevels.accompanimentDb)
        assertEquals(-16.0, config.levels.otherVoicesDb, "the rest from the defaults")
        assertEquals("p-f", config.tutti?.dynamics?.range)
        assertEquals(mapOf("7/8" to "3+2+2"), config.beatGroups)
    }

    @Test
    fun `defaults of the tutti file`() {
        assertEquals(TuttiLevels(accompanimentDb = 0.0, beatDb = -3.0), Config.DEFAULTS.tuttiLevels)
        assertTrue(!Config.DEFAULTS.beatEnabled && !Config.DEFAULTS.pianoEnabled)
    }

    @Test
    fun `the old format is refused with a hint`() {
        val e = assertFailsWith<RepetitorException> { load("mix:\n  focusDb: 0\ndynamics:\n  range: p-f\n") }
        assertTrue(e.message!!.contains("mix, dynamics now go under 'part:'"), e.message)
        val beat = assertFailsWith<RepetitorException> { load("beat:\n  enabled: true\n") }
        assertTrue(beat.message!!.contains("part: beat: yes"), beat.message)
    }

    @Test
    fun `part and tutti have their own sound profile`() {
        assertEquals(null, Config.DEFAULTS.partSoundProfile)
        val config = Config.DEFAULTS.overriddenBy(load("tutti:\n  soundProfile: MuseSounds\n"))
        assertEquals(null, config.partSoundProfile)
        assertEquals("MuseSounds", config.tuttiSoundProfile)
        assertEquals(null, config.overriddenBy(load("tutti:\n  soundProfile: score\n")).tuttiSoundProfile, "back to the score's own")
        val e = assertFailsWith<RepetitorException> { load("soundProfile: MuseSounds\n") }
        assertTrue(e.message!!.contains("soundProfile now goes under 'part:'"), e.message)
    }

    @Test
    fun `an empty file is no settings`() {
        assertEquals(null, load(""))
    }
}
