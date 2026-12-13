package repetitor.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MuseScoreSettingsTest {
    private val ini = """
        [Geometries]
        EditStaff=@ByteArray(x)

        [application]
        hasCompletedFirstLaunchSetup=true
        playback\metronomeEnabled=true
        welcomeDialogShowOnStartup=false
    """.trimIndent()

    @Test
    fun `the metronome setting is switched off and the rest kept`() {
        assertTrue(MuseScoreSettings.metronomeEnabled(ini))
        val off = MuseScoreSettings.withMetronomeOff(ini)
        assertFalse(MuseScoreSettings.metronomeEnabled(off))
        assertEquals(ini.replace("metronomeEnabled=true", "metronomeEnabled=false"), off)
    }

    @Test
    fun `the setting is added when it is missing`() {
        val without = ini.lines().filterNot { it.contains("metronome") }.joinToString("\n")
        val off = MuseScoreSettings.withMetronomeOff(without)
        assertEquals("[application]\nplayback\\metronomeEnabled=false", off.lines().let { l ->
            val i = l.indexOf("[application]"); l[i] + "\n" + l[i + 1]
        })
        assertEquals("[application]\nplayback\\metronomeEnabled=false\n", MuseScoreSettings.withMetronomeOff(""))
        assertTrue(MuseScoreSettings.withMetronomeOff("[cloud]\nx=1").endsWith("[application]\nplayback\\metronomeEnabled=false\n"))
    }
}
