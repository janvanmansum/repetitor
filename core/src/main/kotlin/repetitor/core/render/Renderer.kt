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

import java.nio.file.Files
import java.nio.file.Path
import repetitor.core.musescore.ExportJob
import repetitor.core.musescore.ExportListener
import repetitor.core.musescore.MuseScore
import repetitor.core.musescore.SoundFonts
import repetitor.core.planning.Variant
import repetitor.core.score.Score

/** Writes a copy of the score for each variant and lets MuseScore export them to MP3. */
class Renderer(private val museScore: MuseScore) {
    companion object {
        fun outputFile(score: Score, variant: Variant, outputDir: Path): Path =
            outputDir.resolve("${score.baseName}-${variant.fileLabel}.mp3")
    }

    /**
     * @param soundFont the SoundFont for all files; it must be installed (see [SoundFonts.check])
     * @param workDir where to put the temporary scores and MuseScore's log; if given it is kept,
     *   otherwise a temporary directory is used and removed afterward
     * @param listener is told when each file is started and finished
     */
    fun render(
        score: Score,
        variants: List<Variant>,
        outputDir: Path,
        soundFont: String = SoundFonts.BASIC,
        bitrate: Int? = null,
        workDir: Path? = null,
        listener: ExportListener = ExportListener.NONE,
    ): List<Path> {
        Files.createDirectories(outputDir)
        val work = workDir?.also { Files.createDirectories(it) } ?: Files.createTempDirectory("repetitor-")
        try {
            val jobs = variants.map { variant ->
                val input = work.resolve("${score.baseName}-${variant.fileLabel}.mscz")
                Files.write(input, (variant.score ?: score).withMix(variant.mix, soundFont))
                ExportJob(input, outputFile(score, variant, outputDir))
            }
            museScore.export(jobs, work, bitrate, listener)
            return jobs.map { it.output }
        } finally {
            if (workDir == null) work.toFile().deleteRecursively()
        }
    }
}
