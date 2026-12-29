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
package repetitor.core.config

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.RepetitorException
import repetitor.core.score.Level
import repetitor.core.score.Sound

class ConfigTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun load(text: String): Config? = dir.resolve("Stuk.repetitor.yml").also { Files.writeString(it, text) }.let(ConfigFiles::load)

    @Test
    fun `part and tutti sections, with yes and no`() {
        val config = ConfigFiles.DEFAULTS.overriddenBy(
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
        withClue("the rest from the defaults") { config.levels.otherVoicesDb shouldBe -6.0 }
        config.tutti?.dynamics?.range shouldBe "p-f"
        config.beatGroups shouldBe mapOf("7/8" to "3+2+2")
    }

    @Test
    fun `built-in defaults`() {
        val defaults = ConfigFiles.DEFAULTS
        defaults.levels shouldBe
                Levels(focusDb = 6.0, otherVoicesDb = -6.0, accompanimentDb = -12.0, pan = 0.0, beatDb = -3.0, pianoDb = 6.0)
        defaults.part!!.dynamics!!.settings() shouldBe DynamicsSettings(
            others = OthersDynamics.CAP, highNotes = HighNotes(71, 2, "B4", Level.MP), piano = PianoDynamics.STEADY
        )
        defaults.playAlongPianoEnabled.shouldBeTrue()
        defaults.beatInParts.shouldBeTrue()

        defaults.tuttiLevels shouldBe TuttiLevels(accompanimentDb = 0.0, beatDb = -12.0)
        defaults.beatInTutti.shouldBeTrue()

        withClue("not in the file") {
            for (speeds in listOf(defaults.partSpeeds, defaults.tuttiSpeeds)) speeds shouldBe listOf(Speed.NORMAL)
            for (lead in listOf(defaults.partLead, defaults.tuttiLead)) lead shouldBe Lead(0, 0, FillMeasures.ALWAYS)
        }
    }

    @Test
    fun `every voice in the default sections has a default sound`() {
        val instruments = ConfigFiles.DEFAULTS.sound!!.instruments!!
        ConfigFiles.DEFAULTS.sections!!.values.flatMap { it.voices }.filter { instruments.sound(it) == null }.shouldBeEmpty()
    }

    @Test
    fun `an unknown setting is refused, with the settings that are possible there`() {
        fun message(text: String) = shouldThrow<RepetitorException> { load(text) }.message!!.lines()[1].trim()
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
    fun `the SoundFont is MS Basic unless another one is set`() {
        Config().soundFontName shouldBe "MS Basic"
        ConfigFiles.DEFAULTS.soundFontName shouldBe "MS Basic"
        val config = ConfigFiles.DEFAULTS.overriddenBy(
            load(
                """
                sound:
                  font: FluidR3_GM
                  instruments:
                    Alto: Cello
            """.trimIndent()
            )
        )
        config.soundFontName shouldBe "FluidR3_GM"
        val instruments = config.sound!!.instruments!!
        instruments.sound("Alto") shouldBe Sound.parse("Cello")
        withClue("the other instruments stay as they were") { instruments.sound("Soprano") shouldBe Sound.parse("Voice Oohs") }
    }

    private fun instruments(value: String) = load("sound: {instruments: $value}")

    @Test
    fun `instruments can be the sounds in the score, for all parts or for one`() {
        val allFromScore = ConfigFiles.DEFAULTS.overriddenBy(instruments("fromScore"))
        withClue("the sounds of the defaults no longer count") { allFromScore.sound!!.instruments!!.sound("Soprano").shouldBeNull() }

        val withAlto = allFromScore.overriddenBy(instruments("{Alto: 42}")).sound!!.instruments!!
        withAlto.sound("Alto") shouldBe Sound(42)
        withClue("the others stay as in the score") { withAlto.sound("Soprano").shouldBeNull() }

        val one = ConfigFiles.DEFAULTS.overriddenBy(instruments("{Alto: fromScore}")).sound!!.instruments!!
        one.sound("Alto").shouldBeNull()
        one.sound("Soprano") shouldBe Sound.parse("Voice Oohs")
    }

    @Test
    fun `instruments cannot be another text`() {
        shouldThrow<RepetitorException> { instruments("Cello") }.message shouldContain "instruments must be fromScore, or a sound for each part"
        shouldThrow<RepetitorException> { instruments("{Alto: [1]}") }.message shouldContain """The sound of "Alto" must be"""
    }

    @Test
    fun `an empty file is no settings`() {
        load("").shouldBeNull()
    }
}
