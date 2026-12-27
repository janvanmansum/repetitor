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

import repetitor.core.ExportListener
import repetitor.core.namingFragmentsFile
import repetitor.core.RepetitorException
import repetitor.core.PartFileConfig
import repetitor.core.AudioSettings
import repetitor.core.BeatTrack
import repetitor.core.Config
import repetitor.core.DynamicsConfig
import repetitor.core.FillMeasures
import repetitor.core.FragmentConfig
import repetitor.core.HighNotesConfig
import repetitor.core.Lead
import repetitor.core.MixConfig
import repetitor.core.MuseScore
import repetitor.core.PracticePlanner
import repetitor.core.RenderRecord
import repetitor.core.Renderer
import repetitor.core.Role
import repetitor.core.Score
import repetitor.core.ScoreConfigFile
import repetitor.core.Section
import repetitor.core.Settings
import repetitor.core.Speed
import repetitor.core.TuttiFileConfig
import repetitor.core.Variant
import repetitor.core.sizeText
import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.options.switch
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.system.exitProcess

/** An error in a settings file already starts with "Error in". */
private fun errorText(message: String) = if (message.startsWith("Error in ")) message else "Error: $message"

class RepetitorCommand : CliktCommand(name = "repetitor") {
    override fun help(context: Context) = "Makes practice tracks for every voice of a choir piece from a MuseScore 4 score."

