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

import org.w3c.dom.Element
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LeadMeasuresTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    /** A pickup of 1/4 in 3/4, a full measure, and a measure of 2/4. */
    private val score = Score.open(scoreWithMeasures(dir))

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    private fun staves(score: Score) = parseXml(score.scoreXml).scoreElement().children("Staff").map { it.children("Measure") }
    private fun lengths(measures: List<Element>) = measures.map { it.getAttribute("len") }
    private fun changed(change: (String) -> String) = score.with(change(score.scoreXml.toString(Charsets.UTF_8)).toByteArray())

    @Test
    fun `without extra measures the score is not changed`() = assertSame(score, LeadMeasures.addTo(score, 0, 0))

    @Test
    fun `a pickup is filled up, on top of the measures asked for`() {
        val staves = staves(LeadMeasures.addTo(score, 2, 1))
        assertEquals(2, staves.size)
        for (staff in staves) assertEquals(listOf("", "", "1/2", "1/4", "", "", ""), lengths(staff))
        assertEquals(listOf("", "", "1/4", "", ""), lengths(staves(LeadMeasures.addTo(changed {
            it.replace("<Measure len=\"1/4\">", "<Measure>").replace("<Measure><voice><Rest>", "<Measure len=\"1/4\"><voice><Rest>")
        }, 1, 1)).first()), "a full first measure needs no fill")
    }

    @Test
    fun `a short last measure is filled up`() {
        val short = changed { it.replace("<Measure><voice><TimeSig>", "<Measure len=\"1/4\"><voice><TimeSig>") }
        assertEquals(listOf("1/4", "", "1/4", "1/4", ""), lengths(staves(LeadMeasures.addTo(short, 0, 1)).first()))
    }

    @Test
    fun `always filling up works without extra measures`() {
        fun filled(score: Score, leadIn: Int = 0, leadOut: Int = 0) =
            lengths(staves(LeadMeasures.addTo(score, leadIn, leadOut, fill = FillMeasures.ALWAYS)).first())
        assertEquals(listOf("1/2", "1/4", "", ""), filled(score))
        assertEquals(listOf("", "1/2", "1/4", "", ""), filled(score, leadIn = 1), "filled up once")
        val short = changed { it.replace("<Measure><voice><TimeSig>", "<Measure len=\"1/4\"><voice><TimeSig>") }
        assertEquals(listOf("1/2", "1/4", "", "1/4", "1/4"), filled(short))
        val complete = changed { it.replace("<Measure len=\"1/4\">", "<Measure>") }
        assertSame(complete, LeadMeasures.addTo(complete, 0, 0, fill = FillMeasures.ALWAYS), "nothing to fill up")
    }

    @Test
    fun `with a Fine, the measure where the score ends is filled up`() {
        val jump = "<Jump><jumpTo>start</jumpTo><playUntil>fine</playUntil><continueAt/></Jump>"
        val fine = changed {
            it.replace("<TimeSig><sigN>2</sigN><sigD>4</sigD></TimeSig>", "")
                .replaceFirst("<Measure><voice>", "<Measure len=\"2/4\"><Marker><label>fine</label></Marker><voice>")
                .replaceFirst("<Measure><voice>", "<Measure>$jump<voice>")
                .replaceFirst("</Measure>", "</Measure><Measure><voice/></Measure>") // else 1/4 + 2/4 count as one measure
        }
        val measures = staves(LeadMeasures.addTo(fine, 0, 0, fill = FillMeasures.ALWAYS)).first()
        assertEquals(listOf("1/2", "1/4", "", "2/4", "", "1/4"), lengths(measures))
        assertEquals("repetitorLeadOut", measures.last().children("Marker").single().childText("label"))
    }

    @Test
    fun `the beat counts on into the pickup`() {
        val staves = staves(LeadMeasures.addTo(BeatTrack.addTo(score), 1, 2))
        val ticks = staves.last().map { m ->
            m.getElementsByTagName("pitch").let { p -> (0 until p.length).map { p.item(it).textContent } }
        }
        assertEquals(listOf(
            listOf("76", "77", "77"), listOf("76", "77"), listOf("77"), // 1 2 3, 1 2, pickup on 3
            listOf("76", "77", "77"), listOf("76", "77"), // the score
            listOf("76", "77"), listOf("76", "77"),
        ), ticks)
        assertTrue(staves.first().first().getElementsByTagName("Chord").length == 0, "only the beat plays")
    }

    @Test
    fun `the tempo and time signature hold from the first added measure`() {
        val measures = staves(LeadMeasures.addTo(score, 1, 0)).first()
        assertEquals(listOf(1, 0, 0, 0, 0), measures.map { it.getElementsByTagName("Tempo").length })
        assertEquals("3", measures.first().getElementsByTagName("sigN").item(0).textContent)
        val slow = staves(Tempo.apply(LeadMeasures.addTo(score, 1, 0), Speed.parse("50%"))).first()
        assertEquals("1", slow.first().getElementsByTagName("tempo").item(0).textContent)
    }

    @Test
    fun `repeats and jumps to the start skip the added measures, and Fine is followed by the last ones`() {
        val jump = "<Jump><text>D.C. al Fine</text><jumpTo>start</jumpTo><playUntil>fine</playUntil><continueAt></continueAt></Jump>"
        val dacapo = changed {
            it.replace("<startRepeat/>", "").replaceFirst("<Measure><voice>", "<Measure><endRepeat>2</endRepeat><voice>")
                .replaceFirst("<Measure><voice>", "<Measure>$jump<voice>")
        }
        val measures = staves(LeadMeasures.addTo(dacapo, 1, 1)).first()
        assertEquals(listOf(2), measures.indices.filter { measures[it].children("startRepeat").isNotEmpty() })
        val markers = measures.map { m -> m.children("Marker").firstOrNull()?.childText("label") }
        val moved = measures[4].children("Jump").single()
        assertEquals(2, markers.indexOf(moved.childText("jumpTo")))
        assertEquals(5, markers.indexOf(moved.childText("continueAt")))
    }

    @Test
    fun `part and tutti files have their own measures`() {
        val config = Config.DEFAULTS.overriddenBy(Config(
            voices = listOf("Soprano", "Piano"),
            sections = Config.DEFAULTS.sections!! + ("piano" to SectionConfig(1.0, listOf("Piano"))),
            part = PartFileConfig(leadInMeasures = 1),
            tutti = TuttiFileConfig(leadOutMeasures = 2),
        ))
        val variants = PracticePlanner(config).plan(score)
        assertEquals(listOf(5, 5, 5), variants.map { staves(it.score!!).first().size })
        assertEquals(listOf("", "1/2", "1/4", "", ""), lengths(staves(variants.first().score!!).first()))
        assertEquals(listOf("1/4", "", "", "", ""), lengths(staves(variants.last().score!!).first()))
        assertEquals(Lead(0, 0), PracticePlanner(Config.DEFAULTS).lead)
        val negative = config.overriddenBy(Config(part = PartFileConfig(leadInMeasures = -1)))
        assertFailsWith<RepetitorException> { PracticePlanner(negative) }
        assertEquals(FillMeasures.ALWAYS, PracticePlanner(config.overriddenBy(Config(part = PartFileConfig(fillIncompleteMeasures = "always")))).lead.fill)
        assertFailsWith<RepetitorException> { PracticePlanner(config.overriddenBy(Config(part = PartFileConfig(fillIncompleteMeasures = "no")))) }
    }
}
