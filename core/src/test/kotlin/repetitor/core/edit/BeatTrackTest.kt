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
package repetitor.core.edit

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.PartFileConfig
import repetitor.core.config.SectionConfig
import repetitor.core.config.TuttiFileConfig
import repetitor.core.config.TuttiMixConfig
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.TrackSetting
import repetitor.core.score.children
import repetitor.core.score.compactXml
import repetitor.core.score.scoreElement

class BeatTrackTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun pattern(meter: String, groups: Map<String, String> = emptyMap()) =
        BeatTrack.describe(BeatTrack.pattern(Meter.parse(meter)!!, groups))

    @Test
    fun `default patterns follow the main beats`() {
        pattern("2/2") shouldBe "H> L"
        pattern("3/4") shouldBe "H> L L"
        pattern("4/4") shouldBe "H> L L> L"
        pattern("3/8") shouldBe "H> L L"
        pattern("6/8") shouldBe "H> L L L> L L"
        pattern("6/4") shouldBe "H> L L L> L L"
        pattern("9/8") shouldBe "H> L L L> L L L> L L"
        pattern("12/8") shouldBe "H> L L L> L L L> L L L> L L"
        pattern("5/8") shouldBe "H> L L L> L"
        pattern("7/8") shouldBe "H> L L> L L> L L"
    }

    @Test
    fun `groups can be set per time signature`() {
        pattern("7/8", mapOf("7/8" to "3+2+2")) shouldBe "H> L L L> L L> L"
        shouldThrow<RepetitorException> { pattern("7/8", mapOf("7/8" to "3+3")) }
    }

    private fun m(meter: String, len: String? = null) = BeatTrack.MeasureInfo(Meter.parse(meter)!!, len)

    @Test
    fun `a pickup plays the last beats, split measures count on`() {
        val whole = 1920
        BeatTrack.starts(listOf(m("3/4", "1/4"), m("3/4"), m("3/4", "2/4")), whole) shouldBe listOf(960, 0, 0)
        BeatTrack.starts(
            listOf(m("6/8", "5/8"), m("6/8", "1/8"), m("6/8"), m("6/8", "5/8"), m("6/8", "1/8")), whole,
        ) shouldBe listOf(0, 1200, 0, 0, 1200)
    }

    @Test
    fun `events of a pickup and of a full measure`() {
        val pickup = BeatTrack.events(m("6/8", "1/8"), start = 1200, division = 480, overrides = emptyMap())
        pickup shouldBe listOf(BeatTrack.Note(Tick.LOW, "eighth"))
        val full = BeatTrack.events(m("3/4"), start = 0, division = 480, overrides = emptyMap())
        full shouldBe listOf(Tick.HIGH_ACCENT, Tick.LOW, Tick.LOW).map { BeatTrack.Note(it, "quarter") }
    }

    @Test
    fun `addTo adds a part, a staff and a mixer channel`() {
        val score = Score.open(scoreWithMeasures(dir))
        val withBeat = BeatTrack.addTo(score)

        val beat = withBeat.parts.last()
        beat.isGeneratedBeat.shouldBeTrue()
        beat.id shouldBe "3"
        val channel = withBeat.mixerTracks.single { it.partId == "3" }
        channel.volumeDb shouldBe 0.0

        val scoreElement = withBeat.scoreXml.scoreElement()
        val staves = scoreElement.children("Staff")
        staves.map { it.getAttribute("id") } shouldBe listOf("1", "2", "3")
        val measures = staves.last().children("Measure")
        measures.map { it.getAttribute("len") } shouldBe listOf("1/4", "", "")
        measures.map { it.getElementsByTagName("Chord").length } shouldBe listOf(1, 3, 2)
        BeatTrack.meters(withBeat) shouldBe listOf(Meter(3, 4), Meter(2, 4))
        withClue("the original is not changed") { score.parts.size shouldBe 2 }
    }

    @Test
    fun `planner adds the beat only when enabled and there are no own wood blocks`() {
        val score = Score.open(scoreWithMeasures(dir))
        PracticeFilePlanner(ConfigFiles.DEFAULTS).beatSkipReason(score) shouldBe "off"
        val on = ConfigFiles.DEFAULTS.overriddenBy(Config(part = PartFileConfig(beat = true)))
        val prepared = PracticeFilePlanner(on).prepare(score)
        PracticeFilePlanner(on).role(prepared.parts.last()) shouldBe Role.BEAT
        withClue("not added twice") { PracticeFilePlanner(on).prepare(prepared) shouldBe prepared }

        val variant = PracticeFilePlanner(on).plan(prepared, tutti = false).first()
        variant.mix.getValue("3") shouldBe TrackSetting(ConfigFiles.DEFAULT_MIX.beatDb!!)
    }

    @Test
    fun `the beat can be in the part files, the tutti file or both`() {
        val score = Score.open(scoreWithMeasures(dir))
        fun beatOf(part: Boolean, tutti: Boolean): List<TrackSetting> {
            val config = ConfigFiles.DEFAULTS.overriddenBy(
                Config(
                    voices = listOf("Soprano", "Piano"), // two voices, so there is a tutti file
                    labels = mapOf("Piano" to "P"),
                    sections = ConfigFiles.DEFAULTS.sections!! + ("piano" to SectionConfig(1.0, listOf("Piano"))),
                    part = PartFileConfig(beat = part),
                    tutti = TuttiFileConfig(beat = tutti, mix = TuttiMixConfig(beatDb = -10.0)),
                )
            )
            val planner = PracticeFilePlanner(config)
            val prepared = planner.prepare(score)
            val beat = prepared.parts.single { planner.role(it) == Role.BEAT }
            return planner.plan(prepared).map { it.mix.getValue(beat.id) } // S1, P, TUTTI
        }

        val muted = TrackSetting(mute = true)
        val part = TrackSetting(ConfigFiles.DEFAULT_MIX.beatDb!!)
        beatOf(part = true, tutti = false) shouldBe listOf(part, part, muted)
        beatOf(part = false, tutti = true) shouldBe listOf(muted, muted, TrackSetting(-10.0))
        beatOf(part = true, tutti = true) shouldBe listOf(part, part, TrackSetting(-10.0))
    }
}

