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

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test

/** Builds a minimal .mscz with Soprano, Alto, Piano and a metronome channel. */
fun testScore(dir: Path, name: String = "Test.mscz", partNames: List<Pair<String, String>> = defaultParts): Path {
    val parts = partNames.mapIndexed { i, (name, instrument) ->
        """
        <Part id="${i + 1}">
          <Staff/>
          <trackName>$name</trackName>
          <Instrument id="x"><longName>$name</longName><instrumentId>$instrument</instrumentId></Instrument>
        </Part>"""
    }.joinToString("")
    val mscx = compactXml(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <museScore version="4.40">
          <Score>$parts</Score>
        </museScore>
    """
    )
    val tracks = partNames.indices.map { i ->
        mapOf(
            "partId" to "${i + 1}", "instrumentId" to "x",
            "out" to mapOf("volumeDb" to if (i == 0) -2.0 else 0.0, "balance" to 0.0),
            "soloMuteState" to mapOf("mute" to false, "solo" to (i == 1)),
            "in" to mapOf(
                "resourceMeta" to if (i == 1) mapOf("id" to "Choir", "type" to "muse_sampler")
                else mapOf("id" to "MS Basic", "type" to "fluid_soundfont", "attributes" to mapOf("soundFontName" to "MS Basic"))
            ),
        )
    } + mapOf(
        "partId" to "999", "instrumentId" to "metronome", "out" to mapOf("volumeDb" to 0.0),
        "soloMuteState" to mapOf("mute" to true, "solo" to false)
    )
    val audio = jacksonObjectMapper().writeValueAsBytes(mapOf("activeSoundProfile" to "MuseScore Basic", "tracks" to tracks))

    val path = dir.resolve(name)
    ZipOutputStream(Files.newOutputStream(path)).use { zip ->
        fun add(n: String, data: ByteArray) {
            zip.putNextEntry(ZipEntry(n)); zip.write(data); zip.closeEntry()
        }
        add("META-INF/container.xml", """<container><rootfiles><rootfile full-path="Test.mscx"/></rootfiles></container>""".toByteArray())
        add("Test.mscx", mscx.toByteArray())
        add("audiosettings.json", audio)
    }
    return path
}

val defaultParts = listOf("Soprano" to "voice.soprano", "Alto" to "voice.alto", "Piano" to "keyboard.piano")

class ScoreTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    @Test
    fun `reads parts and mixer channels`() {
        val score = Score.open(testScore(dir))
        score.parts.map { it.name } shouldBe listOf("Soprano", "Alto", "Piano")
        score.parts.map { it.isVoice } shouldBe listOf(true, true, false)
        score.soundProfile shouldBe "MuseScore Basic"
        score.mixerTracks.first { it.partId == "1" }.volumeDb shouldBe -2.0
        score.mixerTracks.first { it.partId == "2" }.solo.shouldBeTrue()
    }

    @Test
    fun `a muted channel is also turned down, as MuseScore mutes it too late`() {
        val copy = dir.resolve("copy.mscz")
        Files.write(copy, Score.open(testScore(dir)).withMix(mapOf("1" to TrackSetting(mute = true))))
        val track = Score.open(copy).mixerTracks.first { it.partId == "1" }
        track.mute.shouldBeTrue()
        track.volumeDb shouldBe AudioSettings.MIN_VOLUME_DB
    }

    @Test
    fun `the parts made in MuseScore are not in the copy`() {
        val path = testScore(dir)
        val withParts = dir.resolve("parts.mscz")
        ZipOutputStream(Files.newOutputStream(withParts)).use { out ->
            ZipFile(path.toFile()).use { zip ->
                for (e in zip.entries()) {
                    out.putNextEntry(ZipEntry(e.name)); zip.getInputStream(e).copyTo(out); out.closeEntry()
                }
            }
            out.putNextEntry(ZipEntry("Excerpts/0_Soprano/0_Soprano.mscx")); out.write("<museScore/>".toByteArray()); out.closeEntry()
        }
        val copy = dir.resolve("copy.mscz")
        Files.write(copy, Score.open(withParts).withMix(emptyMap()))
        fun names(p: Path) = ZipFile(p.toFile()).use { zip -> zip.entries().toList().map { it.name }.toSet() }
        names(copy) shouldBe names(path)
    }

    @Test
    fun `withMix adds gain to the saved volume, sets balance and mute, clears solo`() {
        val score = Score.open(testScore(dir))
        val bytes = score.withMix(
            mapOf(
                "1" to TrackSetting(gainDb = -16.0, balance = 0.5),
                "2" to TrackSetting(gainDb = 100.0),
                "3" to TrackSetting(mute = true),
            )
        )
        val copy = dir.resolve("copy.mscz")
        Files.write(copy, bytes)
        val tracks = Score.open(copy).mixerTracks.associateBy { it.partId }

        tracks.getValue("1").volumeDb shouldBe -18.0
        tracks.getValue("1").balance shouldBe 0.5
        tracks.getValue("2").volumeDb shouldBe AudioSettings.MAX_VOLUME_DB
        tracks.getValue("2").solo.shouldBeFalse()
        tracks.getValue("3").mute.shouldBeTrue()
        withClue("channels not in the mix stay as they were") { tracks.getValue("999").mute.shouldBeTrue() }
        withClue("all other files are copied") {
            ZipFile(copy.toFile()).use { z -> z.entries().toList().map { it.name } } shouldBe
                    ZipFile(score.path.toFile()).use { z -> z.entries().toList().map { it.name } }
        }
    }

    @Test
    fun `withMix chooses SoundFont sounds, but leaves other sound libraries alone`() {
        val score = Score.open(testScore(dir))
        val copy = dir.resolve("copy.mscz")
        Files.write(
            copy, score.withMix(
                mapOf(
                    "1" to TrackSetting(sound = Sound.parse("Choir Aahs")),
                    "2" to TrackSetting(sound = Sound.parse("Choir Aahs")),
                )
            )
        )
        val tracks = Score.open(copy).mixerTracks.associateBy { it.partId }
        tracks.getValue("1").sound shouldBe Sound(52)
        tracks.getValue("1").isSoundFont.shouldBeTrue()
        tracks.getValue("2").sound.shouldBeNull()
        tracks.getValue("2").isSoundFont.shouldBeFalse()
        val json = jacksonObjectMapper().readTree(java.util.zip.ZipFile(copy.toFile()).use { z ->
            z.getInputStream(z.getEntry("audiosettings.json")).readBytes()
        })
        val meta = json["tracks"].first { it["partId"].asText() == "1" }["in"]["resourceMeta"]
        meta["id"].asText() shouldBe "MS Basic\\0\\52"
        meta["attributes"]["presetName"].asText() shouldBe "Choir Aahs"
    }

    @Test
    fun `sounds by name or number`() {
        Sound.parse("voice oohs") shouldBe Sound(53)
        Sound.parse("19") shouldBe Sound(19)
        val e = shouldThrow<RepetitorException> { Sound.parse("Voice Ohs") }
        e.message shouldContain "Voice Oohs"
    }

    @Test
    fun `not a zip file gives a clear error`() {
        val bad = dir.resolve("bad.mscz")
        Files.writeString(bad, "not a zip")
        shouldThrow<RepetitorException> { Score.open(bad) }
    }
}
