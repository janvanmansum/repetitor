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
package repetitor.core.config

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.name
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.RepetitorException
import repetitor.core.edit.Tempo
import repetitor.core.edit.length
import repetitor.core.edit.scoreWithMeasures
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.render.Renderer
import repetitor.core.score.Score

class SpeedTest {
    private val dir = Files.createTempDirectory("repetitor-test")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    private fun speeds(vararg s: String) = s.map(Speed::parse)
    private fun load(text: String): Config = ConfigFiles.load(dir.resolve("Stuk.repetitor.yml").also { Files.writeString(it, text) })!!

    @Test
    fun `percentages and fractions`() {
        speeds("70%", "0.7", "1.5", "1", "72.50 %", "0.33333").map { it.toString() } shouldBe
                listOf("70%", "70%", "150%", "100%", "72.5%", "33.33%")
        Speed.parse("0.750") shouldBe Speed.parse("75%")
        Speed.parse("75%").factor shouldBe 0.75
        speeds("100%", "0.7", "72.5%", "2").map { it.suffix } shouldBe listOf("", "_70pc", "_72.5pc", "_200pc")
        speeds("0.1", "4") shouldBe speeds("10%", "400%")
    }

    @Test
    fun `speeds that are refused`() {
        for (s in listOf("", "%", "fast", "0", "-50%", "9%", "401%", "5", "1e999999999")) withClue(s) {
            shouldThrow<RepetitorException> { Speed.parse(s) }
        }
        shouldThrow<RepetitorException> { Speed.parse("70") }.message shouldEndWith "did you mean 70%?"
    }

    @Test
    fun `a list replaces the one of the layer before, and is inherited when left out`() {
        ConfigFiles.DEFAULTS.partSpeeds shouldBe speeds("100%")
        val mine = ConfigFiles.DEFAULTS.overriddenBy(
            load(
                """
            part:
              speeds: [100%, 0.75, 75%]
        """.trimIndent()
            )
        )
        withClue("each once") { mine.partSpeeds shouldBe speeds("100%", "75%") }
        mine.tuttiSpeeds shouldBe speeds("100%")
        val later = mine.overriddenBy(
            load(
                """
            part:
              piano: yes
            tutti:
              speeds:
                - 50%
        """.trimIndent()
            )
        )
        later.partSpeeds shouldBe speeds("100%", "75%")
        later.tuttiSpeeds shouldBe speeds("50%")
    }

    @Test
    fun `errors in a settings file name the file and the problem`() {
        val e = shouldThrow<RepetitorException> {
            load(
                """
                part:
                  speeds: [70]
            """.trimIndent()
            )
        }
        e.message shouldContain "Stuk.repetitor.yml"
        e.message!!.lines()[1] shouldEndWith "did you mean 70%?"
        shouldThrow<RepetitorException> {
            PracticeFilePlanner(
                ConfigFiles.DEFAULTS.overriddenBy(
                    load(
                        """
                tutti:
                  speeds: []
            """.trimIndent()
                    )
                )
            )
        }
    }

    private fun tags(score: Score, name: String): List<String> =
        score.scoreXml.document().getElementsByTagName(name).let { n -> (0 until n.length).map { n.item(it).textContent } }

    private fun score(measures: String, style: String? = null): Score {
        val xml = """<museScore version="4.60"><Score><Division>480</Division><Part id="1"><Staff/><trackName>Soprano</trackName>
            <Instrument id="x"><instrumentId>voice.soprano</instrumentId></Instrument></Part><Staff id="1">$measures</Staff></Score></museScore>"""
        val path: Path = dir.resolve("Tempo.mscz")
        ZipOutputStream(Files.newOutputStream(path)).use { zip ->
            fun add(n: String, text: String) {
                zip.putNextEntry(ZipEntry(n)); zip.write(text.toByteArray()); zip.closeEntry()
            }
            add("Tempo.mscx", xml)
            style?.let { add("score_style.mss", "<museScore><Style><sectionPause>$it</sectionPause></Style></museScore>") }
        }
        return Score.open(path)
    }

