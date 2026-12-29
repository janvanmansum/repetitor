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
package repetitor.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.types.path
import kotlin.io.path.exists
import kotlin.io.path.name
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.namingFragmentsFile
import repetitor.core.edit.BeatTrack
import repetitor.core.musescore.SoundFonts
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.planning.Section
import repetitor.core.score.MixerTrack
import repetitor.core.score.Part
import repetitor.core.score.Role
import repetitor.core.score.Score

class InfoCommand : CliktCommand(name = "info") {
    override fun help(context: Context) = "Show the parts of a score and how they will be treated."
    private val scorePath by argument("SCORE").path(mustExist = true, canBeDir = false)

    override fun run() {
        val score = Score.open(scorePath)
        val config = ConfigFiles.forScore(scorePath)
        val planner = PracticeFilePlanner(config)
        val sections = runCatching { planner.sections(score) }

        showFiles(config)
        echo()
        showParts(score, planner, sections.getOrNull().orEmpty())
        echo()
        echo("Sections:       ${sections.fold({ describeSections(it) }, { "ERROR: ${it.message}" })}")
        showPiano(score, planner)
        showConflicts(score, planner)
        showFragments(score, config, planner)
        showBeatTrack(score, config, planner)
    }

    private fun showFiles(config: Config) {
        val configFile = ConfigFiles.scoreConfigPath(scorePath)
        val soundFontProblem = runCatching { SoundFonts.check(config.soundFontName) }.exceptionOrNull()
        echo("Score:          ${scorePath.name}")
        echo("SoundFont:      ${config.soundFontName}${soundFontProblem?.let { "; ERROR: ${it.message}" }.orEmpty()}")
        echo("Score settings: $configFile${if (configFile.exists()) "" else " (not present)"}")
    }

    /** A table with a line for each part. */
    private fun showParts(score: Score, planner: PracticeFilePlanner, sections: List<Section>) {
        val tracks = score.mixerTracks.groupBy { it.partId }
        val sectionOf = sections.flatMap { s -> s.voices.map { it to s } }.toMap()
        echo(
            "%-4s  %-20s  %-13s  %-6s  %-18s  %8s  %7s  %-36s  %s"
                .format("Id", "Name", "Role", "Label", "Section", "Volume", "Balance", "Sound", "Mixer")
        )
        for (part in score.parts) {
            val role = planner.role(part)
            val track = tracks[part.id]?.firstOrNull()
            echo(
                "%-4s  %-20s  %-13s  %-6s  %-18s  %5.1f dB  %7.2f  %-36s  %s".format(
                    part.id, part.name, role.name.lowercase(),
                    if (role == Role.VOICE) planner.label(part) ?: "NONE" else "",
                    sectionOf[part]?.let { "%s %+.1f dB".format(it.name, it.gainDb) } ?: "",
                    track?.volumeDb ?: 0.0, track?.balance ?: 0.0, describeSound(part, track, planner), describeMixer(track),
                )
            )
        }
    }

    /** The sound a part gets, and the one in the score when that is another. */
    private fun describeSound(part: Part, track: MixerTrack?, planner: PracticeFilePlanner): String {
        if (track == null) return ""
        val inScore = track.sound?.name ?: "default"
        val wanted = planner.sound(part)?.takeIf { planner.role(part) in setOf(Role.VOICE, Role.ACCOMPANIMENT) }
        return if (wanted == null || wanted == track.sound) inScore else "$wanted (score: $inScore)"
    }

    private fun describeMixer(track: MixerTrack?): String = listOfNotNull(
        "mute".takeIf { track?.mute == true },
        "solo (ignored)".takeIf { track?.solo == true },
        "NO MIXER CHANNEL".takeIf { track == null },
    ).joinToString(", ")

    private fun showPiano(score: Score, planner: PracticeFilePlanner) {
        val skipReason = planner.pianoSkipReason(score)
        val voices = planner.voices(score).joinToString { it.name }
        echo("Piano:          ${if (skipReason == null) "added for $voices" else "not added: $skipReason"}")
    }

    private fun showConflicts(score: Score, planner: PracticeFilePlanner) {
        val conflicts = describeConflicts(planner, score, planner.voices(score))
        echo("Dynamics:       ${conflicts.ifEmpty { "no voice is 2 or more levels softer than another" }}")
    }

    /** The fragments, each with what is wrong with it, if anything. */
    private fun showFragments(score: Score, config: Config, planner: PracticeFilePlanner) {
        val everything = PracticeFilePlanner.Selection(emptyList(), parts = true, tutti = true)
        for (fragment in namingFragmentsFile(scorePath) { config.checkedFragments() }) {
            val problem = runCatching {
                planner.select(score, fragment, everything)
                planner.cut(score, fragment)
            }.exceptionOrNull()?.let { "; ERROR: ${it.message}" }.orEmpty()
            echo("Fragment:       ${fragment.name}: ${fragment.describe()}$problem")
        }
    }

    private fun showBeatTrack(score: Score, config: Config, planner: PracticeFilePlanner) {
        val skipReason = planner.beatSkipReason(score)
        if (skipReason != null) {
            echo("Beat track:     not added: $skipReason")
            return
        }
        echo("Beat track:     added to ${beatFiles(config)} (H = high, L = low, > = accent)")
        for (meter in BeatTrack.meters(score)) {
            echo("  %-6s %s".format(meter, BeatTrack.describe(BeatTrack.pattern(meter, config.beatGroups))))
        }
    }
}
