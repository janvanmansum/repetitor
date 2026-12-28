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
package repetitor.core.score

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.io.path.Path
import kotlin.test.Test
import repetitor.core.RepetitorException

class AudioSettingsTest {
    private fun parse(json: String): AudioSettings? = AudioSettings.parse(json.toByteArray(), Path("Song.mscz"))

    private val settings = parse(
        """
        {
          "activeSoundProfile": "MuseSounds",
          "tracks": [
            {
              "partId": "1",
              "instrumentId": "soprano",
              "in": {"resourceMeta": {"id": "Choir", "type": "muse_sampler"}},
              "out": {"volumeDb": -2.0, "balance": 0.25, "auxSends": [1, 2]},
              "soloMuteState": {"mute": false, "solo": true}
            },
            {"partId": "2"}
          ]
        }
        """.trimIndent()
    )!!

    @Test
    fun `a mix gives new settings and leaves original unchanged`() {
        val originalSettings = settings.tracks
        val (soprano, other) = settings.withMix(mapOf("1" to TrackSetting(gainDb = -3.0), "2" to TrackSetting(mute = true))).tracks
        soprano shouldBe originalSettings[0].copy(volumeDb = -5.0, solo = false)
        withClue("values that are missing are added") {
            other shouldBe originalSettings[1].copy(volumeDb = AudioSettings.MIN_VOLUME_DB, mute = true)
        }
        settings.tracks shouldBe originalSettings
    }

    @Test
    fun `settings that repetitor does not know are kept`() {
        val reread = AudioSettings.parse(settings.withMix(emptyMap()).toBytes(), Path("Song.mscz"))!!
        reread.toBytes().toString(Charsets.UTF_8).filterNot { it.isWhitespace() } shouldContain """"auxSends":[1,2]"""
    }

    @Test
    fun `a new part gets a channel at 0 dB, after the others`() {
        val added = settings.withTrack("3", "piano")
        added.tracks.dropLast(1) shouldBe settings.tracks
        added.tracks.last() shouldBe
                MixerTrack("3", "piano", volumeDb = 0.0, balance = 0.0, mute = false, solo = false, sound = null)
    }

    @Test
    fun `every channel gets the SoundFont, and keeps the sound chosen for it`() {
        val oohs = Sound.parse("Voice Oohs")
        val chosen = settings.withTrack("3", "alto").withMix(mapOf("2" to TrackSetting(sound = oohs)))
        val text = chosen.withSoundFont("FluidR3_GM").also { it.tracks.map { t -> t.sound } shouldBe listOf(null, oohs, null) }.text()
        text shouldContain """"activeSoundProfile":"MuseScoreBasic""""
        text shouldContain """"id":"FluidR3_GM\\0\\53""""
        Regex(""""soundFontName":"FluidR3_GM"""").findAll(text).count() shouldBe 3
        withClue("nothing left of the other sound library") { text shouldNotContain "muse_sampler" }
        withClue("the original is unchanged") { settings.text() shouldContain "muse_sampler" }
    }

    @Test
    fun `a sound can be chosen for a channel that had another sound library`() {
        val oohs = Sound.parse("Voice Oohs")
        val mixed = settings.withSoundFont("FluidR3_GM").withMix(mapOf("1" to TrackSetting(sound = oohs)))
        mixed.tracks.first().sound shouldBe oohs
        mixed.text() shouldContain """"id":"FluidR3_GM\\0\\53""""
    }

    private fun AudioSettings.text() = toBytes().toString(Charsets.UTF_8).filterNot { it.isWhitespace() }

    @Test
    fun `without tracks there is nothing to mix`() {
        val empty = parse("{}")!!
        empty.tracks.shouldBeEmpty()
        shouldThrow<RepetitorException> { empty.withMix(emptyMap()) }.message shouldBe "audiosettings.json in Song.mscz has no tracks"
        parse("[]").shouldBeNull()
    }
}
