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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import org.w3c.dom.Element
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.FillMeasures
import repetitor.core.config.Lead
import repetitor.core.config.PartFileConfig
import repetitor.core.config.SectionConfig
import repetitor.core.config.Speed
import repetitor.core.config.TuttiFileConfig
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.score.Score
import repetitor.core.score.ScoreXml
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.scoreElement
import repetitor.core.score.toBytes

class LeadMeasuresTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    /** A pickup of 1/4 in 3/4, a full measure, and a measure of 2/4. */
    private val score = Score.open(scoreWithMeasures(dir))

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun staves(score: Score) = score.scoreXml.scoreElement().children("Staff").map { it.children("Measure") }
    private fun lengths(measures: List<Element>) = measures.map { it.getAttribute("len") }
    private fun changed(change: (String) -> String) = score.with(ScoreXml(change(score.scoreXml.toBytes().toString(Charsets.UTF_8)).toByteArray()))

    @Test
    fun `without extra measures the score is not changed`() {
        LeadMeasures.addTo(score, 0, 0) shouldBeSameInstanceAs score
    }

    @Test
    fun `a pickup is filled up, on top of the measures asked for`() {
        val staves = staves(LeadMeasures.addTo(score, 2, 1))
        staves.size shouldBe 2
        for (staff in staves) lengths(staff) shouldBe listOf("", "", "1/2", "1/4", "", "", "")
        withClue("a full first measure needs no fill") {
            lengths(staves(LeadMeasures.addTo(changed {
                it.replace("""<Measure len="1/4">""", "<Measure>").replace("<Measure><voice><Rest>", """<Measure len="1/4"><voice><Rest>""")
            }, 1, 1)).first()) shouldBe listOf("", "", "1/4", "", "")
        }
    }

    @Test
    fun `a short last measure is filled up`() {
        val short = changed { it.replace("<Measure><voice><TimeSig>", """<Measure len="1/4"><voice><TimeSig>""") }
        lengths(staves(LeadMeasures.addTo(short, 0, 1)).first()) shouldBe listOf("1/4", "", "1/4", "1/4", "")
    }

    @Test
    fun `always filling up works without extra measures`() {
        fun filled(score: Score, leadIn: Int = 0, leadOut: Int = 0) =
            lengths(staves(LeadMeasures.addTo(score, leadIn, leadOut, fill = FillMeasures.ALWAYS)).first())
        filled(score) shouldBe listOf("1/2", "1/4", "", "")
        withClue("filled up once") { filled(score, leadIn = 1) shouldBe listOf("", "1/2", "1/4", "", "") }
        val short = changed { it.replace("<Measure><voice><TimeSig>", """<Measure len="1/4"><voice><TimeSig>""") }
        filled(short) shouldBe listOf("1/2", "1/4", "", "1/4", "1/4")
        val complete = changed { it.replace("""<Measure len="1/4">""", "<Measure>") }
        withClue("nothing to fill up") { LeadMeasures.addTo(complete, 0, 0, fill = FillMeasures.ALWAYS) shouldBeSameInstanceAs complete }
    }

    @Test
    fun `with a Fine, the measure where the score ends is filled up`() {
        val jump = "<Jump><jumpTo>start</jumpTo><playUntil>fine</playUntil><continueAt/></Jump>"
        val fine = changed {
            it.replace("<TimeSig><sigN>2</sigN><sigD>4</sigD></TimeSig>", "")
                .replaceFirst("<Measure><voice>", """<Measure len="2/4"><Marker><label>fine</label></Marker><voice>""")
                .replaceFirst("<Measure><voice>", "<Measure>$jump<voice>")
                .replaceFirst("</Measure>", "</Measure><Measure><voice/></Measure>") // else 1/4 + 2/4 count as one measure
        }
        val measures = staves(LeadMeasures.addTo(fine, 0, 0, fill = FillMeasures.ALWAYS)).first()
        lengths(measures) shouldBe listOf("1/2", "1/4", "", "2/4", "", "1/4")
        measures.last().children("Marker").single().childText("label") shouldBe "repetitorLeadOut"
    }

    @Test
    fun `the beat counts on into the pickup`() {
        val staves = staves(LeadMeasures.addTo(BeatTrack.addTo(score), 1, 2))
        val ticks = staves.last().map { m ->
            m.getElementsByTagName("pitch").let { p -> (0 until p.length).map { p.item(it).textContent } }
        }
        ticks shouldBe listOf(
            listOf("76", "77", "77"), listOf("76", "77"), listOf("77"), // 1 2 3, 1 2, pickup on 3
            listOf("76", "77", "77"), listOf("76", "77"), // the score
            listOf("76", "77"), listOf("76", "77"),
        )
        withClue("only the beat plays") { staves.first().first().getElementsByTagName("Chord").length shouldBe 0 }
    }

    @Test
    fun `the tempo and time signature hold from the first added measure`() {
        val measures = staves(LeadMeasures.addTo(score, 1, 0)).first()
        measures.map { it.getElementsByTagName("Tempo").length } shouldBe listOf(1, 0, 0, 0, 0)
        measures.first().getElementsByTagName("sigN").item(0).textContent shouldBe "3"
        val slow = staves(Tempo.apply(LeadMeasures.addTo(score, 1, 0), Speed.parse("50%"))).first()
        slow.first().getElementsByTagName("tempo").item(0).textContent shouldBe "1"
    }

    @Test
    fun `repeats and jumps to the start skip the added measures, and Fine is followed by the last ones`() {
        val jump = "<Jump><text>D.C. al Fine</text><jumpTo>start</jumpTo><playUntil>fine</playUntil><continueAt></continueAt></Jump>"
        val dacapo = changed {
            it.replace("<startRepeat/>", "").replaceFirst("<Measure><voice>", "<Measure><endRepeat>2</endRepeat><voice>")
                .replaceFirst("<Measure><voice>", "<Measure>$jump<voice>")
        }
        val measures = staves(LeadMeasures.addTo(dacapo, 1, 1)).first()
        measures.indices.filter { measures[it].children("startRepeat").isNotEmpty() } shouldBe listOf(2)
        val markers = measures.map { m -> m.children("Marker").firstOrNull()?.childText("label") }
        val moved = measures[4].children("Jump").single()
        markers.indexOf(moved.childText("jumpTo")) shouldBe 2
        markers.indexOf(moved.childText("continueAt")) shouldBe 5
    }

    @Test
    fun `part and tutti files have their own measures`() {
        val config = ConfigFiles.DEFAULTS.overriddenBy(
            Config(
                voices = listOf("Soprano", "Piano"),
                labels = mapOf("Piano" to "P"),
                sections = ConfigFiles.DEFAULTS.sections!! + ("piano" to SectionConfig(1.0, listOf("Piano"))),
                part = PartFileConfig(leadInMeasures = 1),
                tutti = TuttiFileConfig(leadOutMeasures = 2),
            )
        )
        val variants = PracticeFilePlanner(config).plan(score)
        variants.map { staves(it.score!!).first().size } shouldBe listOf(5, 5, 5)
        lengths(staves(variants.first().score!!).first()) shouldBe listOf("", "1/2", "1/4", "", "")
        lengths(staves(variants.last().score!!).first()) shouldBe listOf("1/4", "", "", "", "")
        PracticeFilePlanner(ConfigFiles.DEFAULTS).lead shouldBe Lead(0, 0)
        val negative = config.overriddenBy(Config(part = PartFileConfig(leadInMeasures = -1)))
        shouldThrow<RepetitorException> { PracticeFilePlanner(negative) }
        PracticeFilePlanner(config.overriddenBy(Config(part = PartFileConfig(fillIncompleteMeasures = "always")))).lead.fill shouldBe FillMeasures.ALWAYS
        shouldThrow<RepetitorException> { PracticeFilePlanner(config.overriddenBy(Config(part = PartFileConfig(fillIncompleteMeasures = "no")))) }
    }
}