    /** Every command needs settings.yml, except the one that makes it. */
    override fun run() {
        if (currentContext.invokedSubcommand !is ConfigCommand) Settings.load()
    }
}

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
        echo("Sound profile:  ${score.soundProfile ?: "(none; no audiosettings.json)"}")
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
                !(config.partSoundProfile?.let(AudioSettings::isBasic) ?: track.isSoundFont) -> "(not a SoundFont; not changed)"
                else -> {
                    val inScore = track.sound?.name ?: if (track.isSoundFont) "default" else "not a SoundFont"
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

class RenderCommand : CliktCommand(name = "render") {
    override fun help(context: Context) = """
        Export a part file for every voice (that voice louder than the others) and a tutti file with all voices.

        Levels are relative to the mix saved in the score, so balance the voices in MuseScore's mixer first.
        The options for levels, dynamics, piano and beat are for the part files; the tutti file has its own
        settings under 'tutti:'. Only --speed and --sound-profile are for both.

        With several speeds, every file is made at each of them: Name-S1.mp3 at 100%, Name-S1_75pc.mp3 at 75%.

        The fragments in the settings of the score ('fragments:') get files of their own, e.g. Name-Fragment-S1.mp3.
        A fragment with 'onlyFor:' only gets the files in it, unless it is named with --fragment together with
        -p or --tutti-only.

        With --all, every score in the scores directory ('scoresDir' in settings.yml) is rendered to 'outputDir',
        or to the directory given with -o.
    """.trimIndent()

    private val scorePath by argument("SCORE", help = "The score; leave out with --all").path(mustExist = true, canBeDir = false).optional()
    private val outputDir by option("-o", "--output", help = "Output directory; default: 'outputDir' in settings.yml").path()
    private val all by option("--all", help = "Render every score (*.mscz) in the scores directory").flag()
    private val parts by option("-p", "--parts", help = "Only these voices (labels or names), e.g. -p S1,A; no tutti file").split(",")
        .default(emptyList())
    private val partsOnly by option("--parts-only", help = "Make only the part files, not the tutti file").flag()
    private val tuttiOnly by option("--tutti-only", help = "Make only the tutti file, not the part files").flag()
    private val fragmentNames by option(
        "--fragment",
        metavar = "NAME",
        help = "Make only this fragment, not the whole score; can be repeated"
    ).multiple()
    private val fragmentsOnly by option("--fragments-only", help = "Make only the fragments, not the whole score").flag()
    private val wholeOnly by option("--whole-only", help = "Make only the whole score, not the fragments").flag()
    private val speeds by speedOption("--speed", "Speed of all files, e.g. 75% or 0.75; repeat for several speeds")
    private val partSpeeds by speedOption("--part-speed", "Speed of the part files, instead of --speed; can be repeated")
    private val tuttiSpeeds by speedOption("--tutti-speed", "Speed of the tutti file, instead of --speed; can be repeated")
    private val partLeadIn by option("--part-lead-in-measures", help = "Measures added before the score in the part files").int()
    private val partLeadOut by option("--part-lead-out-measures", help = "Measures added after the score in the part files").int()
    private val tuttiLeadIn by option("--tutti-lead-in-measures", help = "Measures added before the score in the tutti file").int()
    private val tuttiLeadOut by option("--tutti-lead-out-measures", help = "Measures added after the score in the tutti file").int()
    private val partFill by option(
        "--part-fill-incomplete-measures", help = "Fill up a pickup and a short last measure in the part files: " +
                "only where measures are added (auto), or always"
    ).choice("auto", "always")
    private val tuttiFill by option(
        "--tutti-fill-incomplete-measures", help = "Fill up a pickup and a short last measure in the tutti file: " +
                "only where measures are added (auto), or always"
    ).choice("auto", "always")
    private val pan by option("--pan", help = "0..1: put the voice left and the other voices right").double()
    private val focusDb by option("--focus-db", help = "Gain of the practiced voice in dB").double()
    private val othersDb by option("--others-db", help = "Gain of the other voices in dB").double()
    private val accompanimentDb by option("--accompaniment-db", help = "Gain of piano, wood blocks etc. in dB").double()
    private val beat by option(help = "Add a beat track (wood blocks on every beat) to the part files, or not").switch(
        "--beat" to true,
        "--no-beat" to false
    )
    private val beatDb by option("--beat-db", help = "Gain of the beat track in dB").double()
    private val piano by option(help = "Add a piano that plays along with the practiced voice, or not").switch(
        "--piano" to true,
        "--no-piano" to false
    )
    private val pianoDb by option("--piano-db", help = "Gain of the play-along piano in dB").double()
    private val dynamicsRange by option("--dynamics-range", help = "Part files: move softer and louder dynamics to these levels, e.g. p-f")
    private val others by option(
        "--others", help = "Dynamics of the other voices in the file of a voice: as written, " +
                "following that voice, or capped at its level"
    ).choice("written", "follow", "cap")
    private val capLevels by option("--cap-levels", help = "With --others cap: how many levels the others may be louder").int()
    private val highNotesFrom by option(
        "--high-notes-from", help = "Part files: the other voices softer in measures where they sing this note or higher, " +
                "e.g. B4, and at least as loud as the voice; none: off"
    )
    private val highNotesLowerBy by option("--high-notes-lower-by", help = "With --high-notes-from: how many levels softer").int()
    private val highNotesNotBelow by option("--high-notes-not-below", help = "With --high-notes-from: not softer than this level, e.g. mp")
    private val pianoDynamics by option(help = "Play-along piano always mf, or with the dynamics of the voice")
        .switch("--piano-steady" to "steady", "--piano-written" to "written")
    private val scoreSounds by option("--score-sounds", help = "Use the sounds chosen in the score; ignore 'sounds' in the settings").flag()
    private val soundProfile by option(
        "--sound-profile", help = """Sound profile of all files: "MuseScore Basic", "MuseSounds", """ +
                """or "score" for the one of the score"""
    )
    private val partSoundProfile by option("--part-sound-profile", help = "Sound profile of the part files, instead of --sound-profile")
    private val tuttiSoundProfile by option("--tutti-sound-profile", help = "Sound profile of the tutti file, instead of --sound-profile")
    private val bitrate by option("-b", "--bitrate", help = "MP3 bitrate in kbps").int()
    private val museScorePath by option("--musescore", help = "MuseScore executable")
    private val workDir by option("--keep-temp", help = "Keep the temporary scores and MuseScore's log in this directory").path()
    private val dryRun by option("-n", "--dry-run", help = "Only show what would be made").flag()

    override fun run() {
        if (tuttiOnly && partsOnly) throw UsageError("Use either --parts-only or --tutti-only, not both")
        if (parts.any {
                it.equals(
                    PracticePlanner.TUTTI_LABEL,
                    true
                )
            }) throw UsageError("The tutti file is not a part; use --tutti-only instead of -p")
        if (tuttiOnly && parts.isNotEmpty()) throw UsageError("Use either --parts or --tutti-only, not both")
        if (wholeOnly && (fragmentsOnly || fragmentNames.isNotEmpty())) throw UsageError("Use either --whole-only or --fragment/--fragments-only, not both")
        if (all && fragmentNames.isNotEmpty()) throw UsageError("Use --fragment with one score; with --all, use --fragments-only")
        val settings = Settings.load().let { it.copy(musescore = museScorePath ?: it.musescore) }
        val out = outputDir ?: settings.outputPath
        echo("Output: ${out.toAbsolutePath().normalize()}")
        val single = scorePath
        if (!all) {
            if (single == null) throw UsageError("Give a SCORE, or use --all for every score in the scores directory")
            namingFragmentsFile(single) { renderScore(single, settings, out) }
            return
        }
        if (single != null) throw UsageError("Give no SCORE with --all; the scores come from 'scoresDir' in ${Settings.path()}")
        val scoresDir = settings.scoresPath
        if (!Files.isDirectory(scoresDir)) throw RepetitorException("Scores directory $scoresDir does not exist; set 'scoresDir' in ${Settings.path()}")
        val scores = Files.list(scoresDir).use { files ->
            files.filter { Files.isRegularFile(it) && it.name.endsWith(".mscz") && !it.name.startsWith(".") }.sorted().toList()
        }
        if (scores.isEmpty()) throw RepetitorException("No scores (*.mscz) in $scoresDir")
        echo("${scores.size} score(s) in $scoresDir")

        val failed = linkedMapOf<Path, String>()
        var skipped = 0
        for (score in scores) {
            echo()
            echo("== ${score.name}")
            try {
                if (!namingFragmentsFile(score) { renderScore(score, settings, out) }) skipped++
            } catch (e: Exception) { // e.g. a damaged score: go on with the others
                val why = (e as? RepetitorException)?.message ?: e.toString()
                echo(errorText(why), err = true)
                failed[score] = why
            }
        }
        echo()
        val done = scores.size - failed.size - skipped
        echo("${if (dryRun) "Checked" else "Rendered"} $done of ${scores.size} score(s)${if (skipped > 0) ", skipped $skipped" else ""}.")
        if (failed.isNotEmpty()) {
            throw RepetitorException("${failed.size} score(s) failed:\n" + failed.entries.joinToString("\n") { (score, why) -> "  ${score.name}: $why" })
        }
    }

    /**
     * Shows what will be made for [scorePath] and, unless --dry-run, makes it and keeps the settings used.
     *
     * @return false if the score was skipped: with --all, a score with one voice (--tutti-only) or without fragments to make (--fragments-only)
     */
    private fun renderScore(scorePath: Path, settings: Settings, out: Path): Boolean {
        val fromCommandLine = Config(
            bitrate = bitrate,
            scoreSounds = scoreSounds.takeIf { it },
            part = PartFileConfig(
                speeds = partSpeeds.ifEmpty { speeds }.ifEmpty { null },
                leadInMeasures = partLeadIn,
                leadOutMeasures = partLeadOut,
                fillIncompleteMeasures = partFill,
                soundProfile = partSoundProfile ?: soundProfile,
                mix = MixConfig(
                    focusDb = focusDb,
                    otherVoicesDb = othersDb,
                    accompanimentDb = accompanimentDb,
                    pan = pan,
                    beatDb = beatDb,
                    pianoDb = pianoDb
                ),
                dynamics = DynamicsConfig(
                    range = dynamicsRange,
                    others = others,
                    capLevels = capLevels,
                    highNotes = HighNotesConfig(highNotesFrom, highNotesLowerBy, highNotesNotBelow).takeIf { it != HighNotesConfig() },
                    piano = pianoDynamics
                ),
                piano = piano,
                beat = beat,
            ),
            tutti = TuttiFileConfig(
                speeds = tuttiSpeeds.ifEmpty { speeds }.ifEmpty { null },
                leadInMeasures = tuttiLeadIn,
                leadOutMeasures = tuttiLeadOut,
                fillIncompleteMeasures = tuttiFill,
                soundProfile = tuttiSoundProfile ?: soundProfile,
            ),
        )
        val ownConfig = Config.forScore(scorePath)
        val config = ownConfig.overriddenBy(fromCommandLine).copy(
            fragments = ownConfig.fragments?.map { it.overriddenBy(fromCommandLine) }, // as used, also for the settings kept
        )
        val fragments = chooseFragments(config.checkedFragments())
        val whole = wholeOnly || !fragmentsOnly && fragmentNames.isEmpty() && config.wholeScore != false
        if (!whole && fragments.isEmpty()) {
            if (!all) throw RepetitorException("No fragments in ${Config.scoreConfigPath(scorePath)}, so there is nothing to make")
            echo("Skipped: no fragments")
            return false
        }
        val original = Score.open(scorePath)
        if (all && tuttiOnly && PracticePlanner(config).voices(original).size == 1) {
            echo("Skipped: one voice, so there is no tutti file")
            return false
        }
        val asked = PracticePlanner.Selection(parts, parts = !tuttiOnly, tutti = !partsOnly && parts.isEmpty())
        val selections = fragments.map { it to PracticePlanner(config).select(original, it, asked) }
        val selectionOfWhole = if (whole) PracticePlanner(config).select(original, null, asked) else null
        if (selectionOfWhole == null && selections.all { (_, selection) -> selection == null }) {
            val where = if (whole) "neither the whole score nor a chosen fragment" else "no fragment"
            val why = "$where has the files asked for (see 'onlyFor' and 'overrides')"
            if (!all) throw RepetitorException("Nothing to make: $why")
            echo("Skipped: $why")
            return false
        }
        val score = PracticePlanner(config).prepare(original)
        val settingsOfWhole = describeSettings(config, original)
        settingsOfWhole.forEach(::echo)
        val variants = mutableListOf<Variant>()
        if (selectionOfWhole != null) variants += plan(config, score, null, selectionOfWhole, out)
        for ((fragment, selection) in selections) {
            echo("Fragment:    ${fragment.name}: ${fragment.describe()}${if (selection == null) "; skipped" else ""}")
            if (selection == null) continue
            val own = config.forFragment(fragment)
            (describeSettings(own, original) - settingsOfWhole.toSet()).forEach(::echo)
            variants += plan(own, PracticePlanner(own).prepare(original), fragment, selection, out)
        }
        if (dryRun) return true

        val museScore = this.museScore ?: MuseScore.locate(settings.museScorePath).also {
            this.museScore = it
            it.metronomeWarning()?.let { warning -> echo("Warning: $warning", err = true) }
        }
        val used = RenderRecord.settingsUsed(config, original)
        echo("Exporting ${variants.size} files with ${museScore.executable} ...")
        val start = System.nanoTime()
        val files = Renderer(museScore).render(score, variants, out, config.bitrate, workDir, progressLines)
        echo("Done in %.1f s.".format((System.nanoTime() - start) / 1e9))

        val now = OffsetDateTime.now()
        val header = RenderRecord.Header(now, commandLine, VERSION, museScore.executable, out.toAbsolutePath().normalize(), files)
        val record = RenderRecord.write(scorePath, RenderRecord.text(scorePath, used, header), now, settings.renderSettingsPath)
        echo("Settings used: $record")
        return true
    }

    /** A line for each file: the name when MuseScore starts on it, and the result when it is finished. */
    private val progressLines = object : ExportListener {
        override fun started(output: Path) = echo("Rendering ${output.name} ... ", trailingNewline = false)

        override fun finished(output: Path, success: Boolean) = echo(if (success) "DONE" else "FAILED")
    }

    private fun chooseFragments(fragments: List<FragmentConfig>): List<FragmentConfig> {
        if (wholeOnly) return emptyList()
        if (fragmentNames.isEmpty()) return fragments
        val unknown = fragmentNames.filter { name -> fragments.none { it.name!!.trim().equals(name.trim(), true) } }
        if (unknown.isNotEmpty()) {
            throw RepetitorException(
                "Unknown fragment(s): ${unknown.joinToString()}. Known: ${
                    fragments.joinToString { it.name!! }.ifEmpty { "none" }
                }"
            )
        }
        val chosen = fragments.filter { f -> fragmentNames.any { it.trim().equals(f.name!!.trim(), true) } }
        // both the fragment and its files are named on the command line: that goes before its onlyFor
        return if (parts.isNotEmpty() || tuttiOnly) chosen.map { it.copy(onlyFor = null) } else chosen
    }

    /** Plans the files in [selection] of [score], or of a [fragment] of it, and shows them. */
    private fun plan(config: Config, score: Score, fragment: FragmentConfig?, selection: PracticePlanner.Selection, out: Path): List<Variant> {
        val planner = PracticePlanner(config)
        val variants = planner.plan(score, only = selection.only, parts = selection.parts, tutti = selection.tutti, fragment = fragment)
        variants.flatMap { it.warnings }.distinct().forEach { echo("  Warning: $it") }
        val checked = mutableSetOf<String>() // the conflicts of a voice are the same at every speed
        for (v in variants) {
            echo("  %-10s %-28s -> %s".format(v.label, v.description, out.relativize(Renderer.outputFile(score, v, out))))
            if (!checked.add(v.label)) continue
            for (voice in v.voices) planner.conflicts(v.score ?: score, voice, fragment).forEach { echo("             may be drowned out in $it") }
        }
        return variants
    }

    /** The settings for the files, a line for each subject. */
    private fun describeSettings(config: Config, original: Score): List<String> {
        val planner = PracticePlanner(config)
        val levels = config.levels
        val tuttiLevels = config.tuttiLevels
        val ofScore = "${original.soundProfile ?: "MuseScore's default"} (from the score)"
        val pianoSkipReason = planner.pianoSkipReason(original)
        val beatSkipReason = planner.beatSkipReason(original)
        return listOf(
            "Part files:  voice %+.1f dB, other voices %+.1f dB, accompaniment %+.1f dB, pan %.2f; dynamics %s".format(
                levels.focusDb, levels.otherVoicesDb, levels.accompanimentDb, levels.pan, planner.dynamics.describe()
            ),
            "Tutti file:  accompaniment %+.1f dB; dynamics %s".format(tuttiLevels.accompanimentDb, planner.tuttiDynamics.describe()),
            "Speeds:      part files ${planner.speeds.joinToString()}; tutti file ${planner.tuttiSpeeds.joinToString()}",
            "Measures:    part files ${describeLead(planner.lead)}; tutti file ${describeLead(planner.tuttiLead)}",
            "Sounds:      part files ${config.partSoundProfile ?: ofScore}; tutti file ${config.tuttiSoundProfile ?: ofScore}",
            "Sections:    ${describeSections(planner.sections(original))}",
            if (pianoSkipReason == null) "Piano:       plays along, %+.1f dB".format(levels.pianoDb) else "Piano:       not added ($pianoSkipReason)",
            if (beatSkipReason == null) "Beat track:  ${describeBeat(config)}" else "Beat track:  not added ($beatSkipReason)",
        )
    }

    /** Found at the first score that is exported, then used for the others. */
    private var museScore: MuseScore? = null
}

