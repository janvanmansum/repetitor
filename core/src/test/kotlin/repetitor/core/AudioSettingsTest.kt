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
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.io.path.Path
import kotlin.test.Test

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
        reread.soundProfile shouldBe "MuseSounds"
        reread.toBytes().toString(Charsets.UTF_8).filterNot { it.isWhitespace() } shouldContain """"auxSends":[1,2]"""
    }

    @Test
    fun `a new part gets a channel at 0 dB, after the others`() {
        val added = settings.withTrack("3", "piano")
        added.tracks.dropLast(1) shouldBe settings.tracks
        added.tracks.last() shouldBe
                MixerTrack("3", "piano", volumeDb = 0.0, balance = 0.0, mute = false, solo = false, sound = null, isSoundFont = true)
    }

    @Test
    fun `with the profile MuseScore Basic, sounds can be chosen for channels that had Muse Sounds`() {
        val basic = settings.withSoundProfile("musescore basic")
        basic.soundProfile shouldBe "MuseScore Basic"
        basic.tracks.map { it.isSoundFont to it.sound } shouldBe listOf(true to null, true to null)

        val oohs = Sound.parse("Voice Oohs")
        val mixed = basic.withMix(mapOf("1" to TrackSetting(sound = oohs), "2" to TrackSetting(sound = oohs)))
        mixed.tracks.map { it.sound } shouldBe listOf(oohs, oohs)
        withClue("the profile does not replace a SoundFont sound") {
            mixed.withSoundProfile("MuseScore Basic").tracks shouldBe mixed.tracks
        }
        withClue("the original is unchanged") { settings.tracks.first().isSoundFont.shouldBeFalse() }
    }

    @Test
    fun `another profile removes SoundFont sounds, but keeps those of other sound libraries`() {
        val oohs = mapOf("2" to TrackSetting(sound = Sound.parse("Voice Oohs")))
        val withSoundFont = settings.withMix(emptyMap()).withTrack("3", "alto").withSoundProfile("MuseScore Basic").withMix(oohs)
        withSoundFont.tracks[1].sound shouldBe Sound.parse("Voice Oohs")

        val museSounds = withSoundFont.withSoundProfile("MuseSounds")
        museSounds.soundProfile shouldBe "MuseSounds"
        withClue("no sound can be chosen either") { museSounds.withMix(oohs).tracks.map { it.sound } shouldBe listOf(null, null, null) }
        museSounds.toBytes().toString(Charsets.UTF_8) shouldNotContain "fluid_soundfont"
        settings.withSoundProfile("MuseSounds").tracks.first().isSoundFont.shouldBeFalse()
    }

    @Test
    fun `without tracks there is nothing to mix`() {
        val empty = parse("{}")!!
        empty.soundProfile.shouldBeNull()
        empty.tracks.shouldBeEmpty()
        shouldThrow<RepetitorException> { empty.withMix(emptyMap()) }.message shouldBe "audiosettings.json in Song.mscz has no tracks"
        parse("[]").shouldBeNull()
    }
}
