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
import io.kotest.inspectors.forAll
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import org.w3c.dom.Element
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.DynamicsSettings
import repetitor.core.config.FragmentConfig
import repetitor.core.config.FragmentOverride
import repetitor.core.config.Lead
import repetitor.core.config.OthersDynamics
import repetitor.core.config.PLAIN_DEFAULTS
import repetitor.core.config.PartFileConfig
import repetitor.core.config.SectionConfig
import repetitor.core.config.Speed
import repetitor.core.config.TogetherConfig
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.planning.Variant
import repetitor.core.render.RenderRecord
import repetitor.core.score.Frac
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.ScoreXml
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.scoreElement
import repetitor.core.score.testScore
import repetitor.core.score.toBytes

class FragmentTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val template = Score.open(scoreWithMeasures(dir))

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private val sig = "<TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>"
    private fun note(type: String, pitch: Int, inNote: String = "", inChord: String = "") =
        "<Chord>$inChord<durationType>$type</durationType><Note>$inNote<pitch>$pitch</pitch></Note></Chord>"

    private fun tie(side: String, location: String) = """<Spanner type="Tie"><$side><location>$location</location></$side></Spanner>"""
    private fun quarters(pitch: Int) = (0..3).joinToString("") { note("quarter", pitch + it) }
    private val emptyMeasure = "<Measure><voice><Rest><durationType>measure</durationType><duration>4/4</duration></Rest></voice></Measure>"

    /** A score in 4/4 with these measures in the first staff; "x" for the number of the measure times 10 as pitches. */
    private fun score(vararg measures: String): Score {
        val xml = template.scoreXml.toBytes().toString(Charsets.UTF_8)
        val staff = measures.joinToString("") { if (it.startsWith("<Measure")) it else "<Measure><voice>$it</voice></Measure>" }
        return template.with(
            ScoreXml(
                (xml.substringBefore("""<Staff id="1">""") + """<Staff id="1">$staff</Staff>""" +
                        """<Staff id="2">${emptyMeasure.repeat(measures.size)}</Staff></Score></museScore>""").toByteArray()
            )
        )
    }

    private fun fragment(start: Int? = null, startBeat: String? = null, end: Int? = null, endBefore: String? = null, held: String? = null) =
        FragmentConfig("F", start, startBeat?.toBigDecimal(), end, endBefore?.toBigDecimal(), held)

    private fun measures(score: Score, staff: Int = 0) =
        score.scoreXml.scoreElement().children("Staff")[staff].children("Measure")

    /** "60:quarter" for a note, "-:quarter" for a rest, with "." for a dot. */
    private fun Element.content(): List<String> =
        children("voice").flatMap { it.children() }.filter { it.tagName == "Chord" || it.tagName == "Rest" }.map { c ->
            (c.children("Note").joinToString("+") { it.childText("pitch")!! }.ifEmpty { "-" }) + ":" + c.childText("durationType") + (if (c.childText(
                    "dots"
                ) == "1"
            ) "." else "")
        }

    private val plain = score(sig + quarters(10), quarters(20), quarters(30), quarters(40))

    @Test
    fun `a song ends before the pickup of the next, which starts with it`() {
        val first = Fragment.cut(plain, fragment(end = 2, endBefore = "4"))
        measures(first.score).map { it.getAttribute("len") } shouldBe listOf("", "3/4")
        measures(first.score).last().content() shouldBe listOf("20:quarter", "21:quarter", "22:quarter")
        first.end shouldBe Frac.of(3, 4)

        val second = Fragment.cut(plain, fragment(start = 2, startBeat = "4"))
        for (staff in 0..1) measures(second.score, staff).map { it.getAttribute("len") } shouldBe listOf("1/4", "", "")
        measures(second.score).first().content() shouldBe listOf("23:quarter")
        measures(second.score, 1).first().content() shouldBe listOf("-:measure")
        second.start shouldBe Frac.of(3, 4)
        measures(second.score).first().getElementsByTagName("sigN").item(0).textContent shouldBe "4"
        first.warnings.shouldBeEmpty()
        second.warnings.shouldBeEmpty()
    }

    @Test
    fun `a fragment can be in one measure`() {
        val cut = Fragment.cut(plain, fragment(2, "2", 2, "4"))
        measures(cut.score).single().content() shouldBe listOf("21:quarter", "22:quarter")
        shouldThrow<RepetitorException> { Fragment.cut(plain, fragment(2, "3", 2, "3")) }
        shouldThrow<RepetitorException> { Fragment.cut(plain, fragment(3, end = 2)) }
        shouldThrow<RepetitorException> { Fragment.cut(plain, fragment(2, "5")) }
        shouldThrow<RepetitorException> { Fragment.cut(plain, fragment(2, "2.3")) }
        shouldThrow<RepetitorException> { Fragment.cut(plain, fragment(9)) }
    }

    @Test
    fun `extra measures are filled up from the position in the measure`() {
        // 1 beat and then 3: together one measure in length, but not one measure.
        val cut = Fragment.cut(BeatTrack.addTo(plain), fragment(2, "4", 3, "4"))
        val led = LeadMeasures.addTo(cut.score, 1, 1, position = cut.start to cut.end)
        measures(led).map { it.getAttribute("len") } shouldBe listOf("", "3/4", "1/4", "3/4", "1/4", "")
        val ticks = measures(led, 2).map { m -> m.content().map { it.substringBefore(":") } }
        ticks shouldBe listOf(
            listOf("76", "77", "77", "77"), listOf("76", "77", "77"), listOf("77"), listOf("76", "77", "77"), listOf("77"),
            listOf("76", "77", "77", "77")
        )
    }

    @Test
    fun `a note held at the start is left out or struck again`() {
        val half = score(sig + note("half", 60) + note("half", 61), quarters(20))
        measures(Fragment.cut(half, fragment(1, "2")).score).first().content() shouldBe listOf("-:quarter", "61:half")
        measures(Fragment.cut(half, fragment(1, "2", held = "play")).score).first().content() shouldBe listOf("60:quarter", "61:half")
        withClue("cut off at the end") {
            measures(Fragment.cut(half, fragment(1, end = 1, endBefore = "2")).score).first().content() shouldBe listOf("60:quarter")
        }
        shouldThrow<RepetitorException> { Fragment.cut(half, fragment(held = "maybe")) }
    }

    @Test
    fun `tied notes from before the start are one note`() {
        val tied = score(
            sig + note("whole", 60, tie("next", "<measures>1</measures>")),
            note("whole", 60, tie("prev", "<measures>-1</measures>") + tie("next", "<measures>1</measures>")),
            note("half", 60, tie("prev", "<measures>-1</measures>")) + note("half", 60),
        )
        measures(Fragment.cut(tied, fragment(2)).score).map { it.content() } shouldBe listOf(listOf("-:whole"), listOf("-:half", "60:half"))
        val play = measures(Fragment.cut(tied, fragment(2, "2", held = "play")).score)
        play.map { it.content() } shouldBe listOf(listOf("60:half."), listOf("60:half", "60:half"))
        fun ties(e: Element) = e.getElementsByTagName("Spanner").let { l -> (0 until l.length).map { l.item(it) as Element } }
        val (out, back) = ties(play[0]).single() to ties(play[1]).single()
        out.getElementsByTagName("measures").item(0).textContent shouldBe "1"
        out.getElementsByTagName("fractions").length shouldBe 0
        back.getElementsByTagName("measures").item(0).textContent shouldBe "-1"
        withClue("nothing to tie to") { ties(measures(Fragment.cut(tied, fragment(1, end = 1)).score).single()).shouldBeEmpty() }
    }

    @Test
    fun `a length that is no single note becomes tied notes`() {
        val whole = score(sig + note("whole", 60), quarters(20))
        val measure = measures(Fragment.cut(whole, fragment(1, "2.5", held = "play")).score).first()
        measure.getAttribute("len") shouldBe "5/8"
        measure.content() shouldBe listOf("60:half", "60:eighth")
        measure.getElementsByTagName("fractions").let { l -> (0 until l.length).map { l.item(it).textContent } } shouldBe listOf("1/2", "-1/2")
    }

    @Test
    fun `a tuplet is kept whole`() {
        val tuplet = "<Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes></Tuplet>" +
                (0..2).joinToString("") { note("eighth", 50 + it) } + "<endTuplet/>"
        val score = score(sig + note("quarter", 60) + tuplet + note("half", 61))
        fun tags(f: FragmentConfig) = measures(Fragment.cut(score, f).score).single().children("voice").single().children().map { it.tagName }
        tags(fragment(1, "2", 1, "3")) shouldBe listOf("TimeSig", "Tuplet", "Chord", "Chord", "Chord", "endTuplet")
        tags(fragment(1, "3")) shouldBe listOf("TimeSig", "Chord")
        tags(fragment(1, end = 1, endBefore = "2")) shouldBe listOf("TimeSig", "Chord")
        shouldThrow<RepetitorException> { Fragment.cut(score, fragment(1, "2.5")) }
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
        texts(second[0], "tempo") shouldBe listOf("2.5")
        texts(second[0], "subtype") shouldBe listOf("p")
        withClue("the first tempo is not in the fragment") { texts(second[1], "tempo") shouldBe listOf("1.5") }
        val third = measures(Fragment.cut(score, fragment(3)).score).single()
        withClue("only its own") { texts(third, "subtype") shouldBe listOf("f") }
        texts(third, "tempo") shouldBe listOf("1.5")
    }

    private fun hairpin(side: String, location: String) =
        """<Spanner type="HairPin">${if (side == "next") "<HairPin><subtype>0</subtype></HairPin>" else ""}<$side><location>$location</location></$side></Spanner>"""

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
        spanners(fragment(1, "2")) shouldBe listOf("1" to "-1/4", "-1" to "1/4")
        withClue("ends with the fragment") {
            spanners(fragment(1, end = 1)) shouldBe listOf<Pair<String?, String?>>(null to "1/2", null to "-1/2")
        }
        spanners(fragment(1, "4")).shouldBeEmpty()
        fun levels(f: FragmentConfig) = measures(Fragment.cut(score, f).score).map { m ->
            m.children("voice").flatMap { it.children("Dynamic") }.map { it.childText("subtype") }
        }
        withClue("halfway the crescendo") { levels(fragment(1, "4")) shouldBe listOf(listOf("mf"), listOf("mf")) }
        val after = measures(Fragment.cut(score, fragment(2)).score).single()
        withClue("a level above mp, where a score starts") { after.getElementsByTagName("subtype").item(0).textContent shouldBe "mf" }
    }

    @Test
    fun `repeats and jumps stay when they are inside`() {
        val jump = "<Jump><text>D.C.</text><jumpTo>start</jumpTo><playUntil>end</playUntil></Jump>"
        fun m(inMeasure: String, pitch: Int) = "<Measure>$inMeasure<voice>${if (pitch == 10) sig else ""}${quarters(pitch)}</voice></Measure>"
        val score = score(m("", 10), m("<startRepeat/>", 20), m("<endRepeat>2</endRepeat>", 30), m(jump, 40))
        fun count(cut: Cut, tag: String) = measures(cut.score).sumOf { it.children(tag).size }
        val inside = Fragment.cut(score, fragment(2, end = 3))
        listOf(count(inside, "startRepeat"), count(inside, "endRepeat")) shouldBe listOf(1, 1)
        inside.warnings.shouldBeEmpty()
        for (f in listOf(fragment(3), fragment(2, "2"), fragment(1, end = 2), fragment(1, end = 3, endBefore = "4"))) {
            val partly = Fragment.cut(score, f)
            withClue(f.describe()) {
                listOf(count(partly, "startRepeat"), count(partly, "endRepeat"), count(partly, "Jump")) shouldBe listOf(0, 0, 0)
            }
            partly.warnings.shouldNotBeEmpty()
        }
        count(Fragment.cut(score, fragment(1)), "Jump") shouldBe 1
    }

    @Test
    fun `measures have the numbers MuseScore shows`() {
        val pickup = """<Measure len="1/4"><irregular>1</irregular><voice>$sig${note("quarter", 1)}</voice></Measure>"""
        val numbered = score(pickup, quarters(10), "<Measure><noOffset>5</noOffset><voice>${quarters(20)}</voice></Measure>", quarters(30))
        fun numbers(s: Score) = measureNumbers(s.scoreXml.scoreElement(), 1920)
        numbers(numbered) shouldBe listOf(1, 1, 7, 8)
        withClue("with the pickup") { measures(Fragment.cut(numbered, fragment(1)).score).size shouldBe 4 }
        measures(Fragment.cut(numbered, fragment(1, "4")).score).first().content() shouldBe listOf("1:quarter")
        withClue("kept in the fragment") { numbers(Fragment.cut(numbered, fragment(7, "3")).score) shouldBe listOf(7, 8) }

        val restarted = score(
            "<Measure><LayoutBreak><subtype>section</subtype></LayoutBreak><voice>$sig${quarters(10)}</voice></Measure>",
            quarters(20),
            quarters(30)
        )
        numbers(restarted) shouldBe listOf(1, 1, 2)
        measures(Fragment.cut(restarted, fragment(2)).score).size shouldBe 1
    }

    @Test
    fun `a number that comes back is refused`() {
        val end = "<LayoutBreak><subtype>section</subtype></LayoutBreak>"
        val score = score("$sig${quarters(10)}", "<Measure>$end<voice>${quarters(20)}</voice></Measure>", quarters(30), quarters(40))
        shouldThrow<RepetitorException> { Fragment.cut(score, fragment(2)) }
    }

    @Test
    fun `a fragment has the settings of the score, with its own over them`() {
        val file = dir.resolve("x.yml")
        Files.writeString(
            file, """
            voices: [Soprano, Piano]
            labels: {Piano: P}
            sections: {all: {size: 1, voices: [Soprano, Piano]}}
            part: {leadInMeasures: 2, beat: yes}
            wholeScore: no
            fragments:
              - name: "A/B"
                startMeasure: 2
                startBeat: 4
                speeds: [75%]
                tutti: {speeds: [100%], leadOutMeasures: 1}
        """.trimIndent()
        )
        val config = PLAIN_DEFAULTS.overriddenBy(ConfigFiles.load(file))
        val fragment = config.checkedFragments().single()
        val own = config.forFragment(fragment)
        own.partLead shouldBe Lead(2, 0)
        own.beatInParts.shouldBeTrue()
        val variants = PracticeFilePlanner(own).plan(plain, fragment = fragment)
        variants.map { it.fileLabel } shouldBe listOf("A_B-S1_75pc", "A_B-P_75pc", "A_B-TUTTI")
        measures(variants.first().score!!).map { it.getAttribute("len") } shouldBe listOf("", "", "3/4", "1/4", "", "")

        val faster = fragment.overriddenBy(Config(part = PartFileConfig(speeds = listOf(Speed.parse("50%")))))
        config.forFragment(faster).partSpeeds.map { "$it" } shouldBe listOf("50%")
        config.forFragment(faster).tuttiSpeeds.map { "$it" } shouldBe listOf("100%")
        faster.part!!.mix.shouldBeNull()

        val used = RenderRecord.settingsUsed(config.copy(fragments = listOf(faster)), plain)
        val copy = dir.resolve("copy.yml")
        Files.writeString(
            copy,
            RenderRecord.text(plain.path, used, RenderRecord.Header(java.time.OffsetDateTime.now(), "x", "x", dir, dir, emptyList()))
        )
        ConfigFiles.load(copy) shouldBe used
    }

    @Test
    fun `a fragment can be for some of the files`() {
        val file = dir.resolve("x.yml")
        Files.writeString(
            file, """
            voices: [Soprano, Piano]
            labels: {Piano: P}
            sections: {all: {size: 1, voices: [Soprano, Piano]}}
            fragments:
              - {name: voice, startMeasure: 2, onlyFor: [s1]}
              - {name: both, startMeasure: 2, onlyFor: [Piano, tutti]}
              - {name: tutti, startMeasure: 2, onlyFor: [TUTTI]}
              - {name: all, startMeasure: 2}
              - {name: wrong, startMeasure: 2, onlyFor: [S9]}
        """.trimIndent()
        )
        val config = PLAIN_DEFAULTS.overriddenBy(ConfigFiles.load(file))
        val planner = PracticeFilePlanner(config)
        val fragments = config.checkedFragments()
        fun files(only: List<String> = emptyList(), parts: Boolean = true, tutti: Boolean = only.isEmpty()) = fragments.dropLast(1).map { f ->
            planner.select(plain, f, PracticeFilePlanner.Selection(only, parts, tutti))
                ?.let { s -> planner.plan(plain, s.only, s.parts, s.tutti, f).map { it.label } }
        }
        files() shouldBe listOf(listOf("S1"), listOf("P", "TUTTI"), listOf("TUTTI"), listOf("S1", "P", "TUTTI"))
        files(only = listOf("Soprano")) shouldBe listOf(listOf("S1"), null, null, listOf("S1"))
        withClue("--parts-only") { files(tutti = false) shouldBe listOf(listOf("S1"), listOf("P"), null, listOf("S1", "P")) }
        withClue("--tutti-only") { files(parts = false) shouldBe listOf(null, listOf("TUTTI"), listOf("TUTTI"), listOf("TUTTI")) }
        shouldThrow<RepetitorException> { files(only = listOf("S9")) }
        shouldThrow<RepetitorException> { planner.select(plain, fragments.last(), PracticeFilePlanner.Selection(emptyList(), true, true)) }

        val faster = fragments.first().overriddenBy(Config(part = PartFileConfig(speeds = listOf(Speed.parse("50%")))))
        withClue("kept in the settings used") { faster.onlyFor shouldBe listOf("s1") }
    }

    @Test
    fun `fragments need a name of their own`() {
        fun check(vararg f: FragmentConfig) = Config(fragments = f.toList()).checkedFragments()
        check(FragmentConfig("a"), FragmentConfig("b")).size shouldBe 2
        shouldThrow<RepetitorException> { check(FragmentConfig()) }
        shouldThrow<RepetitorException> { check(FragmentConfig("a/b"), FragmentConfig("A:B")) }
        shouldThrow<RepetitorException> { check(fragment(startBeat = "2")) }
        shouldThrow<RepetitorException> { check(fragment(1, "0")) }
        shouldThrow<RepetitorException> { check(FragmentConfig("a", onlyFor = emptyList())) }
    }

    /** [plain], or another score, with these measures in the second staff, the piano, too. */
    private fun withPiano(score: Score, vararg measures: String): Score {
        val xml = score.scoreXml.toBytes().toString(Charsets.UTF_8)
        return score.with(
            ScoreXml(
                (xml.substringBefore("""<Staff id="2">""") + """<Staff id="2">""" +
                        measures.joinToString("") { "<Measure><voice>$it</voice></Measure>" } + "</Staff></Score></museScore>").toByteArray()))
    }

    private fun override(
        start: Int? = null,
        startBeat: String? = null,
        end: Int? = null,
        endBefore: String? = null,
        held: String? = null,
        skip: Boolean? = null
    ) =
        FragmentOverride(listOf("Piano"), start, startBeat?.toBigDecimal(), end, endBefore?.toBigDecimal(), held, skip)

    /** The notes of the second staff, the piano, for which [override] is. */
    private fun piano(score: Score, fragment: FragmentConfig, override: FragmentOverride): List<List<String>> =
        measures(Fragment.cut(score, fragment, mapOf("2" to override)).score, 1).map { it.content() }

    @Test
    fun `a voice that ends later makes the fragment longer, with rests for the others`() {
        val both = withPiano(plain, quarters(50), quarters(60), quarters(70), quarters(80))
        val cut = Fragment.cut(both, fragment(1, end = 2, endBefore = "4"), mapOf("2" to override(end = 3, endBefore = "3")))
        measures(cut.score).map { it.getAttribute("len") } shouldBe listOf("", "", "1/2")
        cut.end shouldBe Frac.of(1, 2)
        measures(cut.score).drop(1).map { it.content() } shouldBe
                listOf(listOf("20:quarter", "21:quarter", "22:quarter", "-:quarter"), listOf("-:quarter", "-:quarter"))
        measures(cut.score, 1).drop(1).map { it.content() } shouldBe
                listOf(listOf("60:quarter", "61:quarter", "62:quarter", "63:quarter"), listOf("70:quarter", "71:quarter"))
        val whole = Fragment.cut(both, fragment(1, end = 2, endBefore = "4"), mapOf("2" to override(end = 3)))
        withClue("the beat of the fragment is not for another measure") {
            measures(whole.score).map { it.getAttribute("len") } shouldBe listOf("", "", "")
        }
    }

    @Test
    fun `a voice can start later or earlier than the others`() {
        val both = withPiano(plain, quarters(50), quarters(60), quarters(70), quarters(80))
        val later = piano(both, fragment(2, "4"), override(3, "3"))
        later.take(2) shouldBe listOf(listOf("-:quarter"), listOf("-:quarter", "-:quarter", "72:quarter", "73:quarter"))
        val earlier = Fragment.cut(both, fragment(3), mapOf("2" to override(2, "4")))
        earlier.start shouldBe Frac.of(3, 4)
        measures(earlier.score).take(2).map { it.content() } shouldBe
                listOf(listOf("-:quarter"), listOf("30:quarter", "31:quarter", "32:quarter", "33:quarter"))
        measures(earlier.score, 1).first().content() shouldBe listOf("63:quarter")
    }

    @Test
    fun `a note held at the start of a voice is left out or struck again`() {
        val held = withPiano(
            plain, quarters(50),
            note("whole", 60, tie("next", "<measures>1</measures>")),
            note("half", 60, tie("prev", "<measures>-1</measures>")) + note("half", 61), quarters(80)
        )
        piano(held, fragment(2, end = 3), override(2, "2")) shouldBe listOf(listOf("-:whole"), listOf("-:half", "61:half"))
        val cut = Fragment.cut(held, fragment(2, end = 3), mapOf("2" to override(2, "1.5", held = "play")))
        val own = measures(cut.score, 1)
        own.map { it.content() } shouldBe listOf(listOf("-:eighth", "60:half.", "60:eighth"), listOf("60:half", "61:half"))
        fun locations(e: Element) = e.getElementsByTagName("location").let { l -> (0 until l.length).map { l.item(it) as Element } }
            .map { it.childText("measures") to it.childText("fractions") }
        locations(own[0]).sortedBy { it.first ?: "" } shouldBe listOf<Pair<String?, String?>>(null to "3/4", null to "-3/4", "1" to "-7/8")
        locations(own[1]) shouldBe listOf<Pair<String?, String?>>("-1" to "7/8")

        val end = measures(Fragment.cut(held, fragment(2, end = 3), mapOf("2" to override(end = 2, endBefore = "3"))).score, 1)
        end.map { it.content() } shouldBe listOf(listOf("60:half", "-:half"), listOf("-:half", "-:half"))
        withClue("nothing to tie to") { end.forAll { it.getElementsByTagName("Spanner").length shouldBe 0 } }
    }

    @Test
    fun `a silent tuplet does not matter to the other voices`() {
        val tuplet = "<Tuplet><normalNotes>2</normalNotes><actualNotes>3</actualNotes></Tuplet>" +
                note("quarter", 50) + "<Dynamic><subtype>f</subtype></Dynamic>" + note("quarter", 51) + note("quarter", 52) + "<endTuplet/>"
        val both = withPiano(plain, quarters(50), tuplet + note("half", 61), quarters(70), quarters(80))
        shouldThrow<RepetitorException> { piano(both, fragment(2, "2"), override()) }
        shouldThrow<RepetitorException> { piano(both, fragment(2), override(2, "2")) }
        val cut = Fragment.cut(both, fragment(2, "2"), mapOf("2" to override(2, "3")))
        val first = measures(cut.score, 1).first()
        first.content() shouldBe listOf("-:quarter", "61:half")
        first.getElementsByTagName("Tuplet").length shouldBe 0
        val later = measures(Fragment.cut(both, fragment(1), mapOf("2" to override(3))).score, 1)
        later[1].content() shouldBe listOf("-:half", "-:half")
        withClue("still holds where the voice starts") { later[1].getElementsByTagName("subtype").item(0).textContent shouldBe "f" }
        listOf(0, 1).map { later[1].getElementsByTagName("fractions").item(it).textContent }.sortedDescending() shouldBe listOf("1/3", "-1/3")
    }

    @Test
    fun `a skipped voice is silent and does not make the fragment longer`() {
        val both = withPiano(plain, quarters(50), "<Harmony><root>14</root></Harmony>" + quarters(60), quarters(70), quarters(80))
        val cut = Fragment.cut(both, fragment(2, end = 3), mapOf("2" to override(1, skip = true)))
        val own = measures(cut.score, 1)
        own.map { it.content() } shouldBe listOf(List(4) { "-:quarter" }, List(4) { "-:quarter" })
        withClue("chord symbols sound too") { own.sumOf { it.getElementsByTagName("Harmony").length } shouldBe 0 }
        measures(cut.score).first().content() shouldBe listOf("20:quarter", "21:quarter", "22:quarter", "23:quarter")
        shouldThrow<RepetitorException> { Fragment.cut(both, fragment(2), mapOf("1" to override(skip = true), "2" to override(skip = true))) }
    }

    @Test
    fun `overrides are for labels, parts and sections`() {
        val file = dir.resolve("x.yml")
        Files.writeString(
            file, """
            voices: [Soprano, Piano]
            labels: {Piano: low}
            sections: {high: {size: 1, voices: [Soprano]}, deep: {size: 1, voices: [Piano]}, soprano: {size: 1, voices: [Flute]}}
            part: {piano: yes, beat: yes}
            fragments:
              - name: F
                startMeasure: 2
                overrides:
                  - {voices: [DEEP], startMeasure: 3, startBeat: 2}
                  - {voices: [soprano], skip: yes}
        """.trimIndent()
        )
        val config = PLAIN_DEFAULTS.overriddenBy(ConfigFiles.load(file))
        val planner = PracticeFilePlanner(config)
        val fragment = config.checkedFragments().single()
        fragment.describe() shouldBe "measure 2 to the end; DEEP: measure 3 beat 2 to the end; soprano: skipped"

        val prepared = planner.prepare(plain)
        val found = planner.overrides(prepared, fragment)
        for (part in prepared.parts) {
            val voice = PlayAlongPianoTrack.voiceOf(part) ?: part.name
            withClue(part.name) {
                found[part.id]?.let { it.skip == true } shouldBe (when {
                    part.isGeneratedBeat -> null; voice == "Soprano" -> true; else -> false
                })
            }
        }
        val all = PracticeFilePlanner.Selection(emptyList(), parts = true, tutti = true)
        planner.select(plain, fragment, all) shouldBe PracticeFilePlanner.Selection(listOf("low"), parts = true, tutti = true)
        planner.select(plain, fragment, PracticeFilePlanner.Selection(listOf("S1"), parts = true, tutti = false)).shouldBeNull()
        val variant = planner.plan(prepared, listOf("low"), fragment = fragment).single()
        withClue("from measure 3") { measures(variant.score!!).map { it.getAttribute("len") } shouldBe listOf("3/4", "") }
        withClue("the beats go on") {
            measures(variant.score!!, 4).first().content().map { it.substringBefore(":") } shouldBe listOf("77", "77", "77")
        }

        fun check(vararg o: FragmentOverride) = planner.overrides(plain, FragmentConfig("F", overrides = o.toList()))
        check(FragmentOverride(listOf("low", "Piano", "deep"))).keys shouldBe setOf("2")
        shouldThrow<RepetitorException> { check(FragmentOverride(listOf("tenors"))) }
        shouldThrow<RepetitorException> { check(FragmentOverride(listOf("low")), FragmentOverride(listOf("deep"))) }
        shouldThrow<RepetitorException> { check(FragmentOverride(listOf("low", "high"), skip = true)) }

        val used = RenderRecord.settingsUsed(config, plain)
        val copy = dir.resolve("copy.yml")
        Files.writeString(
            copy,
            RenderRecord.text(plain.path, used, RenderRecord.Header(java.time.OffsetDateTime.now(), "x", "x", dir, dir, emptyList()))
        )
        ConfigFiles.load(copy) shouldBe used
    }

    @Test
    fun `overrides are checked`() {
        fun check(o: FragmentOverride) = Config(fragments = listOf(fragment(1, "2", 3, "2").copy(overrides = listOf(o)))).checkedFragments()
        check(override(2, "2"))
        shouldThrow<RepetitorException> { check(FragmentOverride(startMeasure = 2)) }
        shouldThrow<RepetitorException> { check(override(startBeat = "2")) }
        shouldThrow<RepetitorException> { check(override(endBefore = "2")) }
        shouldThrow<RepetitorException> { check(override(1, "0")) }
        shouldThrow<RepetitorException> { check(override(held = "maybe")) }
    }

    /** Two measures in 4/4 for five voices; the pitches of the first staff start at 10 and 20, of the second at 30 and 40, ... */
    private val choir by lazy {
        val names = listOf("Soprano", "Mezzo-soprano", "Alto", "Baritone", "Bass")
        val score = Score.open(testScore(dir, "Choir.mscz", names.map { it to "voice.${it.lowercase()}" }))
        val staves = names.indices.joinToString("") { i ->
            val measures = listOf(sig + quarters(20 * i + 10), quarters(20 * i + 20))
            """<Staff id="${i + 1}">${measures.joinToString("") { "<Measure><voice>$it</voice></Measure>" }}</Staff>"""
        }
        val xml = score.scoreXml.toBytes().toString(Charsets.UTF_8)
        score.with(ScoreXml(xml.replace("<Score>", "<Score><Division>480</Division>").replace("</Score>", "$staves</Score>").toByteArray()))
    }

    private fun choirConfig(vararg overrides: FragmentOverride, onlyFor: List<String>? = null) = PLAIN_DEFAULTS.copy(
        sound = null,
        labels = mapOf("Soprano" to "S1", "Mezzo-soprano" to "S2", "Alto" to "A", "Baritone" to "Bar", "Bass" to "B"),
        sections = mapOf(
            "sopranos" to SectionConfig(1.0, listOf("Soprano", "Mezzo-soprano")),
            "altos" to SectionConfig(1.0, listOf("Alto")),
            "basses" to SectionConfig(1.0, listOf("Baritone", "Bass")),
        ),
        fragments = listOf(FragmentConfig("F", startMeasure = 2, onlyFor = onlyFor, overrides = overrides.toList())),
    )

    private fun together(vararg voices: String, label: String, notesFrom: List<String>? = null) =
        FragmentOverride(voices.toList(), togetherAs = TogetherConfig(label, notesFrom))

    private fun files(
        config: Config, only: List<String> = emptyList(), tutti: Boolean = only.isEmpty(),
        fragment: FragmentConfig? = config.checkedFragments().single(),
    ): List<Variant> {
        val planner = PracticeFilePlanner(config)
        val selection = planner.select(choir, fragment, PracticeFilePlanner.Selection(only, true, tutti)) ?: return emptyList()
        return planner.plan(planner.prepare(choir), selection.only, selection.parts, selection.tutti, fragment)
    }

    private fun Variant.gain(part: String) = mix.getValue(part).gainDb

    @Test
    fun `voices together get one file, with the notes of one of them`() {
        val config = choirConfig(together("S1", "S2", label = "S", notesFrom = listOf("S1")), FragmentOverride(listOf("Bar"), skip = true))
        config.checkedFragments().single().describe() shouldBe "measure 2 to the end; S1, S2: together as S, notes from S1; Bar: skipped"
        val variants = files(config)
        variants.map { it.fileLabel } shouldBe listOf("F-S", "F-A", "F-B", "F-TUTTI")
        val (sopranos, alto, _, tutti) = variants
        sopranos.voices.map { it.name } shouldBe listOf("Soprano")
        measures(sopranos.score!!, 0).single().content().first() shouldBe "20:quarter"
        withClue("the other one is silent") { measures(sopranos.score, 1).single().content() shouldBe List(4) { "-:quarter" } }

        sopranos.gain("1") shouldBe 0.0
        withClue("as loud as the whole section") {
            alto.gain("1") shouldBe (-16.0 plusOrMinus 0.001)
            tutti.gain("1") shouldBe (0.0 plusOrMinus 0.001)
        }
        withClue("a voice next to a skipped one keeps its level") { tutti.gain("5") shouldBe (-3.0103 plusOrMinus 0.001) }
    }

    @Test
    fun `voices together can all sound, each softer`() {
        val config = choirConfig(together("sopranos", label = "S")).overriddenBy(Config(part = PartFileConfig(piano = true)))
        val variants = files(config)
        variants.map { it.label } shouldBe listOf("S", "A", "Bar", "B", "TUTTI")
        val sopranos = variants.first()
        sopranos.voices.map { it.name } shouldBe listOf("Soprano", "Mezzo-soprano")
        for ((i, pitch) in listOf(0 to 20, 1 to 40)) measures(sopranos.score!!, i).single().content().first() shouldBe "$pitch:quarter"
        for (id in listOf("1", "2")) {
            sopranos.gain(id) shouldBe (-3.0103 plusOrMinus 0.001)
            variants.last().gain(id) shouldBe (-3.0103 plusOrMinus 0.001)
        }
        val prepared = PracticeFilePlanner(config).prepare(choir)
        val pianos = prepared.parts.filter { PlayAlongPianoTrack.voiceOf(it) != null && !sopranos.mix.getValue(it.id).mute }
        pianos.map { PlayAlongPianoTrack.voiceOf(it) } shouldBe listOf("Soprano", "Mezzo-soprano")
    }

    @Test
    fun `voices together from several sections have the level of both`() {
        val tutti = files(choirConfig(together("Alto", "Bar", label = "AB", notesFrom = listOf("Alto")))).last()
        tutti.gain("3") shouldBe (1.7609 plusOrMinus 0.001) // a whole section and half of one: 10 * log10(1.5)
    }

    @Test
    fun `a file of voices together is found by its label and by its voices`() {
        val config = choirConfig(together("S1", "S2", label = "S", notesFrom = listOf("S1")), together("Bar", "B", label = "B"))
        fun labels(vararg only: String) = files(config, only.toList()).map { it.label }
        for (name in listOf("s", "S1", "S2", "Mezzo-soprano")) withClue(name) { labels(name) shouldBe listOf("S") }
        labels("S1", "S2", "Bar") shouldBe listOf("S", "B")
        shouldThrow<RepetitorException> { labels("X") }
        withClue("the whole score has no such file") {
            files(config, listOf("S"), fragment = null).shouldBeEmpty()
            files(config, listOf("S", "A"), fragment = null).map { it.label } shouldBe listOf("A")
        }
        for (name in listOf("S", "S2")) {
            val limited = choirConfig(together("S1", "S2", label = "S"), onlyFor = listOf(name))
            withClue("onlyFor $name") { files(limited).map { it.label } shouldBe listOf("S") }
        }
    }

    @Test
    fun `the other voices are not louder than any of the voices together`() {
        val xml = choir.scoreXml.toBytes().toString(Charsets.UTF_8)
        fun mark(pitch: Int, level: String, to: String) =
            to.replaceFirst(note("quarter", pitch), "<Dynamic><subtype>$level</subtype></Dynamic>" + note("quarter", pitch))

        val marked = choir.with(ScoreXml(mark(10, "f", mark(30, "p", mark(50, "ff", xml))).toByteArray()))
        val focus = marked.parts.take(2)
        fun level(others: OthersDynamics): String {
            val changed = Dynamics.apply(marked, DynamicsSettings(others = others), focus) { Role.VOICE }
            withClue("the voices together keep theirs") {
                measures(changed, 0).first().getElementsByTagName("subtype").item(0).textContent shouldBe "f"
            }
            return measures(changed, 2).first().getElementsByTagName("subtype").item(0).textContent
        }
        level(OthersDynamics.CAP) shouldBe "p"
        level(OthersDynamics.FOLLOW) shouldBe "f"
    }

    @Test
    fun `voices together are checked`() {
        fun fails(text: String, vararg overrides: FragmentOverride) {
            withClue(text) { shouldThrow<RepetitorException> { files(choirConfig(*overrides)) }.message shouldContain text }
        }
        fails("notesFrom has Alto", together("S1", "S2", label = "S", notesFrom = listOf("A")))
        fails("notesFrom is empty", together("S1", "S2", label = "S", notesFrom = emptyList()))
        fails("no label", together("S1", "S2", label = " "))
        fails("the tutti file", together("S1", "S2", label = "tutti"))
        fails("either skip or togetherAs", together("S1", "S2", label = "S").copy(skip = true))
        fails("several files would get the label a", together("S1", "S2", label = "a"))
        fails("several overrides", together("S1", "S2", label = "X"), together("Bar", "B", label = "x"))
        fails("more than one", together("S1", "S2", label = "S"), FragmentOverride(listOf("S2"), skip = true))
        withClue("the label of a voice that is skipped, or of one of them, is free") {
            files(choirConfig(together("S1", "S2", label = "A"), FragmentOverride(listOf("A"), skip = true))).first().label shouldBe "A"
            files(choirConfig(together("S1", "S2", label = "S1"))).first().label shouldBe "S1"
        }
    }

    @Test
    fun `voices together are read from and kept in the settings`() {
        val file = dir.resolve("x.yml")
        Files.writeString(
            file, """
            fragments:
              - name: F
                startMeasure: 2
                overrides:
                  - voices: [Soprano, Mezzo-soprano]
                    togetherAs:
                      label: S
                      notesFrom: [Soprano]
        """.trimIndent()
        )
        val config = PLAIN_DEFAULTS.overriddenBy(ConfigFiles.load(file))
        config.fragments!!.single().overrides!!.single() shouldBe together("Soprano", "Mezzo-soprano", label = "S", notesFrom = listOf("Soprano"))
        val used = RenderRecord.settingsUsed(config.copy(sections = choirConfig().sections), choir)
        val copy = dir.resolve("copy.yml")
        val header = RenderRecord.Header(java.time.OffsetDateTime.now(), "x", "x", dir, dir, emptyList())
        Files.writeString(copy, RenderRecord.text(choir.path, used, header))
        ConfigFiles.load(copy) shouldBe used
    }
}