class InitCommand : CliktCommand(name = "init") {
    override fun help(context: Context) = "Write a settings file next to the score (Name.repetitor.yml) with the parts found."
    private val scorePath by argument("SCORE").path(mustExist = true, canBeDir = false)
    private val force by option("-f", "--force", help = "Overwrite an existing settings file; what is in it is lost").flag()

    override fun run() {
        val target = Config.scoreConfigPath(scorePath)
        if (target.exists() && !force) throw RepetitorException("$target already exists; use --force to overwrite it")
        val text = ScoreConfigFile.text(Score.open(scorePath), Config.forAnyScore()) // not from an existing file: --force starts afresh
        Files.writeString(target, text)
        echo("Wrote $target")
    }
}

class ConfigCommand : CliktCommand(name = "config") {
    override fun help(context: Context) = "Show where the settings files are, and which MuseScore will be used."
    private val init by option(
        "--init",
        help = "Write settings.yml and score-defaults.yml with the defaults (asks before overwriting an existing file)"
    ).flag()

    override fun run() {
        val settingsPath = Settings.path()
        val defaultsPath = Config.defaultsPath()
        if (init) {
            write(settingsPath, Settings.initialText())
            write(defaultsPath, Config.DEFAULTS_TEXT)
        }
        val settings = Settings.load(settingsPath)
        echo("Settings:        $settingsPath")
        echo("Score defaults:  ${describeDefaultsFile()}")
        echo("Scores dir:      ${settings.scoresPath}")
        echo("Output dir:      ${settings.outputPath}")
        echo("Render settings: ${settings.renderSettingsPath}")
        val museScore = runCatching { MuseScore.locate(settings.museScorePath).executable.toString() }
        echo("MuseScore:       ${museScore.getOrElse { it.message }}")
        MuseScore.candidates().drop(1).forEach { echo("                 (also found: $it)") }
    }

