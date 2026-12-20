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
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BeatTrackTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    private fun pattern(meter: String, groups: Map<String, String> = emptyMap()) =
        BeatTrack.describe(BeatTrack.pattern(Meter.parse(meter)!!, groups))

    @Test
    fun `default patterns follow the main beats`() {
        assertEquals("H> L", pattern("2/2"))
        assertEquals("H> L L", pattern("3/4"))
        assertEquals("H> L L> L", pattern("4/4"))
        assertEquals("H> L L", pattern("3/8"))
        assertEquals("H> L L L> L L", pattern("6/8"))
        assertEquals("H> L L L> L L", pattern("6/4"))
        assertEquals("H> L L L> L L L> L L", pattern("9/8"))
        assertEquals("H> L L L> L L L> L L L> L L", pattern("12/8"))
        assertEquals("H> L L L> L", pattern("5/8"))
        assertEquals("H> L L> L L> L L", pattern("7/8"))
    }

    @Test
    fun `groups can be set per time signature`() {
        assertEquals("H> L L L> L L> L", pattern("7/8", mapOf("7/8" to "3+2+2")))
        assertFailsWith<RepetitorException> { pattern("7/8", mapOf("7/8" to "3+3")) }
    }

    private fun m(meter: String, len: String? = null) = BeatTrack.MeasureInfo(Meter.parse(meter)!!, len)

    @Test
    fun `a pickup plays the last beats, split measures count on`() {
        val whole = 1920
        assertEquals(listOf(960, 0, 0), BeatTrack.starts(listOf(m("3/4", "1/4"), m("3/4"), m("3/4", "2/4")), whole))
        assertEquals(listOf(0, 1200, 0, 0, 1200), BeatTrack.starts(
            listOf(m("6/8", "5/8"), m("6/8", "1/8"), m("6/8"), m("6/8", "5/8"), m("6/8", "1/8")), whole))
    }

    @Test
    fun `events of a pickup and of a full measure`() {
        val pickup = BeatTrack.events(m("6/8", "1/8"), start = 1200, division = 480, overrides = emptyMap())
        assertEquals(listOf(BeatTrack.Note(Tick.LOW, "eighth")), pickup)
        val full = BeatTrack.events(m("3/4"), start = 0, division = 480, overrides = emptyMap())
        assertEquals(
            listOf(Tick.HIGH_ACCENT, Tick.LOW, Tick.LOW).map { BeatTrack.Note(it, "quarter") },
            full,
        )
    }

    @Test
    fun `addTo adds a part, a staff and a mixer channel`() {
        val score = Score.open(scoreWithMeasures(dir))
        val withBeat = BeatTrack.addTo(score)

        val beat = withBeat.parts.last()
        assertTrue(beat.isGeneratedBeat)
        assertEquals("3", beat.id)
        val channel = withBeat.mixerTracks.single { it.partId == "3" }
        assertEquals(0.0, channel.volumeDb)

        val scoreElement = parseXml(withBeat.scoreXml).scoreElement()
        val staves = scoreElement.children("Staff")
        assertEquals(listOf("1", "2", "3"), staves.map { it.getAttribute("id") })
        val measures = staves.last().children("Measure")
        assertEquals(listOf("1/4", "", ""), measures.map { it.getAttribute("len") })
        assertEquals(listOf(1, 3, 2), measures.map { it.getElementsByTagName("Chord").length })
        assertEquals(listOf(Meter(3, 4), Meter(2, 4)), BeatTrack.meters(withBeat))
        assertEquals(2, score.parts.size, "the original is not changed")
    }

    @Test
    fun `planner adds the beat only when enabled and there are no own wood blocks`() {
        val score = Score.open(scoreWithMeasures(dir))
        assertEquals("off", PracticePlanner(Config.DEFAULTS).beatSkipReason(score))
        val on = Config.DEFAULTS.overriddenBy(Config(part = PartFileConfig(beat = true)))
        val prepared = PracticePlanner(on).prepare(score)
        assertEquals(Role.BEAT, PracticePlanner(on).role(prepared.parts.last()))
        assertEquals(prepared, PracticePlanner(on).prepare(prepared), "not added twice")

        val variant = PracticePlanner(on).plan(prepared, tutti = false).first()
        assertEquals(TrackSetting(Config.DEFAULT_MIX.beatDb!!), variant.mix.getValue("3"))
    }

    @Test
    fun `the beat can be in the part files, the tutti file or both`() {
        val score = Score.open(scoreWithMeasures(dir))
        fun beatOf(part: Boolean, tutti: Boolean): List<TrackSetting> {
            val config = Config.DEFAULTS.overriddenBy(Config(
                voices = listOf("Soprano", "Piano"), // two voices, so there is a tutti file
                sections = Config.DEFAULTS.sections!! + ("piano" to SectionConfig(1.0, listOf("Piano"))),
                part = PartFileConfig(beat = part),
                tutti = TuttiFileConfig(beat = tutti, mix = TuttiMixConfig(beatDb = -10.0)),
            ))
            val planner = PracticePlanner(config)
            val prepared = planner.prepare(score)
            val beat = prepared.parts.single { planner.role(it) == Role.BEAT }
            return planner.plan(prepared).map { it.mix.getValue(beat.id) } // S1, P, TUTTI
        }
        val muted = TrackSetting(mute = true)
        val part = TrackSetting(Config.DEFAULT_MIX.beatDb!!)
        assertEquals(listOf(part, part, muted), beatOf(part = true, tutti = false))
        assertEquals(listOf(muted, muted, TrackSetting(-10.0)), beatOf(part = false, tutti = true))
        assertEquals(listOf(part, part, TrackSetting(-10.0)), beatOf(part = true, tutti = true))
    }
}

