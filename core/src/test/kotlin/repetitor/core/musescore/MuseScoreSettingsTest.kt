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
package repetitor.core.musescore

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import kotlin.io.path.Path
import kotlin.test.Test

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
        MuseScoreSettings.metronomeEnabled(ini).shouldBeTrue()
        val off = MuseScoreSettings.withMetronomeOff(ini)
        MuseScoreSettings.metronomeEnabled(off).shouldBeFalse()
        off shouldBe ini.replace("metronomeEnabled=true", "metronomeEnabled=false")
    }

    @Test
    fun `the directories for SoundFonts come from the settings`() {
        MuseScoreSettings.soundFontDirs(ini).shouldBeEmpty()
        val one = """
            [application]
            paths\mySoundfonts=/home/me/fonts
        """.trimIndent()
        MuseScoreSettings.soundFontDirs(one) shouldBe listOf(Path("/home/me/fonts"))
        val two = """
            [application]
            paths\mySoundfonts="C:/fonts;D:\\more fonts"
        """.trimIndent()
        MuseScoreSettings.soundFontDirs(two) shouldBe listOf(Path("C:/fonts"), Path("""D:\more fonts"""))
    }

    @Test
    fun `the setting is added when it is missing`() {
        val without = ini.lines().filterNot { it.contains("metronome") }.joinToString("\n")
        val off = MuseScoreSettings.withMetronomeOff(without)
        off.lines().let { l ->
            val i = l.indexOf("[application]"); l[i] + "\n" + l[i + 1]
        } shouldBe """
            [application]
            playback\metronomeEnabled=false
        """.trimIndent()
        // The empty line gives the text a line break at the end.
        val added = """
            [application]
            playback\metronomeEnabled=false

        """.trimIndent()
        MuseScoreSettings.withMetronomeOff("") shouldBe added
        MuseScoreSettings.withMetronomeOff(
            """
            [cloud]
            x=1
        """.trimIndent()
        ) shouldEndWith added
    }
}