/** A score with Soprano and Piano, a pickup of 1/4 in 3/4, one full 3/4 measure and one 2/4 measure. */
internal fun scoreWithMeasures(dir: Path): Path {
    val mscx = compactXml(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <museScore version="4.60">
          <Score>
            <Division>480</Division>
            <Part id="1">
              <Staff/>
              <trackName>Soprano</trackName>
              <Instrument id="x"><instrumentId>voice.soprano</instrumentId></Instrument>
            </Part>
            <Part id="2">
              <Staff/>
              <trackName>Piano</trackName>
              <Instrument id="x"><instrumentId>keyboard.piano</instrumentId></Instrument>
            </Part>
            <Staff id="1">
              <VBox/>
              <Measure len="1/4">
                <eid>m1</eid>
                <startRepeat/>
                <voice>
                  <TimeSig><sigN>3</sigN><sigD>4</sigD></TimeSig>
                  <Tempo><tempo>2</tempo></Tempo>
                  <Chord>
                    <durationType>quarter</durationType>
                    <Lyrics><text>la</text></Lyrics>
                    <Note><pitch>72</pitch></Note>
                  </Chord>
                </voice>
              </Measure>
              <Measure>
                <voice>
                  <Rest><durationType>measure</durationType><duration>3/4</duration></Rest>
                </voice>
              </Measure>
              <Measure>
                <voice>
                  <TimeSig><sigN>2</sigN><sigD>4</sigD></TimeSig>
                  <Rest><durationType>measure</durationType><duration>2/4</duration></Rest>
                </voice>
              </Measure>
            </Staff>
            <Staff id="2">
              <Measure len="1/4"><voice/></Measure>
              <Measure><voice/></Measure>
              <Measure><voice/></Measure>
            </Staff>
          </Score>
        </museScore>
    """
    )
    val tracks = listOf("1", "2").map { mapOf("partId" to it, "out" to mapOf("volumeDb" to 0.0)) }
    val audio = jacksonObjectMapper().writeValueAsBytes(mapOf("tracks" to tracks))
    val path = dir.resolve("Measures.mscz")
    ZipOutputStream(Files.newOutputStream(path)).use { zip ->
        fun add(n: String, data: ByteArray) {
            zip.putNextEntry(ZipEntry(n)); zip.write(data); zip.closeEntry()
        }
        add("Measures.mscx", mscx.toByteArray())
        add("audiosettings.json", audio)
    }
    return path
}
