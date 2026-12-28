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
import io.kotest.inspectors.forAll
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import org.w3c.dom.Element
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.DynamicsConfig
import repetitor.core.config.DynamicsSettings
import repetitor.core.config.HighNotes
import repetitor.core.config.HighNotesConfig
import repetitor.core.config.OthersDynamics
import repetitor.core.config.PartFileConfig
import repetitor.core.config.PianoDynamics
import repetitor.core.config.TuttiDynamicsConfig
import repetitor.core.config.TuttiFileConfig
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.score.Frac
import repetitor.core.score.Level
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.compactXml
import repetitor.core.score.scoreElement

class DynamicsTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun dyn(level: String) = "<Dynamic><subtype>$level</subtype><velocity>80</velocity></Dynamic>"
    private fun note(type: String, pitch: Int = 60) = "<Chord><durationType>$type</durationType><Note><pitch>$pitch</pitch></Note></Chord>"
    private fun measure(vararg content: String) = "<Measure><voice>${content.joinToString("")}</voice></Measure>"

    private fun hairpinStart(location: String) =
        """<Spanner type="HairPin"><HairPin><subtype>0</subtype></HairPin><next><location>$location</location></next></Spanner>"""

    private fun hairpinEnd(location: String) = """<Spanner type="HairPin"><prev><location>$location</location></prev></Spanner>"""

    /**
     * Two 4/4 measures. Soprano: p, a crescendo from beat 2 to beat 4 of measure 1, f in measure 2 on beat 3.
     * Alto: f, half notes, with a crescendo over measure 2. Piano (accompaniment): ff.
     *
     * @param sopranoPitch the pitch of all notes of the soprano
     * @param altoPitches the pitch of the notes of the alto in each measure
     * @param change changes the XML of the score
     */
    private fun score(sopranoPitch: Int = 60, altoPitches: List<Int> = listOf(60, 60, 60), change: (String) -> String = { it }): Score {
        val (alto1, alto2, alto3) = altoPitches
        val crescStart = hairpinStart("<fractions>1/2</fractions>")
        val crescEnd = hairpinEnd("<fractions>-1/2</fractions>")
        val soprano = measure(
            "<TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>", dyn("p"), note("quarter", sopranoPitch), crescStart,
            note("quarter", sopranoPitch), note("quarter", sopranoPitch), crescEnd, note("quarter", sopranoPitch)
        ) +
                measure(note("half", sopranoPitch), dyn("f"), note("half", sopranoPitch))
        val altoCresc = hairpinStart("<measures>1</measures>")
        val altoCrescEnd = hairpinEnd("<measures>-1</measures>")
        val alto = measure(dyn("f"), note("half", alto1), note("half", alto1)) + measure(altoCresc, note("half", alto2), note("half", alto2)) +
                measure(altoCrescEnd, dyn("ff"), note("whole", alto3))
        val piano = measure(dyn("ff"), note("whole")) + measure(note("whole")) + measure(note("whole"))
        val sopranoAll = soprano + measure(note("whole", sopranoPitch))

        val mscx = compactXml(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <museScore version="4.60">
              <Score>
                <Division>480</Division>
                <Part id="1">
                  <Staff/>
                  <trackName>Soprano</trackName>
                  <Instrument><instrumentId>voice.soprano</instrumentId></Instrument>
                </Part>
                <Part id="2">
                  <Staff/>
                  <trackName>Alto</trackName>
                  <Instrument><instrumentId>voice.alto</instrumentId></Instrument>
                </Part>
                <Part id="3">
                  <Staff/>
                  <trackName>Piano</trackName>
                  <Instrument><instrumentId>keyboard.piano</instrumentId></Instrument>
                </Part>
                <Staff id="1">$sopranoAll</Staff>
                <Staff id="2">$alto</Staff>
                <Staff id="3">$piano</Staff>
              </Score>
            </museScore>
        """
        )
        val tracks = (1..3).map { mapOf("partId" to "$it", "out" to mapOf("volumeDb" to 0.0)) }
        val path = dir.resolve("Dyn.mscz")
        ZipOutputStream(Files.newOutputStream(path)).use { zip ->
            fun add(n: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(n)); zip.write(data); zip.closeEntry()
            }
            add("Dyn.mscx", change(mscx).toByteArray())
            add("audiosettings.json", jacksonObjectMapper().writeValueAsBytes(mapOf("tracks" to tracks)))
        }
        return Score.open(path)
    }

    private val planner = PracticeFilePlanner(ConfigFiles.DEFAULTS)
    private fun soprano(score: Score) = score.parts.first { it.name == "Soprano" }

    /** (measure from 1, offset, subtype or "<" / ">|" for hairpin start / end) per staff, as the code reads it. */
    private fun marks(score: Score, staffIndex: Int): List<Triple<Int, String, String>> {
        val edit = ScoreEdit(score)
        val d = DynamicsEdit(edit)
        val staff = edit.scoreElement.children("Staff")[staffIndex]
        return d.events(staff).mapNotNull { e ->
            when {
                e.element.tagName == "Dynamic" -> e.element.childText("subtype")
                e.element.tagName == "Spanner" -> if (e.element.children("next").isNotEmpty()) "<" else ">|"
                else -> null
            }?.let { Triple(e.measure + 1, e.offset.toString(), it) }
        }
    }

    private fun staff(score: Score, index: Int): Element = score.scoreXml.scoreElement().children("Staff")[index]

    @Test
    fun `fractions`() {
        Frac.of(1, 4) + Frac.of(1, 8) shouldBe Frac.of(3, 8)
        Frac.parse("-2/32") shouldBe Frac.of(-1, 16)
        (Frac.of(1, 3) * Frac.of(3, 1)).toString() shouldBe "1/1"
        Frac.parse("1/0").shouldBeNull()
    }

    @Test
    fun `levels and settings`() {
        Level.after("fp") shouldBe Level.P
        Level.after("sfz").shouldBeNull()
        DynamicsSettings.parseRange("p-f") shouldBe Level.P..Level.F
        DynamicsSettings.parseRange("written").shouldBeNull()
        shouldThrow<RepetitorException> { DynamicsSettings.parseRange("f-p") }
        shouldThrow<RepetitorException> { DynamicsConfig(others = "louder").settings() }
        DynamicsConfig(others = "Cap").settings().changesScore.shouldBeTrue()
        DynamicsConfig().settings().changesScore.shouldBeFalse()
    }

    @Test
    fun `range moves markings of all parts to its edges`() {
        val score = score()
        val changed = Dynamics.apply(score, DynamicsSettings(range = Level.MP..Level.MF), listOf(soprano(score)), planner::role)
        marks(changed, 0).map { it.third }.filter { Level.of(it) != null } shouldBe listOf("mp", "mf")
        marks(changed, 1).map { it.third }.filter { Level.of(it) != null } shouldBe listOf("mf", "mf")
        marks(changed, 2).map { it.third } shouldBe listOf("mf")
        withClue("the ignored velocity is removed") { staff(changed, 1).getElementsByTagName("velocity").length shouldBe 0 }
    }

    @Test
    fun `the tutti file has its own range, and nothing of the part files`() {
        val score = score()
        val partOnly = ConfigFiles.DEFAULTS.overriddenBy(Config(part = PartFileConfig(dynamics = DynamicsConfig(range = "mp-mf", others = "follow"))))
        withClue("the tutti file is as written") { PracticeFilePlanner(partOnly).plan(score).single { it.voices.isEmpty() }.score.shouldBeNull() }

        val tutti = ConfigFiles.DEFAULTS.overriddenBy(Config(tutti = TuttiFileConfig(dynamics = TuttiDynamicsConfig(range = "mp-mf"))))
        val p = PracticeFilePlanner(tutti)
        val variants = p.plan(score)
        withClue("the part files are as written") { variants.filter { it.voices.isNotEmpty() }.forAll { it.score.shouldBeNull() } }
        val changed = variants.single { it.voices.isEmpty() }.score!!
        marks(changed, 1).map { it.third }.filter { Level.of(it) != null } shouldBe listOf("mf", "mf")
    }

    @Test
    fun `follow gives the other voices the markings and hairpins of the voice, also in the middle of a note`() {
        val score = score()
        val changed = Dynamics.apply(score, DynamicsSettings(others = OthersDynamics.FOLLOW), listOf(soprano(score)), planner::role)
        marks(changed, 1) shouldBe marks(score, 0).filter { it.first <= 2 }
        // The crescendo runs from beat 2 to beat 4 of measure 1: both ends fall in the middle of the alto's half notes.
        val voice = staff(changed, 1).children("Measure")[0].children("voice")[0]
        val tags = voice.children().map { it.tagName }
        tags shouldBe listOf("Dynamic", "Chord", "location", "Spanner", "location", "Chord", "location", "Spanner", "location")
        val back = voice.children()[2]
        back.childText("fractions") shouldBe "-1/4"
        back.childText("timeTick") shouldBe "1"
        voice.children()[4].childText("fractions") shouldBe "1/4"
        staff(changed, 1).getElementsByTagName("eid").length shouldBe 0
    }

    @Test
    fun `cap keeps the other voices at most as loud as the voice`() {
        val score = score()
        val changed = Dynamics.apply(score, DynamicsSettings(others = OthersDynamics.CAP), listOf(soprano(score)), planner::role)
        val levels = marks(changed, 1).filter { Level.of(it.third) != null }
        // Alto f against soprano p -> p; at the soprano's f in measure 2 the alto may be f again (its own level);
        // in measure 3 the alto's ff is capped at the soprano's f.
        levels shouldBe listOf(Triple(1, "0/1", "p"), Triple(2, "1/2", "f"), Triple(3, "0/1", "f"))
        // The alto's crescendo over measure 2 ends at ff, above the soprano's f: left out.
        marks(changed, 1).filter { it.third == "<" }.shouldBeEmpty()

        val oneLevel = Dynamics.apply(score, DynamicsSettings(others = OthersDynamics.CAP, capLevels = 1), listOf(soprano(score)), planner::role)
        marks(oneLevel, 1).first().third shouldBe "mp"
    }

    private fun levels(score: Score, staff: Int) = marks(score, staff).filter { Level.of(it.third) != null }
    private val highNotes = DynamicsSettings(highNotes = HighNotes(pitch = 71, levels = 2, name = "B4", floor = Level.MP))

    @Test
    fun `high notes make another voice softer in their measure only`() {
        val first = score(altoPitches = listOf(71, 70, 70))
        val changed = Dynamics.apply(first, highNotes, listOf(soprano(first)), planner::role)
        levels(changed, 1) shouldBe listOf(Triple(1, "0/1", "mp"), Triple(2, "0/1", "f"), Triple(3, "0/1", "ff"))
        withClue("the crescendo of measure 2 stays") { marks(changed, 1).count { it.third == "<" } shouldBe 1 }
        withClue("the voice itself and the piano stay as written") {
            marks(changed, 0) shouldBe marks(first, 0)
            marks(changed, 2) shouldBe marks(first, 2)
        }

        val last = score(altoPitches = listOf(70, 70, 71))
        levels(Dynamics.apply(last, highNotes, listOf(soprano(last)), planner::role), 1) shouldBe
                listOf(Triple(1, "0/1", "f"), Triple(3, "0/1", "mf"))

        val low = score()
        marks(Dynamics.apply(low, highNotes, listOf(soprano(low)), planner::role), 1) shouldBe marks(low, 1)
    }

    @Test
    fun `high notes that are softer than the voice stay as they are`() {
        val score = score(sopranoPitch = 72)
        val changed = Dynamics.apply(score, highNotes, listOf(score.parts.first { it.name == "Alto" }), planner::role)
        // The soprano is as loud as the alto only in measure 2, from beat 3; in measure 3 the alto is ff.
        levels(changed, 0) shouldBe
                listOf(Triple(1, "0/1", "p"), Triple(2, "0/1", "p"), Triple(2, "1/2", "mp"), Triple(3, "0/1", "f"))
        withClue("the crescendo of measure 1 stays") { marks(changed, 0).count { it.third == "<" } shouldBe 1 }
    }

    @Test
    fun `high notes are lowered from the level that cap leaves`() {
        val score = score(altoPitches = listOf(71, 70, 71))
        val settings = highNotes.copy(others = OthersDynamics.CAP)
        levels(Dynamics.apply(score, settings, listOf(soprano(score)), planner::role), 1) shouldBe
                listOf(Triple(1, "0/1", "p"), Triple(2, "1/2", "f"), Triple(3, "0/1", "mp"))
    }

    @Test
    fun `high notes are not lowered below the floor`() {
        val floor = highNotes.highNotes!!
        withClue("a louder level never ends up softer than a softer one") {
            listOf(Level.P, Level.MP, Level.MF, Level.F, Level.FF).map(floor::lowered) shouldBe
                    listOf(Level.P, Level.MP, Level.MP, Level.MP, Level.MF)
        }
        // Everything p: soft high notes stay as they are, also when they are as loud as the voice.
        val soft = score(altoPitches = listOf(72, 72, 72)) { it.replace(Regex("<subtype>(f|ff)</subtype>"), "<subtype>p</subtype>") }
        marks(Dynamics.apply(soft, highNotes, listOf(soprano(soft)), planner::role), 1) shouldBe marks(soft, 1)
        val mf = DynamicsSettings(highNotes = floor.copy(floor = Level.MF))
        val score = score(altoPitches = listOf(72, 60, 60))
        levels(Dynamics.apply(score, mf, listOf(soprano(score)), planner::role), 1).first() shouldBe Triple(1, "0/1", "mf")
    }

    @Test
    fun `a crescendo that is only partly in a measure with high notes is left out`() {
        val score = score(altoPitches = listOf(70, 71, 70)) {
            it.replace("<measures>1</measures>", "<measures>1</measures><fractions>1/2</fractions>")
        }
        marks(score, 1).count { it.third == "<" } shouldBe 1
        marks(Dynamics.apply(score, highNotes, listOf(soprano(score)), planner::role), 1).filter { it.third == "<" }.shouldBeEmpty()
    }

    @Test
    fun `a repeat from a measure with high notes goes back to the own level`() {
        val score = score(altoPitches = listOf(70, 70, 71)) {
            it.replaceFirst("<Measure><voice><Chord><durationType>half", "<Measure><startRepeat/><voice><Chord><durationType>half")
        }
        levels(Dynamics.apply(score, highNotes, listOf(soprano(score)), planner::role), 1) shouldBe
                listOf(Triple(1, "0/1", "f"), Triple(2, "0/1", "f"), Triple(3, "0/1", "mf"))
    }

    @Test
    fun `high notes settings`() {
        HighNotes.parsePitch("C4") shouldBe 60
        HighNotes.parsePitch("B4") shouldBe 71
        HighNotes.parsePitch("C#5") shouldBe 73
        HighNotes.parsePitch("bb4") shouldBe 70
        shouldThrow<RepetitorException> { HighNotes.parsePitch("H4") }
        shouldThrow<RepetitorException> { HighNotesConfig(from = "B4", lowerBy = 0).settings() }
        shouldThrow<RepetitorException> { HighNotesConfig(from = "B4", notBelow = "soft").settings() }

        ConfigFiles.DEFAULTS.part?.dynamics?.settings()?.highNotes.shouldBeNull()
        val piece =
            ConfigFiles.DEFAULTS.overriddenBy(Config(part = PartFileConfig(dynamics = DynamicsConfig(highNotes = HighNotesConfig(from = "B4")))))
        piece.part?.dynamics?.settings()?.highNotes shouldBe HighNotes(71, 2, "B4", Level.MP)
        val off = piece.overriddenBy(Config(part = PartFileConfig(dynamics = DynamicsConfig(highNotes = HighNotesConfig(from = "none")))))
        off.part?.dynamics?.settings()?.highNotes.shouldBeNull()
    }

    @Test
    fun `steady piano plays mf`() {
        val config = ConfigFiles.DEFAULTS.overriddenBy(Config(part = PartFileConfig(piano = true)))
        val p = PracticeFilePlanner(config)
        val score = p.prepare(score())
        val changed = Dynamics.apply(score, DynamicsSettings(piano = PianoDynamics.STEADY), listOf(soprano(score)), p::role)
        val pianoStaves = score.parts.indices.filter { p.role(score.parts[it]) == Role.PIANO }
        pianoStaves.shouldNotBeEmpty()
        for (i in pianoStaves) marks(changed, i) shouldBe listOf(Triple(1, "0/1", "mf"))
    }

    @Test
    fun `conflicts show where a voice is two or more levels softer`() {
        val score = score()
        val conflicts = Conflicts.find(score, soprano(score), listOf(score.parts.first { it.name == "Alto" }))
        conflicts shouldBe listOf(Conflict("Soprano", 1, 2, Level.P, Level.F, "Alto"))
        conflicts.single().toString() shouldBe "measures 1-2: Soprano p against Alto f"
    }

    @Test
    fun `planner gives voice files their own score only when dynamics are changed`() {
        val score = score()
        planner.plan(score).forAll { it.score.shouldBeNull() }
        val config = ConfigFiles.DEFAULTS.overriddenBy(Config(part = PartFileConfig(dynamics = DynamicsConfig(others = "cap"))))
        val variants = PracticeFilePlanner(config).plan(score)
        variants.filter { it.voices.isNotEmpty() }.forAll { it.score.shouldNotBeNull() }
        variants.filter { it.voices.isEmpty() }.forAll { it.score.shouldBeNull() }
    }
}