    private val rest = "<Rest><durationType>measure</durationType><duration>4/4</duration></Rest>"
    private val time = "<TimeSig><sigN>4</sigN><sigD>4</sigD></TimeSig>"

    @Test
    fun `tempo markings are scaled and keep their text`() {
        val score = score(
            """
            <Measure>
              <voice>
                $time
                <Tempo><tempo>1.35</tempo><followText>1</followText><text>a</text></Tempo>
                $rest
              </voice>
            </Measure>
            <Measure>
              <voice>
                <Tempo><tempo>2</tempo></Tempo>
                $rest
              </voice>
            </Measure>
        """
        )
        val slow = Tempo.apply(score, Speed.parse("50%"))
        tags(slow, "tempo") shouldBe listOf("0.675", "1")
        tags(slow, "followText") shouldBe listOf("1")
        withClue("the original is not changed") { tags(score, "tempo") shouldBe listOf("1.35", "2") }
        Tempo.apply(score, Speed.NORMAL) shouldBeSameInstanceAs score
    }

    @Test
    fun `a score that starts without a tempo gets one`() {
        val none = Tempo.apply(score("<Measure><voice>$time$rest</voice></Measure>"), Speed.parse("75%"))
        tags(none, "tempo") shouldBe listOf("1.5")
        tags(none, "visible") shouldBe listOf("0")
        val later = score(
            """
            <Measure>
              <voice>
                $time
                $rest
              </voice>
            </Measure>
            <Measure>
              <voice>
                <Tempo><tempo>1</tempo></Tempo>
                $rest
              </voice>
            </Measure>
        """
        )
        tags(Tempo.apply(later, Speed.parse("75%")), "tempo") shouldBe listOf("1.5", "0.75")
    }

    @Test
    fun `pauses get longer at a lower speed`() {
        val measures = """
            <Measure>
              <LayoutBreak><subtype>section</subtype></LayoutBreak>
              <LayoutBreak><subtype>line</subtype></LayoutBreak>
              <voice>
                $time
                $rest
                <Breath><symbol>caesura</symbol><pause>2</pause></Breath>
              </voice>
            </Measure>
        """
        tags(Tempo.apply(score(measures), Speed.parse("50%")), "pause").toSet() shouldBe setOf("6", "4")
        tags(Tempo.apply(score(measures, style = "1"), Speed.parse("50%")), "pause") shouldBe listOf("2", "4")
    }

    @Test
    fun `a file for every speed, with its own speeds for the tutti file`() {
        val score = Score.open(scoreWithMeasures(dir))
        val config = ConfigFiles.DEFAULTS.overriddenBy(
            Config(
                voices = listOf("Soprano", "Piano"),
                labels = mapOf("Soprano" to "S1", "Piano" to "P"),
                sections = ConfigFiles.DEFAULTS.sections!! + ("piano" to SectionConfig(1.0, listOf("Piano"))),
                part = PartFileConfig(speeds = speeds("100%", "75%"), dynamics = DynamicsConfig(range = "p-f")),
                tutti = TuttiFileConfig(speeds = speeds("50%")),
            )
        )
        val variants = PracticeFilePlanner(config).plan(score)
        variants.map { Renderer.outputFile(score, it, dir).name } shouldBe
                listOf("Measures-S1.mp3", "Measures-S1_75pc.mp3", "Measures-P.mp3", "Measures-P_75pc.mp3", "Measures-TUTTI_50pc.mp3")
        variants.map { tags(it.score ?: score, "tempo").single() } shouldBe listOf("2", "1.5", "2", "1.5", "1")
        variants[1].mix shouldBe variants[0].mix
        PracticeFilePlanner(config).plan(score, only = listOf("P"), tutti = false).map { it.fileLabel } shouldBe listOf("P", "P_75pc")
    }
}
