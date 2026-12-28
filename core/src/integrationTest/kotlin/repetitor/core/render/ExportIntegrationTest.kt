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
package repetitor.core.render

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.fileSize
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.FragmentConfig
import repetitor.core.musescore.ExportJob
import repetitor.core.musescore.MuseScore
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.planning.Variant
import repetitor.core.score.Score

/** Exports tiny scores with the MuseScore on this computer; skipped when there is none. What the files sound like is not checked. */
class ExportIntegrationTest {
    @TempDir
    lateinit var dir: Path
    private lateinit var museScore: MuseScore

    @BeforeEach
    fun findMuseScore() {
        // A MUSESCORE that points to nothing is an error, not a reason to skip.
        val found = System.getenv("MUSESCORE") != null || MuseScore.candidates().isNotEmpty()
        if (!found) println("Skipped: no MuseScore 4 found. Set the MUSESCORE environment variable to its path to run this test.")
        assumeTrue(found, "no MuseScore 4 found")
        museScore = MuseScore.locate()
    }

    @Test
    fun `a score without settings gets a file for each voice and a tutti file`() {
        export("Dance") shouldContainExactlyInAnyOrder listOf("Dance-S1.mp3", "Dance-A.mp3", "Dance-TUTTI.mp3")
    }

    @Test
    fun `a score with a beat track, play-along pianos, speeds and fragments can be exported`() {
        val atBothSpeeds = listOf("S1", "S2", "A", "B").flatMap { listOf(it, "${it}_75pc") } + "TUTTI"
        export("Chorale") shouldContainExactlyInAnyOrder atBothSpeeds.map { "Chorale-$it.mp3" } +
                atBothSpeeds.map { "Chorale-Middle-$it.mp3" } +
                listOf("S", "A", "TUTTI").map { "Chorale-Ending-$it.mp3" }
    }

    @Test
    fun `a damaged score gives an error with the log of MuseScore`() {
        val damaged = dir.resolve("damaged.mscz").also { it.writeText("not a score") }
        val e = shouldThrow<RepetitorException> {
            museScore.export(listOf(ExportJob(damaged, dir.resolve("damaged.mp3"))), dir)
        }
        e.message shouldStartWith "MuseScore failed"
        e.message shouldContain "1 of 1 files not made"
        e.message shouldContain dir.resolve("musescore.log").toString()
    }

    /** Exports all files of the score [name] in the resources, and returns the names of the files that were made. */
    private fun export(name: String): List<String> {
        val path = zippedScore(name)
        // Not ConfigFiles.forScore: that also reads the user's own defaults.
        val config = ConfigFiles.DEFAULTS.overriddenBy(ConfigFiles.load(ConfigFiles.scoreConfigPath(path)))
        val original = Score.open(path)
        val score = PracticeFilePlanner(config).prepare(original)
        val variants = PracticeFilePlanner(config).plan(score) + config.checkedFragments().flatMap { planFragment(config, original, it) }
        val outputDir = dir.resolve("mp3")

        val files = Renderer(museScore).render(score, variants, outputDir)

        files.forEach { withClue(it.name) { it.fileSize() shouldBeGreaterThan 0 } }
        val made = outputDir.listDirectoryEntries().map { it.name }
        made.sorted() shouldBe files.map { it.name }.sorted()
        return made
    }

    private fun planFragment(config: Config, original: Score, fragment: FragmentConfig): List<Variant> {
        val planner = PracticeFilePlanner(config.forFragment(fragment))
        val all = PracticeFilePlanner.Selection(emptyList(), parts = true, tutti = true)
        val selection = planner.select(original, fragment, all) ?: return emptyList()
        return planner.plan(planner.prepare(original), selection.only, selection.parts, selection.tutti, fragment)
    }

    /** Makes an .mscz of the score [name], which is unzipped in the resources to keep it readable, with its settings next to it. */
    private fun zippedScore(name: String): Path {
        val path = dir.resolve("$name.mscz")
        ZipOutputStream(Files.newOutputStream(path)).use { zip ->
            for (entry in listOf("META-INF/container.xml", "$name.mscx", "audiosettings.json")) {
                zip.putNextEntry(ZipEntry(entry))
                zip.write(resource("$name/$entry") ?: error("$name/$entry is not in the resources"))
                zip.closeEntry()
            }
        }
        resource("$name.repetitor.yml")?.let { Files.write(ConfigFiles.scoreConfigPath(path), it) }
        return path
    }

    private fun resource(name: String): ByteArray? = javaClass.getResourceAsStream("/scores/$name")?.use { it.readBytes() }
}