    private fun describeDefaultsFile(): String {
        val path = Config.defaultsPath()
        return if (path.exists()) path.toString() else "$path (not present; using defaults)"
    }

    private fun write(path: Path, text: String) {
        if (path.exists() && !confirm("This will overwrite the existing file $path. Is this okay?")) {
            echo("Not changed: $path")
        } else {
            Files.createDirectories(path.parent)
            Files.writeString(path, text)
            echo("Wrote $path")
        }
    }
}

/** "the part files", "the tutti file" or "the part files and the tutti file". */
private fun beatFiles(config: Config): String =
    listOfNotNull("the part files".takeIf { config.beatInParts }, "the tutti file".takeIf { config.beatInTutti }).joinToString(" and ")

private fun describeBeat(config: Config): String = listOfNotNull(
    "part files %+.1f dB".format(config.levels.beatDb).takeIf { config.beatInParts },
    "tutti file %+.1f dB".format(config.tuttiLevels.beatDb).takeIf { config.beatInTutti },
).joinToString(", ")

/** "2 before, 1 after the score" or "none added", and whether incomplete measures are always filled up. */
private fun describeLead(lead: Lead): String =
    (if (lead.leadIn == 0 && lead.leadOut == 0) "none added" else "${lead.leadIn} before, ${lead.leadOut} after the score") +
            (if (lead.fill == FillMeasures.ALWAYS) ", incomplete ones filled up" else "")

