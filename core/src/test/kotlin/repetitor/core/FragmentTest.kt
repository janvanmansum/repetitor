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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FragmentTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val template = Score.open(scoreWithMeasures(dir))

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    private val sig = "<TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>"
    private fun note(type: String, pitch: Int, inNote: String = "", inChord: String = "") =
        "<Chord>$inChord<durationType>$type</durationType><Note>$inNote<pitch>$pitch</pitch></Note></Chord>"
    private fun tie(side: String, location: String) = "<Spanner type=\"Tie\"><$side><location>$location</location></$side></Spanner>"
    private fun quarters(pitch: Int) = (0..3).joinToString("") { note("quarter", pitch + it) }
    private val emptyMeasure = "<Measure><voice><Rest><durationType>measure</durationType><duration>4/4</duration></Rest></voice></Measure>"

    /** A score in 4/4 with these measures in the first staff; "x" for the number of the measure times 10 as pitches. */
    private fun score(vararg measures: String): Score {
        val xml = template.scoreXml.toString(Charsets.UTF_8)
        val staff = measures.joinToString("") { if (it.startsWith("<Measure")) it else "<Measure><voice>$it</voice></Measure>" }
        return template.with((xml.substringBefore("<Staff id=\"1\">") + "<Staff id=\"1\">$staff</Staff>" +
            "<Staff id=\"2\">${emptyMeasure.repeat(measures.size)}</Staff></Score></museScore>").toByteArray())
    }

    private fun fragment(start: Int? = null, startBeat: String? = null, end: Int? = null, endBefore: String? = null, held: String? = null) =
        FragmentConfig("F", start, startBeat?.toBigDecimal(), end, endBefore?.toBigDecimal(), held)

    private fun measures(score: Score, staff: Int = 0) =
        parseXml(score.scoreXml).scoreElement().children("Staff")[staff].children("Measure")

    /** "60:quarter" for a note, "-:quarter" for a rest, with "." for a dot. */
    private fun Element.content(): List<String> = children("voice").flatMap { it.children() }.filter { it.tagName == "Chord" || it.tagName == "Rest" }.map { c ->
        (c.children("Note").joinToString("+") { it.childText("pitch")!! }.ifEmpty { "-" }) + ":" + c.childText("durationType") + (if (c.childText("dots") == "1") "." else "")
    }

    private val plain = score(sig + quarters(10), quarters(20), quarters(30), quarters(40))

    @Test
    fun `a song ends before the pickup of the next, which starts with it`() {
        val first = Fragment.cut(plain, fragment(end = 2, endBefore = "4"))
        assertEquals(listOf("", "3/4"), measures(first.score).map { it.getAttribute("len") })
        assertEquals(listOf("20:quarter", "21:quarter", "22:quarter"), measures(first.score).last().content())
        assertEquals(Frac.of(3, 4), first.end)

        val second = Fragment.cut(plain, fragment(start = 2, startBeat = "4"))
        for (staff in 0..1) assertEquals(listOf("1/4", "", ""), measures(second.score, staff).map { it.getAttribute("len") })
        assertEquals(listOf("23:quarter"), measures(second.score).first().content())
        assertEquals(listOf("-:measure"), measures(second.score, 1).first().content())
        assertEquals(Frac.of(3, 4), second.start)
        assertEquals("4", measures(second.score).first().getElementsByTagName("sigN").item(0).textContent)
        assertTrue(first.warnings.isEmpty() && second.warnings.isEmpty())
    }

    @Test
    fun `a fragment can be in one measure`() {
        val cut = Fragment.cut(plain, fragment(2, "2", 2, "4"))
        assertEquals(listOf("21:quarter", "22:quarter"), measures(cut.score).single().content())
        assertFailsWith<RepetitorException> { Fragment.cut(plain, fragment(2, "3", 2, "3")) }
        assertFailsWith<RepetitorException> { Fragment.cut(plain, fragment(3, end = 2)) }
        assertFailsWith<RepetitorException> { Fragment.cut(plain, fragment(2, "5")) }
        assertFailsWith<RepetitorException> { Fragment.cut(plain, fragment(2, "2.3")) }
        assertFailsWith<RepetitorException> { Fragment.cut(plain, fragment(9)) }
    }

    @Test
    fun `extra measures are filled up from the position in the measure`() {
        // 1 beat and then 3: together one measure in length, but not one measure.
        val cut = Fragment.cut(BeatTrack.addTo(plain), fragment(2, "4", 3, "4"))
        val led = LeadMeasures.addTo(cut.score, 1, 1, position = cut.start to cut.end)
        assertEquals(listOf("", "3/4", "1/4", "3/4", "1/4", ""), measures(led).map { it.getAttribute("len") })
        val ticks = measures(led, 2).map { m -> m.content().map { it.substringBefore(":") } }
        assertEquals(listOf(listOf("76", "77", "77", "77"), listOf("76", "77", "77"), listOf("77"), listOf("76", "77", "77"), listOf("77"),
            listOf("76", "77", "77", "77")), ticks)
    }

    @Test
    fun `a note held at the start is left out or struck again`() {
        val half = score(sig + note("half", 60) + note("half", 61), quarters(20))
        assertEquals(listOf("-:quarter", "61:half"), measures(Fragment.cut(half, fragment(1, "2")).score).first().content())
        assertEquals(listOf("60:quarter", "61:half"), measures(Fragment.cut(half, fragment(1, "2", held = "play")).score).first().content())
        assertEquals(listOf("60:quarter"), measures(Fragment.cut(half, fragment(1, end = 1, endBefore = "2")).score).first().content(), "cut off at the end")
        assertFailsWith<RepetitorException> { Fragment.cut(half, fragment(held = "maybe")) }
    }

    @Test
    fun `tied notes from before the start are one note`() {
        val tied = score(
            sig + note("whole", 60, tie("next", "<measures>1</measures>")),
            note("whole", 60, tie("prev", "<measures>-1</measures>") + tie("next", "<measures>1</measures>")),
            note("half", 60, tie("prev", "<measures>-1</measures>")) + note("half", 60),
        )
        assertEquals(listOf(listOf("-:whole"), listOf("-:half", "60:half")), measures(Fragment.cut(tied, fragment(2)).score).map { it.content() })
        val play = measures(Fragment.cut(tied, fragment(2, "2", held = "play")).score)
        assertEquals(listOf(listOf("60:half."), listOf("60:half", "60:half")), play.map { it.content() })
        fun ties(e: Element) = e.getElementsByTagName("Spanner").let { l -> (0 until l.length).map { l.item(it) as Element } }
        val (out, back) = ties(play[0]).single() to ties(play[1]).single()
        assertEquals("1", out.getElementsByTagName("measures").item(0).textContent)
        assertEquals(0, out.getElementsByTagName("fractions").length)
        assertEquals("-1", back.getElementsByTagName("measures").item(0).textContent)
        assertTrue(ties(measures(Fragment.cut(tied, fragment(1, end = 1)).score).single()).isEmpty(), "nothing to tie to")
    }

    @Test
    fun `a length that is no single note becomes tied notes`() {
        val whole = score(sig + note("whole", 60), quarters(20))
        val measure = measures(Fragment.cut(whole, fragment(1, "2.5", held = "play")).score).first()
        assertEquals("5/8", measure.getAttribute("len"))
        assertEquals(listOf("60:half", "60:eighth"), measure.content())
        assertEquals(listOf("1/2", "-1/2"), measure.getElementsByTagName("fractions").let { l -> (0 until l.length).map { l.item(it).textContent } })
    }

    @Test
    fun `a tuplet is kept whole`() {
        val tuplet = "<Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes></Tuplet>" +
            (0..2).joinToString("") { note("eighth", 50 + it) } + "<endTuplet/>"
        val score = score(sig + note("quarter", 60) + tuplet + note("half", 61))
        fun tags(f: FragmentConfig) = measures(Fragment.cut(score, f).score).single().children("voice").single().children().map { it.tagName }
        assertEquals(listOf("TimeSig", "Tuplet", "Chord", "Chord", "Chord", "endTuplet"), tags(fragment(1, "2", 1, "3")))
        assertEquals(listOf("TimeSig", "Chord"), tags(fragment(1, "3")))
        assertEquals(listOf("TimeSig", "Chord"), tags(fragment(1, end = 1, endBefore = "2")))
        assertFailsWith<RepetitorException> { Fragment.cut(score, fragment(1, "2.5")) }
    }

    @Test
    fun `tempo and dynamics from before the start hold`() {
        val score = score(
            "$sig<Tempo><tempo>1.5</tempo></Tempo><Dynamic><subtype>p</subtype></Dynamic>" + quarters(10),
            "<Tempo><tempo>2.5</tempo></Tempo>" + quarters(20),
            "<Tempo><tempo>9</tempo><followText>1</followText><text>Tempo primo</text></Tempo><Dynamic><subtype>f</subtype></Dynamic>" + quarters(30),
        )
        fun texts(e: Element, tag: String) = e.getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it).textContent } }
        val second = measures(Fragment.cut(score, fragment(2, "2")).score)
        assertEquals(listOf("2.5"), texts(second[0], "tempo"))
        assertEquals(listOf("p"), texts(second[0], "subtype"))
        assertEquals(listOf("1.5"), texts(second[1], "tempo"), "the first tempo is not in the fragment")
        val third = measures(Fragment.cut(score, fragment(3)).score).single()
        assertEquals(listOf("f"), texts(third, "subtype"), "only its own")
        assertEquals(listOf("1.5"), texts(third, "tempo"))
    }

    private fun hairpin(side: String, location: String) =
        "<Spanner type=\"HairPin\">${if (side == "next") "<HairPin><subtype>0</subtype></HairPin>" else ""}<$side><location>$location</location></$side></Spanner>"

    @Test
    fun `lines stay when they are inside`() {
        val score = score(
            sig + note("half", 10) + hairpin("next", "<measures>1</measures><fractions>-1/2</fractions>") + note("half", 11),
            hairpin("prev", "<measures>-1</measures><fractions>1/2</fractions>") + quarters(20),
        )
        fun spanners(f: FragmentConfig) = measures(Fragment.cut(score, f).score).flatMap { m ->
            m.getElementsByTagName("location").let { l -> (0 until l.length).map { l.item(it) as Element } }
                .filter { it.parentNode.nodeName in listOf("next", "prev") }.map { it.childText("measures") to it.childText("fractions") }
        }
        assertEquals(listOf("1" to "-1/4", "-1" to "1/4"), spanners(fragment(1, "2")))
        assertEquals(listOf<Pair<String?, String?>>(null to "1/2", null to "-1/2"), spanners(fragment(1, end = 1)), "ends with the fragment")
        assertTrue(spanners(fragment(1, "4")).isEmpty())
        fun levels(f: FragmentConfig) = measures(Fragment.cut(score, f).score).map { m ->
            m.children("voice").flatMap { it.children("Dynamic") }.map { it.childText("subtype") }
        }
        assertEquals(listOf(listOf("mf"), listOf("mf")), levels(fragment(1, "4")), "halfway the crescendo")
        val after = measures(Fragment.cut(score, fragment(2)).score).single()
        assertEquals("mf", after.getElementsByTagName("subtype").item(0).textContent, "a level above mp, where a score starts")
    }

    @Test
    fun `repeats and jumps stay when they are inside`() {
        val jump = "<Jump><text>D.C.</text><jumpTo>start</jumpTo><playUntil>end</playUntil></Jump>"
        fun m(inMeasure: String, pitch: Int) = "<Measure>$inMeasure<voice>${if (pitch == 10) sig else ""}${quarters(pitch)}</voice></Measure>"
        val score = score(m("", 10), m("<startRepeat/>", 20), m("<endRepeat>2</endRepeat>", 30), m(jump, 40))
        fun count(cut: Cut, tag: String) = measures(cut.score).sumOf { it.children(tag).size }
        val inside = Fragment.cut(score, fragment(2, end = 3))
        assertEquals(listOf(1, 1), listOf(count(inside, "startRepeat"), count(inside, "endRepeat")))
        assertTrue(inside.warnings.isEmpty())
        for (f in listOf(fragment(3), fragment(2, "2"), fragment(1, end = 2), fragment(1, end = 3, endBefore = "4"))) {
            val partly = Fragment.cut(score, f)
            assertEquals(listOf(0, 0, 0), listOf(count(partly, "startRepeat"), count(partly, "endRepeat"), count(partly, "Jump")), f.describe())
            assertTrue(partly.warnings.isNotEmpty())
        }
        assertEquals(1, count(Fragment.cut(score, fragment(1)), "Jump"))
    }

    @Test
    fun `measures have the numbers MuseScore shows`() {
        val pickup = "<Measure len=\"1/4\"><irregular>1</irregular><voice>$sig${note("quarter", 1)}</voice></Measure>"
        val numbered = score(pickup, quarters(10), "<Measure><noOffset>5</noOffset><voice>${quarters(20)}</voice></Measure>", quarters(30))
        fun numbers(s: Score) = Fragment.measureNumbers(parseXml(s.scoreXml).scoreElement(), 1920)
        assertEquals(listOf(1, 1, 7, 8), numbers(numbered))
        assertEquals(4, measures(Fragment.cut(numbered, fragment(1)).score).size, "with the pickup")
        assertEquals(listOf("1:quarter"), measures(Fragment.cut(numbered, fragment(1, "4")).score).first().content())
        assertEquals(listOf(7, 8), numbers(Fragment.cut(numbered, fragment(7, "3")).score), "kept in the fragment")

        val restarted = score("<Measure><LayoutBreak><subtype>section</subtype></LayoutBreak><voice>$sig${quarters(10)}</voice></Measure>", quarters(20), quarters(30))
        assertEquals(listOf(1, 1, 2), numbers(restarted))
        assertEquals(1, measures(Fragment.cut(restarted, fragment(2)).score).size)
    }

    @Test
    fun `a number that comes back is refused`() {
        val end = "<LayoutBreak><subtype>section</subtype></LayoutBreak>"
        val score = score("$sig${quarters(10)}", "<Measure>$end<voice>${quarters(20)}</voice></Measure>", quarters(30), quarters(40))
        assertFailsWith<RepetitorException> { Fragment.cut(score, fragment(2)) }
    }

    @Test
    fun `a fragment has the settings of the score, with its own over them`() {
        val file = dir.resolve("x.yml")
        Files.writeString(file, """
            voices: [Soprano, Piano]
            sections: {all: {size: 1, voices: [Soprano, Piano]}}
            part: {leadInMeasures: 2, beat: yes}
            wholeScore: no
            fragments:
              - name: "A/B"
                startMeasure: 2
                startBeat: 4
                speeds: [75%]
                tutti: {speeds: [100%], leadOutMeasures: 1}
        """.trimIndent())
        val config = Config.DEFAULTS.overriddenBy(Config.load(file))
        val fragment = config.checkedFragments().single()
        val own = config.forFragment(fragment)
        assertEquals(Lead(2, 0), own.partLead)
        assertTrue(own.beatInParts)
        val variants = PracticePlanner(own).plan(plain, fragment = fragment)
        assertEquals(listOf("A_B-S1_75pc", "A_B-P_75pc", "A_B-TUTTI"), variants.map { it.fileLabel })
        assertEquals(listOf("", "", "3/4", "1/4", "", ""), measures(variants.first().score!!).map { it.getAttribute("len") })

        val faster = fragment.overriddenBy(Config(part = PartFileConfig(speeds = listOf(Speed.parse("50%")))))
        assertEquals(listOf("50%"), config.forFragment(faster).partSpeeds.map { "$it" })
        assertEquals(listOf("100%"), config.forFragment(faster).tuttiSpeeds.map { "$it" })
        assertNull(faster.part!!.mix)

        val used = RenderRecord.settingsUsed(config.copy(fragments = listOf(faster)), plain)
        val copy = dir.resolve("copy.yml")
        Files.writeString(copy, RenderRecord.text(plain.path, used, RenderRecord.Header(java.time.OffsetDateTime.now(), "x", "x", dir, dir, emptyList())))
        assertEquals(used, Config.load(copy))
    }

    @Test
    fun `a fragment can be for some of the files`() {
        val file = dir.resolve("x.yml")
        Files.writeString(file, """
            voices: [Soprano, Piano]
            sections: {all: {size: 1, voices: [Soprano, Piano]}}
            fragments:
              - {name: voice, startMeasure: 2, onlyFor: [s1]}
              - {name: both, startMeasure: 2, onlyFor: [Piano, tutti]}
              - {name: tutti, startMeasure: 2, onlyFor: [TUTTI]}
              - {name: all, startMeasure: 2}
              - {name: wrong, startMeasure: 2, onlyFor: [S9]}
        """.trimIndent())
        val config = Config.DEFAULTS.overriddenBy(Config.load(file))
        val planner = PracticePlanner(config)
        val fragments = config.checkedFragments()
        fun files(only: List<String> = emptyList(), parts: Boolean = true, tutti: Boolean = only.isEmpty()) = fragments.dropLast(1).map { f ->
            planner.select(plain, f, PracticePlanner.Selection(only, parts, tutti))
                ?.let { s -> planner.plan(plain, s.only, s.parts, s.tutti, f).map { it.label } }
        }
        assertEquals(listOf(listOf("S1"), listOf("P", "TUTTI"), listOf("TUTTI"), listOf("S1", "P", "TUTTI")), files())
        assertEquals(listOf(listOf("S1"), null, null, listOf("S1")), files(only = listOf("Soprano")))
        assertEquals(listOf(listOf("S1"), listOf("P"), null, listOf("S1", "P")), files(tutti = false), "--parts-only")
        assertEquals(listOf(null, listOf("TUTTI"), listOf("TUTTI"), listOf("TUTTI")), files(parts = false), "--tutti-only")
        assertFailsWith<RepetitorException> { files(only = listOf("S9")) }
        assertFailsWith<RepetitorException> { planner.select(plain, fragments.last(), PracticePlanner.Selection(emptyList(), true, true)) }

        val faster = fragments.first().overriddenBy(Config(part = PartFileConfig(speeds = listOf(Speed.parse("50%")))))
        assertEquals(listOf("s1"), faster.onlyFor, "kept in the settings used")
    }

    @Test
    fun `fragments need a name of their own`() {
        fun check(vararg f: FragmentConfig) = Config(fragments = f.toList()).checkedFragments()
        assertEquals(2, check(FragmentConfig("a"), FragmentConfig("b")).size)
        assertFailsWith<RepetitorException> { check(FragmentConfig()) }
        assertFailsWith<RepetitorException> { check(FragmentConfig("a/b"), FragmentConfig("A:B")) }
        assertFailsWith<RepetitorException> { check(fragment(startBeat = "2")) }
        assertFailsWith<RepetitorException> { check(fragment(1, "0")) }
        assertFailsWith<RepetitorException> { check(FragmentConfig("a", onlyFor = emptyList())) }
    }
}
