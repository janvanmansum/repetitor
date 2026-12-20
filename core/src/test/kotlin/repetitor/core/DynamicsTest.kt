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
import org.w3c.dom.Element
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DynamicsTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    private fun dyn(level: String) = "<Dynamic><subtype>$level</subtype><velocity>80</velocity></Dynamic>"
    private fun note(type: String) = "<Chord><durationType>$type</durationType><Note><pitch>60</pitch></Note></Chord>"
    private fun measure(vararg content: String) = "<Measure><voice>${content.joinToString("")}</voice></Measure>"

    /**
     * Two 4/4 measures. Soprano: p, a crescendo from beat 2 to beat 4 of measure 1, f in measure 2 on beat 3.
     * Alto: f, half notes, with a crescendo over measure 2. Piano (accompaniment): ff.
     */
    private fun score(): Score {
        val crescStart = """<Spanner type="HairPin"><HairPin><subtype>0</subtype></HairPin><next><location><fractions>1/2</fractions></location></next></Spanner>"""
        val crescEnd = """<Spanner type="HairPin"><prev><location><fractions>-1/2</fractions></location></prev></Spanner>"""
        val soprano = measure("<TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>", dyn("p"), note("quarter"), crescStart,
            note("quarter"), note("quarter"), crescEnd, note("quarter")) +
            measure(note("half"), dyn("f"), note("half"))
        val altoCresc = """<Spanner type="HairPin"><HairPin><subtype>0</subtype></HairPin><next><location><measures>1</measures></location></next></Spanner>"""
        val altoCrescEnd = """<Spanner type="HairPin"><prev><location><measures>-1</measures></location></prev></Spanner>"""
        val alto = measure(dyn("f"), note("half"), note("half")) + measure(altoCresc, note("half"), note("half")) +
            measure(altoCrescEnd, dyn("ff"), note("whole"))
        val piano = measure(dyn("ff"), note("whole")) + measure(note("whole")) + measure(note("whole"))
        val sopranoAll = soprano + measure(note("whole"))

        fun part(id: Int, name: String, instrument: String) =
            """<Part id="$id"><Staff/><trackName>$name</trackName><Instrument><instrumentId>$instrument</instrumentId></Instrument></Part>"""
        val mscx = """<?xml version="1.0" encoding="UTF-8"?><museScore version="4.60"><Score><Division>480</Division>""" +
            part(1, "Soprano", "voice.soprano") + part(2, "Alto", "voice.alto") + part(3, "Piano", "keyboard.piano") +
            """<Staff id="1">$sopranoAll</Staff><Staff id="2">$alto</Staff><Staff id="3">$piano</Staff></Score></museScore>"""
        val tracks = (1..3).map { mapOf("partId" to "$it", "out" to mapOf("volumeDb" to 0.0)) }
        val path = dir.resolve("Dyn.mscz")
        ZipOutputStream(Files.newOutputStream(path)).use { zip ->
            fun add(n: String, data: ByteArray) { zip.putNextEntry(ZipEntry(n)); zip.write(data); zip.closeEntry() }
            add("Dyn.mscx", mscx.toByteArray())
            add("audiosettings.json", jacksonObjectMapper().writeValueAsBytes(mapOf("tracks" to tracks)))
        }
        return Score.open(path)
    }

    private val planner = PracticePlanner(Config.DEFAULTS)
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

    private fun staff(score: Score, index: Int): Element = parseXml(score.scoreXml).scoreElement().children("Staff")[index]

    @Test
    fun `fractions`() {
        assertEquals(Frac.of(3, 8), Frac.of(1, 4) + Frac.of(1, 8))
        assertEquals(Frac.of(-1, 16), Frac.parse("-2/32"))
        assertEquals("1/1", (Frac.of(1, 3) * Frac.of(3, 1)).toString())
        assertNull(Frac.parse("1/0"))
    }

    @Test
    fun `levels and settings`() {
        assertEquals(Level.P, Level.after("fp"))
        assertNull(Level.after("sfz"))
        assertEquals(Level.P..Level.F, DynamicsSettings.parseRange("p-f"))
        assertNull(DynamicsSettings.parseRange("written"))
        assertFailsWith<RepetitorException> { DynamicsSettings.parseRange("f-p") }
        assertFailsWith<RepetitorException> { DynamicsConfig(others = "louder").settings() }
        assertTrue(DynamicsConfig(others = "Cap").settings().changesScore)
        assertTrue(!DynamicsConfig().settings().changesScore)
    }

    @Test
    fun `range moves markings of all parts to its edges`() {
        val score = score()
        val changed = Dynamics.apply(score, DynamicsSettings(range = Level.MP..Level.MF), soprano(score), planner::role)
        assertEquals(listOf("mp", "mf"), marks(changed, 0).map { it.third }.filter { Level.of(it) != null })
        assertEquals(listOf("mf", "mf"), marks(changed, 1).map { it.third }.filter { Level.of(it) != null })
        assertEquals(listOf("mf"), marks(changed, 2).map { it.third })
        assertEquals(0, staff(changed, 1).getElementsByTagName("velocity").length, "the ignored velocity is removed")
    }

    @Test
    fun `the tutti file has its own range, and nothing of the part files`() {
        val score = score()
        val partOnly = Config.DEFAULTS.overriddenBy(Config(part = PartFileConfig(dynamics = DynamicsConfig(range = "mp-mf", others = "follow"))))
        assertNull(PracticePlanner(partOnly).plan(score).single { it.voice == null }.score, "the tutti file is as written")

        val tutti = Config.DEFAULTS.overriddenBy(Config(tutti = TuttiFileConfig(dynamics = TuttiDynamicsConfig(range = "mp-mf"))))
        val p = PracticePlanner(tutti)
        val variants = p.plan(score)
        assertTrue(variants.filter { it.voice != null }.all { it.score == null }, "the part files are as written")
        val changed = variants.single { it.voice == null }.score!!
        assertEquals(listOf("mf", "mf"), marks(changed, 1).map { it.third }.filter { Level.of(it) != null })
    }

    @Test
    fun `follow gives the other voices the markings and hairpins of the voice, also in the middle of a note`() {
        val score = score()
        val changed = Dynamics.apply(score, DynamicsSettings(others = OthersDynamics.FOLLOW), soprano(score), planner::role)
        assertEquals(marks(score, 0).filter { it.first <= 2 }, marks(changed, 1))
        // The crescendo runs from beat 2 to beat 4 of measure 1: both ends fall in the middle of the alto's half notes.
        val voice = staff(changed, 1).children("Measure")[0].children("voice")[0]
        val tags = voice.children().map { it.tagName }
        assertEquals(listOf("Dynamic", "Chord", "location", "Spanner", "location", "Chord", "location", "Spanner", "location"), tags)
        val back = voice.children()[2]
        assertEquals("-1/4", back.childText("fractions"))
        assertEquals("1", back.childText("timeTick"))
        assertEquals("1/4", voice.children()[4].childText("fractions"))
        assertEquals(0, staff(changed, 1).getElementsByTagName("eid").length)
    }

    @Test
    fun `cap keeps the other voices at most as loud as the voice`() {
        val score = score()
        val changed = Dynamics.apply(score, DynamicsSettings(others = OthersDynamics.CAP), soprano(score), planner::role)
        val levels = marks(changed, 1).filter { Level.of(it.third) != null }
        // Alto f against soprano p -> p; at the soprano's f in measure 2 the alto may be f again (its own level);
        // in measure 3 the alto's ff is capped at the soprano's f.
        assertEquals(listOf(Triple(1, "0/1", "p"), Triple(2, "1/2", "f"), Triple(3, "0/1", "f")), levels)
        // The alto's crescendo over measure 2 ends at ff, above the soprano's f: left out.
        assertTrue(marks(changed, 1).none { it.third == "<" })

        val oneLevel = Dynamics.apply(score, DynamicsSettings(others = OthersDynamics.CAP, capLevels = 1), soprano(score), planner::role)
        assertEquals("mp", marks(oneLevel, 1).first().third)
    }

    @Test
    fun `steady piano plays mf`() {
        val config = Config.DEFAULTS.overriddenBy(Config(part = PartFileConfig(piano = true)))
        val p = PracticePlanner(config)
        val score = p.prepare(score())
        val changed = Dynamics.apply(score, DynamicsSettings(piano = PianoDynamics.STEADY), soprano(score), p::role)
        val pianoStaves = score.parts.indices.filter { p.role(score.parts[it]) == Role.PIANO }
        assertTrue(pianoStaves.isNotEmpty())
        for (i in pianoStaves) assertEquals(listOf(Triple(1, "0/1", "mf")), marks(changed, i))
    }

    @Test
    fun `conflicts show where a voice is two or more levels softer`() {
        val score = score()
        val conflicts = Dynamics.conflicts(score, soprano(score), listOf(score.parts.first { it.name == "Alto" }))
        assertEquals(listOf(Conflict("Soprano", 1, 2, Level.P, Level.F, "Alto")), conflicts)
        assertEquals("measures 1-2: Soprano p against Alto f", conflicts.single().toString())
    }

    @Test
    fun `planner gives voice files their own score only when dynamics are changed`() {
        val score = score()
        assertTrue(planner.plan(score).all { it.score == null })
        val config = Config.DEFAULTS.overriddenBy(Config(part = PartFileConfig(dynamics = DynamicsConfig(others = "cap"))))
        val variants = PracticePlanner(config).plan(score)
        assertTrue(variants.filter { it.voice != null }.all { it.score != null })
        assertTrue(variants.filter { it.voice == null }.all { it.score == null })
    }
}
