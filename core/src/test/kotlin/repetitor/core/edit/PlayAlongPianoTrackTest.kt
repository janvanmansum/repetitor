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

import io.kotest.assertions.withClue
import io.kotest.inspectors.forAll
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.MixConfig
import repetitor.core.config.PartFileConfig
import repetitor.core.config.SectionConfig
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.TrackSetting
import repetitor.core.score.children
import repetitor.core.score.scoreElement

class PlayAlongPianoTrackTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    @Test
    fun `addTo copies the notes of the voice to a piano part`() {
        val score = Score.open(scoreWithMeasures(dir))
        val soprano = score.parts.first()
        val withPiano = PlayAlongPianoTrack.addTo(score, listOf(soprano))

        val piano = withPiano.parts.last()
        piano.name shouldBe "Piano: Soprano"
        PlayAlongPianoTrack.voiceOf(piano) shouldBe "Soprano"
        PlayAlongPianoTrack.voiceOf(soprano).shouldBeNull()
        withPiano.mixerTracks.single { it.partId == piano.id }.instrumentId shouldBe "piano"

        val staves = withPiano.scoreXml.scoreElement().children("Staff")
        staves.map { it.getAttribute("id") } shouldBe listOf("1", "2", "3")
        val copy = staves.last()
        val children = (0 until copy.childNodes.length).map { copy.childNodes.item(it) }.filterIsInstance<org.w3c.dom.Element>()
        withClue("frames are left out") { children.map { it.tagName } shouldBe listOf("Measure", "Measure", "Measure") }
        copy.getElementsByTagName("pitch").item(0).textContent shouldBe "72"
        for (tag in listOf("eid", "startRepeat", "Tempo", "Lyrics", "VBox")) {
            withClue("$tag is left out") { copy.getElementsByTagName(tag).length shouldBe 0 }
        }
        withClue("time signatures are kept") { copy.getElementsByTagName("TimeSig").length shouldBe 2 }
    }

    @Test
    fun `only the piano of the practiced voice plays`() {
        val config = ConfigFiles.DEFAULTS.overriddenBy(
            Config(
                part = PartFileConfig(piano = true, mix = MixConfig(pan = 0.5)),
                voices = listOf("Soprano", "Piano"), // two voices, so there is a file with all voices
                labels = mapOf("Piano" to "P"),
                sections = ConfigFiles.DEFAULTS.sections!! + ("piano" to SectionConfig(1.0, listOf("Piano"))),
            )
        )
        val planner = PracticeFilePlanner(config)
        val score = planner.prepare(Score.open(scoreWithMeasures(dir)))
        val pianos = score.parts.filter { planner.role(it) == Role.PIANO }
        pianos.map { it.name } shouldBe listOf("Piano: Soprano", "Piano: Piano")
        planner.pianoSkipReason(score) shouldBe "already added"

        val variants = planner.plan(score).associateBy { it.label }
        val s = variants.getValue("S1")
        s.mix.getValue(pianos[0].id) shouldBe TrackSetting(ConfigFiles.DEFAULT_MIX.pianoDb!!, -0.5)
        s.mix.getValue(pianos[1].id).mute.shouldBeTrue()
        withClue("no piano in the tutti file") { pianos.forAll { variants.getValue("TUTTI").mix.getValue(it.id).mute.shouldBeTrue() } }
    }
}
