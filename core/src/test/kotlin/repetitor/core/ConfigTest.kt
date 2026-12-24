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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test

class ConfigTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun load(text: String): Config? = dir.resolve("Stuk.repetitor.yml").also { Files.writeString(it, text) }.let(Config::load)

    @Test
    fun `part and tutti sections, with yes and no`() {
        val config = Config.DEFAULTS.overriddenBy(
            load(
                """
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
        """.trimIndent()
            )
        )
        config.playAlongPianoEnabled.shouldBeTrue()
        config.beatInParts.shouldBeFalse()
        config.beatInTutti.shouldBeTrue()
        config.levels.accompanimentDb shouldBe -32.0
        config.tuttiLevels.accompanimentDb shouldBe -20.0
        withClue("the rest from the defaults") { config.levels.otherVoicesDb shouldBe -16.0 }
        config.tutti?.dynamics?.range shouldBe "p-f"
        config.beatGroups shouldBe mapOf("7/8" to "3+2+2")
    }

    @Test
    fun `defaults of the tutti file`() {
        Config.DEFAULTS.tuttiLevels shouldBe TuttiLevels(accompanimentDb = 0.0, beatDb = -3.0)
        Config.DEFAULTS.beatEnabled.shouldBeFalse()
        Config.DEFAULTS.playAlongPianoEnabled.shouldBeFalse()
    }

    @Test
    fun `an unknown setting is refused, with the settings that are possible there`() {
        fun message(text: String) = shouldThrow<RepetitorException> { load(text) }.message!!.substringAfter(".yml: ")
        val top = message(
            """
            mix:
              focusDb: 0
        """.trimIndent()
        )
        top shouldStartWith """unknown setting "mix". Possible here: voices, """
        message(
            """
            part:
              mix:
                otherVoiceDb: -20
        """.trimIndent()
        ) shouldBe
                """unknown setting "otherVoiceDb" in "part: mix". """ +
                "Possible here: focusDb, otherVoicesDb, accompanimentDb, pan, beatDb, pianoDb"
        message(
            """
            beat:
              enabled: true
        """.trimIndent()
        ) shouldBe """unknown setting "enabled" in "beat". Possible here: groups"""
        val fragment = message(
            """
            fragments:
              - name: A
              - name: B
                part:
                  speed: 75%
        """.trimIndent()
        )
        fragment shouldStartWith """unknown setting "speed" in "fragments: number 2: part". Possible here: speeds, """
    }

    @Test
    fun `part and tutti have their own sound profile`() {
        Config.DEFAULTS.partSoundProfile.shouldBeNull()
        val config = Config.DEFAULTS.overriddenBy(
            load(
                """
            tutti:
              soundProfile: MuseSounds
        """.trimIndent()
            )
        )
        config.partSoundProfile.shouldBeNull()
        config.tuttiSoundProfile shouldBe "MuseSounds"
        withClue("back to the score's own") {
            config.overriddenBy(
                load(
                    """
                tutti:
                  soundProfile: score
            """.trimIndent()
                )
            ).tuttiSoundProfile.shouldBeNull()
        }
        withClue("only under part: and tutti:") { shouldThrow<RepetitorException> { load("soundProfile: MuseSounds") } }
    }

    @Test
    fun `an empty file is no settings`() {
        load("").shouldBeNull()
    }
}
