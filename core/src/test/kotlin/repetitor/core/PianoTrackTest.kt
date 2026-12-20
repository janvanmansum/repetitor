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

import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PianoTrackTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    @Test
    fun `addTo copies the notes of the voice to a piano part`() {
        val score = Score.open(scoreWithMeasures(dir))
        val soprano = score.parts.first()
        val withPiano = PianoTrack.addTo(score, listOf(soprano))

        val piano = withPiano.parts.last()
        assertEquals("Piano: Soprano", piano.name)
        assertEquals("Soprano", PianoTrack.voiceOf(piano))
        assertNull(PianoTrack.voiceOf(soprano))
        assertEquals("piano", withPiano.mixerTracks.single { it.partId == piano.id }.instrumentId)

        val staves = parseXml(withPiano.scoreXml).scoreElement().children("Staff")
        assertEquals(listOf("1", "2", "3"), staves.map { it.getAttribute("id") })
        val copy = staves.last()
        val children = (0 until copy.childNodes.length).map { copy.childNodes.item(it) }.filterIsInstance<org.w3c.dom.Element>()
        assertEquals(listOf("Measure", "Measure", "Measure"), children.map { it.tagName }, "frames are left out")
        assertEquals("72", copy.getElementsByTagName("pitch").item(0).textContent)
        for (tag in listOf("eid", "startRepeat", "Tempo", "Lyrics", "VBox")) {
            assertEquals(0, copy.getElementsByTagName(tag).length, "$tag is left out")
        }
        assertEquals(2, copy.getElementsByTagName("TimeSig").length, "time signatures are kept")
    }

    @Test
    fun `only the piano of the practiced voice plays`() {
        val config = Config.DEFAULTS.overriddenBy(Config(
            part = PartFileConfig(piano = true, mix = MixConfig(pan = 0.5)),
            voices = listOf("Soprano", "Piano"), // two voices, so there is a file with all voices
            sections = Config.DEFAULTS.sections!! + ("piano" to SectionConfig(1.0, listOf("Piano"))),
        ))
        val planner = PracticePlanner(config)
        val score = planner.prepare(Score.open(scoreWithMeasures(dir)))
        val pianos = score.parts.filter { planner.role(it) == Role.PIANO }
        assertEquals(listOf("Piano: Soprano", "Piano: Piano"), pianos.map { it.name })
        assertEquals("already added", planner.pianoSkipReason(score))

        val variants = planner.plan(score).associateBy { it.label }
        val s = variants.getValue("S1")
        assertEquals(TrackSetting(Config.DEFAULT_MIX.pianoDb!!, -0.5), s.mix.getValue(pianos[0].id))
        assertTrue(s.mix.getValue(pianos[1].id).mute)
        assertTrue(pianos.all { variants.getValue("TUTTI").mix.getValue(it.id).mute }, "no piano in the tutti file")
    }
}
