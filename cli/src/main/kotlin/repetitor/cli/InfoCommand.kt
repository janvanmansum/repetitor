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
import repetitor.core.config.namingFragmentsFile
import repetitor.core.edit.BeatTrack
import repetitor.core.musescore.SoundFonts
import repetitor.core.planning.PracticePlanner
import repetitor.core.planning.Role
import repetitor.core.score.Score

class InfoCommand : CliktCommand(name = "info") {
    override fun help(context: Context) = "Show the parts of a score and how they will be treated."
    private val scorePath by argument("SCORE").path(mustExist = true, canBeDir = false)

    override fun run() {
        val score = Score.open(scorePath)
        val configFile = Config.scoreConfigPath(scorePath)
        val config = Config.forScore(scorePath)
        val planner = PracticePlanner(config)
        val tracks = score.mixerTracks.groupBy { it.partId }
        val sections = runCatching { planner.sections(score) }
        val sectionOf = sections.getOrNull().orEmpty().flatMap { s -> s.voices.map { it to s } }.toMap()

        echo("Score:          ${scorePath.name}")
        val soundFontProblem = runCatching { SoundFonts.check(config.soundFontName) }.exceptionOrNull()
        echo("SoundFont:      ${config.soundFontName}${soundFontProblem?.let { "; ERROR: ${it.message}" }.orEmpty()}")
        echo("Score settings: $configFile${if (configFile.exists()) "" else " (not present)"}")
        echo()
        echo(
            "%-4s  %-20s  %-13s  %-6s  %-18s  %8s  %7s  %-36s  %s".format(
                "Id",
                "Name",
                "Role",
                "Label",
                "Section",
                "Volume",
                "Balance",
                "Sound",
                "Mixer"
            )
        )
        for (part in score.parts) {
            val role = planner.role(part)
            val track = tracks[part.id]?.firstOrNull()
            val flags = listOfNotNull(
                "mute".takeIf { track?.mute == true },
                "solo (ignored)".takeIf { track?.solo == true },
                "NO MIXER CHANNEL".takeIf { track == null },
            ).joinToString(", ")
            val sound = when {
                track == null -> ""
                else -> {
                    val inScore = track.sound?.name ?: "default"
                    val wanted = planner.sound(part)?.takeIf { role == Role.VOICE || role == Role.ACCOMPANIMENT }
                    if (wanted == null || wanted == track.sound) inScore else "$wanted (score: $inScore)"
                }
            }
            echo(
                "%-4s  %-20s  %-13s  %-6s  %-18s  %5.1f dB  %7.2f  %-36s  %s".format(
                    part.id, part.name, role.name.lowercase(),
                    if (role == Role.VOICE) planner.label(part) else "",
                    sectionOf[part]?.let { "%s %+.1f dB".format(it.name, it.gainDb) } ?: "",
                    track?.volumeDb ?: 0.0, track?.balance ?: 0.0, sound, flags,
                )
            )
        }
        echo()
        echo("Sections:       ${sections.fold({ describeSections(it) }, { "ERROR: ${it.message}" })}")
        val pianoSkipReason = planner.pianoSkipReason(score)
        echo(
            "Piano:          ${
                if (pianoSkipReason == null) "added for ${
                    planner.voices(score).joinToString { it.name }
                }" else "not added: $pianoSkipReason"
            }"
        )
        echo(
            "Dynamics:       ${
                describeConflicts(
                    planner,
                    score,
                    planner.voices(score)
                ).ifEmpty { "no voice is 2 or more levels softer than another" }
            }"
        )
        for (fragment in namingFragmentsFile(scorePath) { config.checkedFragments() }) {
            val problem = runCatching {
                planner.select(score, fragment, PracticePlanner.Selection(emptyList(), parts = true, tutti = true))
                planner.cut(score, fragment)
            }.exceptionOrNull()?.let { "; ERROR: ${it.message}" }.orEmpty()
            echo("Fragment:       ${fragment.name}: ${fragment.describe()}$problem")
        }
        val skipReason = planner.beatSkipReason(score)
        echo("Beat track:     ${if (skipReason == null) "added to ${beatFiles(config)} (H = high, L = low, > = accent)" else "not added: $skipReason"}")
        if (skipReason == null) {
            val groups = config.beatGroups
            for (meter in BeatTrack.meters(score)) {
                echo("  %-6s %s".format(meter, BeatTrack.describe(BeatTrack.pattern(meter, groups))))
            }
        }
    }
}
