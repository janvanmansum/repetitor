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
    fun `an unknown setting is refused, with the settings that are possible there`() {
        fun message(text: String) = assertFailsWith<RepetitorException> { load(text) }.message!!.substringAfter(".yml: ")
        val top = message("mix:\n  focusDb: 0\n")
        assertTrue(top.startsWith("unknown setting \"mix\". Possible here: voices, "), top)
        assertEquals(
            "unknown setting \"otherVoiceDb\" in \"part: mix\". " +
                "Possible here: focusDb, otherVoicesDb, accompanimentDb, pan, beatDb, pianoDb",
            message("part:\n  mix:\n    otherVoiceDb: -20\n"),
        )
        assertEquals("unknown setting \"enabled\" in \"beat\". Possible here: groups", message("beat:\n  enabled: true\n"))
        val fragment = message("fragments:\n  - name: A\n  - name: B\n    part:\n      speed: 75%\n")
        assertTrue(fragment.startsWith("unknown setting \"speed\" in \"fragments: number 2: part\". Possible here: speeds, "), fragment)
    }

    @Test
    fun `part and tutti have their own sound profile`() {
        assertEquals(null, Config.DEFAULTS.partSoundProfile)
        val config = Config.DEFAULTS.overriddenBy(load("tutti:\n  soundProfile: MuseSounds\n"))
        assertEquals(null, config.partSoundProfile)
        assertEquals("MuseSounds", config.tuttiSoundProfile)
        assertEquals(null, config.overriddenBy(load("tutti:\n  soundProfile: score\n")).tuttiSoundProfile, "back to the score's own")
        assertFailsWith<RepetitorException>("only under part: and tutti:") { load("soundProfile: MuseSounds\n") }
    }

    @Test
    fun `an empty file is no settings`() {
        assertEquals(null, load(""))
    }
}