/** An option for a speed that can be given more than once. */
private fun CliktCommand.speedOption(name: String, help: String) = option(name, help = help, metavar = "SPEED").convert {
    try {
        Speed.parse(it)
    } catch (e: RepetitorException) {
        fail(e.message!!)
    }
}.multiple()

/** Asks [question] until the answer is yes or no. No input (end of input, e.g. when not run from a terminal) counts as no. */
private fun CliktCommand.confirm(question: String): Boolean {
    while (true) {
        echo("$question [yes/no] ", trailingNewline = false)
        when (readlnOrNull()?.trim()?.lowercase()) {
            "yes", "y" -> return true
            "no", "n", null -> return false
            else -> echo("Please answer yes or no.")
        }
    }
}

/** "Soprano: measures 3-5 (p against Bass f); Alto: ..." for the voices that may be drowned out. */
private fun describeConflicts(planner: PracticePlanner, score: Score, voices: List<repetitor.core.Part>): String =
    voices.flatMap { planner.conflicts(score, it) }.joinToString("\n                ")

/** "sopranos 12 (Soprano -0.6 dB, Mezzo-soprano -0.6 dB), altos 8 (Alto -2.0 dB)". */
private fun describeSections(sections: List<Section>): String = sections.joinToString { s ->
    "%s %s (%s)".format(s.name, sizeText(s.size), s.voices.joinToString { "%s %+.1f dB".format(it.name, s.gainDb) })
}

/** The version from the jar's manifest; "dev" when run from the IDE. */
private val VERSION: String = RepetitorCommand::class.java.`package`?.implementationVersion ?: "dev"

/** The command as typed, for the comments in the render.yml. */
private var commandLine = "repetitor"

private fun shellQuote(arg: String): String =
    if (arg.isNotEmpty() && arg.all { it.isLetterOrDigit() || it in "-_./=,:+@%~" }) arg else "'" + arg.replace("'", "'\\''") + "'"

fun main(args: Array<String>) {
    commandLine = (listOf("repetitor") + args.map(::shellQuote)).joinToString(" ")
    val command = RepetitorCommand().subcommands(InfoCommand(), RenderCommand(), InitCommand(), ConfigCommand())
    try {
        command.parse(args)
    } catch (e: CliktError) {
        command.echoFormattedHelp(e)
        exitProcess(e.statusCode)
    } catch (e: RepetitorException) {
        System.err.println(errorText(e.message.orEmpty()))
        exitProcess(1)
    }
}
