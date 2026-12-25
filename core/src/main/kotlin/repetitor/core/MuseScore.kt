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
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.absolutePathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readLines

data class ExportJob(val input: Path, val output: Path)

/** Runs MuseScore Studio 4 from the command line. */
class MuseScore(val executable: Path) {

    /**
     * Exports every job in one MuseScore process, using a job file (`-j`), which saves starting MuseScore
     * for each file. MuseScore's output goes to musescore.log in [workDir].
     *
     * @param soundProfile for all [jobs], as MuseScore takes one per process; null for the one of each score
     * @param suffix goes in the names of the job file and the log, to keep those of several exports in [workDir] apart
     * @param listener is told when each file is started and finished
     */
    fun export(
        jobs: List<ExportJob>,
        workDir: Path,
        soundProfile: String? = null,
        bitrate: Int? = null,
        suffix: String = "",
        listener: ExportListener = ExportListener.NONE,
    ) {
        val jobFile = workDir.resolve("job$suffix.json")
        jacksonObjectMapper().writeValue(
            jobFile.toFile(),
            jobs.map { mapOf("in" to it.input.absolutePathString(), "out" to it.output.absolutePathString()) },
        )
        jobs.forEach { Files.deleteIfExists(it.output) }

        val command = buildList {
            add(executable.toString())
            addAll(listOf("-j", jobFile.toString()))
            soundProfile?.let { addAll(listOf("--sound-profile", it)) }
            bitrate?.let { addAll(listOf("-b", it.toString())) }
        }
        val log = workDir.resolve("musescore$suffix.log")
        val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile())
        if (os == Os.LINUX) {
            if (System.getenv("QT_QPA_PLATFORM") == null) {
                // Lets MuseScore run without a window, also over ssh or without a desktop.
                process.environment()["QT_QPA_PLATFORM"] = "offscreen"
            }
            // MuseScore's own metronome ends up in every export when it is on in MuseScore. Give this MuseScore a copy
            // of the settings with the metronome off, so the MuseScore you use yourself keeps its settings.
            process.environment()["XDG_CONFIG_HOME"] =
                MuseScoreSettings.copyWithMetronomeOff(workDir.resolve("musescore-config")).toString()
        }
        val running = process.start()
        val progress = ExportProgress(jobs.map { it.output }, listener)
        while (!running.waitFor(200, TimeUnit.MILLISECONDS)) progress.update()
        val exitCode = running.exitValue()
        progress.finish(exitCode == 0)

        val missing = jobs.filter { !it.output.isRegularFile() || Files.size(it.output) == 0L }
        if (exitCode != 0 || missing.isNotEmpty()) {
            val tail = log.readLines().takeLast(15).joinToString("\n") { "  $it" }
            throw RepetitorException(
                "MuseScore failed (exit code $exitCode); " +
                        "${missing.size} of ${jobs.size} files not made. Last lines of $log:\n$tail"
            )
        }
    }

    /**
     * A warning if MuseScore's metronome is on and repetitor cannot switch it off for the export (on Windows and
     * macOS; on Linux it is switched off in a copy of the settings).
     */
    fun metronomeWarning(): String? {
        if (os == Os.LINUX) return null
        val ini = MuseScoreSettings.iniFile() ?: return null
        return if (MuseScoreSettings.metronomeEnabled(ini)) {
            "MuseScore's metronome is on; it will be heard in every file. Switch it off in MuseScore's playback toolbar."
        } else null
    }

    companion object {
        internal enum class Os { WINDOWS, MAC, LINUX }

        internal val os = System.getProperty("os.name").lowercase().let {
            when {
                it.contains("win") -> Os.WINDOWS
                it.contains("mac") -> Os.MAC
                else -> Os.LINUX
            }
        }

        /** Uses [configured] if given, else the MUSESCORE environment variable, else searches the usual places. */
        fun locate(configured: String? = null): MuseScore = MuseScore(MuseScoreFinder().locate(configured))

        /** All MuseScore executables found, best first: the ones on the PATH, then the newest installed version. */
        fun candidates(): List<Path> = MuseScoreFinder().candidates()
    }
}

/** Writes a copy of the score for each variant and lets MuseScore export them to MP3, in one run per sound profile. */
class Renderer(private val museScore: MuseScore) {
    companion object {
        fun outputFile(score: Score, variant: Variant, outputDir: Path): Path =
            outputDir.resolve("${score.baseName}-${variant.fileLabel}.mp3")
    }

    /**
     * @param workDir where to put the temporary scores and MuseScore's log; if given it is kept,
     *   otherwise a temporary directory is used and removed afterward
     * @param listener is told when each file is started and finished
     */
    fun render(
        score: Score,
        variants: List<Variant>,
        outputDir: Path,
        bitrate: Int? = null,
        workDir: Path? = null,
        listener: ExportListener = ExportListener.NONE,
    ): List<Path> {
        Files.createDirectories(outputDir)
        val work = workDir?.also { Files.createDirectories(it) } ?: Files.createTempDirectory("repetitor-")
        try {
            val jobs = variants.map { variant ->
                val input = work.resolve("${score.baseName}-${variant.fileLabel}.mscz")
                Files.write(input, (variant.score ?: score).withMix(variant.mix))
                ExportJob(input, outputFile(score, variant, outputDir))
            }
            jobs.zip(variants).groupBy({ it.second.soundProfile }, { it.first }).entries.forEachIndexed { i, (soundProfile, group) ->
                museScore.export(group, work, soundProfile, bitrate, if (i == 0) "" else "-${i + 1}", listener)
            }
            return jobs.map { it.output }
        } finally {
            if (workDir == null) work.toFile().deleteRecursively()
        }
    }
}