/** A score with Soprano and Piano, a pickup of 1/4 in 3/4, one full 3/4 measure and one 2/4 measure. */
internal fun scoreWithMeasures(dir: Path): Path {
    fun part(id: Int, name: String, instrument: String) =
        """<Part id="$id"><Staff/><trackName>$name</trackName><Instrument id="x"><instrumentId>$instrument</instrumentId></Instrument></Part>"""
    val staff1 = """
        <Staff id="1">
          <VBox/>
          <Measure len="1/4"><eid>m1</eid><startRepeat/><voice><TimeSig><sigN>3</sigN><sigD>4</sigD></TimeSig><Tempo><tempo>2</tempo></Tempo><Chord><durationType>quarter</durationType><Lyrics><text>la</text></Lyrics><Note><pitch>72</pitch></Note></Chord></voice></Measure>
          <Measure><voice><Rest><durationType>measure</durationType><duration>3/4</duration></Rest></voice></Measure>
          <Measure><voice><TimeSig><sigN>2</sigN><sigD>4</sigD></TimeSig><Rest><durationType>measure</durationType><duration>2/4</duration></Rest></voice></Measure>
        </Staff>"""
    val staff2 = """<Staff id="2"><Measure len="1/4"><voice/></Measure><Measure><voice/></Measure><Measure><voice/></Measure></Staff>"""
    val mscx = """<?xml version="1.0" encoding="UTF-8"?><museScore version="4.60"><Score><Division>480</Division>""" +
        part(1, "Soprano", "voice.soprano") + part(2, "Piano", "keyboard.piano") + staff1 + staff2 + "</Score></museScore>"
    val tracks = listOf("1", "2").map { mapOf("partId" to it, "out" to mapOf("volumeDb" to 0.0)) }
    val audio = jacksonObjectMapper().writeValueAsBytes(mapOf("tracks" to tracks))
    val path = dir.resolve("Measures.mscz")
    ZipOutputStream(Files.newOutputStream(path)).use { zip ->
        fun add(n: String, data: ByteArray) { zip.putNextEntry(ZipEntry(n)); zip.write(data); zip.closeEntry() }
        add("Measures.mscx", mscx.toByteArray())
        add("audiosettings.json", audio)
    }
    return path
}
