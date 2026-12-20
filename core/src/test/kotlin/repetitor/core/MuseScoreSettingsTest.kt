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
