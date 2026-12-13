package repetitor.core

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
    val mscx = """<?xml version="1.0" encoding="UTF-8"?><museScore version="4.40"><Score>$parts</Score></museScore>"""
    val tracks = partNames.indices.map { i ->
        mapOf(
            "partId" to "${i + 1}", "instrumentId" to "x",
            "out" to mapOf("volumeDb" to if (i == 0) -2.0 else 0.0, "balance" to 0.0),
            "soloMuteState" to mapOf("mute" to false, "solo" to (i == 1)),
        )
    } + mapOf("partId" to "999", "instrumentId" to "metronome", "out" to mapOf("volumeDb" to 0.0),
        "soloMuteState" to mapOf("mute" to true, "solo" to false))
    val audio = jacksonObjectMapper().writeValueAsBytes(mapOf("activeSoundProfile" to "MuseScore Basic", "tracks" to tracks))

    val path = dir.resolve(name)
    ZipOutputStream(Files.newOutputStream(path)).use { zip ->
        fun add(n: String, data: ByteArray) { zip.putNextEntry(ZipEntry(n)); zip.write(data); zip.closeEntry() }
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
    fun cleanUp() { dir.toFile().deleteRecursively() }

    @Test
    fun `reads parts and mixer channels`() {
        val score = Score.open(testScore(dir))
        assertEquals(listOf("Soprano", "Alto", "Piano"), score.parts.map { it.name })
        assertEquals(listOf(true, true, false), score.parts.map { it.isVoice })
        assertEquals("MuseScore Basic", score.soundProfile)
        assertEquals(-2.0, score.mixerTracks.first { it.partId == "1" }.volumeDb)
        assertTrue(score.mixerTracks.first { it.partId == "2" }.solo)
    }

    @Test
    fun `withMix adds gain to the saved volume, sets balance and mute, clears solo`() {
        val score = Score.open(testScore(dir))
        val bytes = score.withMix(mapOf(
            "1" to TrackSetting(gainDb = -16.0, balance = 0.5),
            "2" to TrackSetting(gainDb = 100.0),
            "3" to TrackSetting(mute = true),
        ))
        val copy = dir.resolve("copy.mscz")
        Files.write(copy, bytes)
        val tracks = Score.open(copy).mixerTracks.associateBy { it.partId }

        assertEquals(-18.0, tracks.getValue("1").volumeDb)
        assertEquals(0.5, tracks.getValue("1").balance)
        assertEquals(Score.MAX_VOLUME_DB, tracks.getValue("2").volumeDb)
        assertFalse(tracks.getValue("2").solo)
        assertTrue(tracks.getValue("3").mute)
        assertTrue(tracks.getValue("999").mute, "channels not in the mix stay as they were")
        assertEquals(
            ZipFile(score.path.toFile()).use { z -> z.entries().toList().map { it.name } },
            ZipFile(copy.toFile()).use { z -> z.entries().toList().map { it.name } },
            "all other files are copied",
        )
    }

    @Test
    fun `not a zip file gives a clear error`() {
        val bad = dir.resolve("bad.mscz")
        Files.writeString(bad, "not a zip")
        assertFailsWith<RepetitorException> { Score.open(bad) }
    }
}
