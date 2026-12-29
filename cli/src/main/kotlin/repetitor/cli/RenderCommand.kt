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
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.options.transformAll
import com.github.ajalt.clikt.parameters.types.path
import java.nio.file.Files
import java.nio.file.Path
import java.time.OffsetDateTime
import kotlin.io.path.name
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.FragmentConfig
import repetitor.core.config.Settings
import repetitor.core.config.TuttiFileConfig
import repetitor.core.config.namingFragmentsFile
import repetitor.core.musescore.ExportListener
import repetitor.core.musescore.MuseScore
import repetitor.core.musescore.SoundFonts
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.planning.Variant
import repetitor.core.render.RenderRecord
import repetitor.core.render.Renderer
import repetitor.core.score.Score

class RenderCommand : CliktCommand(name = "render") {
    override fun help(context: Context) = """
        Export a part file for every voice (that voice louder than the others) and a tutti file with all voices.

        Levels are relative to the mix saved in the score, so balance the voices in MuseScore's mixer first.
        The options for levels, dynamics, piano and beat are for the part files; the tutti file has its own
        settings under 'tutti:'. Only --speed and --sound-font are for both.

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
    private val parts by option(
        "-p",
        "--parts",
        help = "Only these voices (labels or names), e.g. -p S1,A; no tutti file; can be repeated"
    ).split(",").transformAll { it.flatten() }
    private val partsOnly by option("--parts-only", help = "Make only the part files, not the tutti file").flag()
    private val tuttiOnly by option("--tutti-only", help = "Make only the tutti file, not the part files").flag()
    private val fragmentNames by option(
        "--fragment",
        metavar = "NAME",
        help = "Make only this fragment, not the whole score; can be repeated"
    ).multiple()
    private val fragmentsOnly by option("--fragments-only", help = "Make only the fragments, not the whole score").flag()
    private val wholeOnly by option("--whole-only", help = "Make only the whole score, not the fragments").flag()
    private val settingOptions by SettingOptions()
    private val museScorePath by option("--musescore", help = "MuseScore executable")
    private val workDir by option("--keep-temp", help = "Keep the temporary scores and MuseScore's log in this directory").path()
    private val dryRun by option("-n", "--dry-run", help = "Only show what would be made").flag()

    override fun run() {
        checkOptions()
        val settings = Settings.load().let { it.copy(musescore = museScorePath ?: it.musescore) }
        val out = outputDir ?: settings.outputPath
        echo("Output: ${out.toAbsolutePath().normalize()}")
        if (all) renderAll(settings, out) else renderOne(settings, out)
    }

    /** Stops when options are combined that exclude each other. */
    private fun checkOptions() {
        if (tuttiOnly && partsOnly) throw UsageError("Use either --parts-only or --tutti-only, not both")
        if (parts.any { it.equals(TuttiFileConfig.LABEL, true) }) {
            throw UsageError("The tutti file is not a part; use --tutti-only instead of -p")
        }
        if (tuttiOnly && parts.isNotEmpty()) throw UsageError("Use either --parts or --tutti-only, not both")
        if (wholeOnly && (fragmentsOnly || fragmentNames.isNotEmpty())) {
            throw UsageError("Use either --whole-only or --fragment/--fragments-only, not both")
        }
        if (all && fragmentNames.isNotEmpty()) throw UsageError("Use --fragment with one score; with --all, use --fragments-only")
    }

    private fun renderOne(settings: Settings, out: Path) {
        val score = scorePath ?: throw UsageError("Give a SCORE, or use --all for every score in the scores directory")
        namingFragmentsFile(score) { renderScore(score, settings, out) }
    }

    /** Renders every score in the scores directory. When one fails, it goes on with the others, and fails at the end. */
    private fun renderAll(settings: Settings, out: Path) {
        if (scorePath != null) throw UsageError("Give no SCORE with --all; the scores come from 'scoresDir' in ${Settings.path()}")
        val scores = findScores(settings.scoresPath)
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

    private fun findScores(scoresDir: Path): List<Path> {
        if (!Files.isDirectory(scoresDir)) throw RepetitorException("Scores directory $scoresDir does not exist; set 'scoresDir' in ${Settings.path()}")
        val scores = Files.list(scoresDir).use { files ->
            files.filter { Files.isRegularFile(it) && it.name.endsWith(".mscz") && !it.name.startsWith(".") }.sorted().toList()
        }
        if (scores.isEmpty()) throw RepetitorException("No scores (*.mscz) in $scoresDir")
        echo("${scores.size} score(s) in $scoresDir")
        return scores
    }

    /**
     * Shows what will be made for [scorePath] and, unless --dry-run, makes it and keeps the settings used.
     *
     * @return false if the score was skipped: with --all, a score with one voice (--tutti-only) or without fragments to make (--fragments-only)
     */
    private fun renderScore(scorePath: Path, settings: Settings, out: Path): Boolean {
        val config = configFor(scorePath)
        val fragments = chooseFragments(config.checkedFragments())
        val whole = wholeOnly || !fragmentsOnly && fragmentNames.isEmpty() && config.wholeScore != false
        if (!whole && fragments.isEmpty()) {
            return skip("no fragments", "No fragments in ${ConfigFiles.scoreConfigPath(scorePath)}, so there is nothing to make")
        }
        SoundFonts.check(config.soundFontName)
        val original = Score.open(scorePath)
        if (all && tuttiOnly && PracticeFilePlanner(config).voices(original).size == 1) {
            return skip("one voice, so there is no tutti file")
        }
        val chosen = chooseFiles(config, original, whole, fragments)
        if (chosen.isEmpty) {
            val where = if (whole) "neither the whole score nor a chosen fragment" else "no fragment"
            val why = "$where has the files asked for (see 'onlyFor' and 'overrides')"
            return skip(why, "Nothing to make: $why")
        }
        val score = PracticeFilePlanner(config).prepare(original)
        val variants = planAll(config, original, score, chosen, out)
        if (!dryRun) {
            val museScore = findMuseScore(settings)
            val used = RenderRecord.settingsUsed(config, original)
            val files = export(museScore, config, score, variants, out)
            keepSettings(scorePath, settings, used, museScore, out, files)
        }
        return true
    }

    /** The settings for [scorePath], with those of the command line over them, also in the fragments. */
    private fun configFor(scorePath: Path): Config {
        val fromCommandLine = settingOptions.toConfig()
        val ownConfig = ConfigFiles.forScore(scorePath)
        return ownConfig.overriddenBy(fromCommandLine).copy(
            fragments = ownConfig.fragments?.map { it.overriddenBy(fromCommandLine) }, // as used, also for the settings kept
        )
    }

    /** With --all, says [why] a score is skipped, and returns false; with one score, that is the [error]. */
    private fun skip(why: String, error: String = why): Boolean {
        if (!all) throw RepetitorException(error)
        echo("Skipped: $why")
        return false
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

    /** The files to make of the whole score and of each fragment; null where there are none. */
    private class ChosenFiles(
        val ofWhole: PracticeFilePlanner.Selection?,
        val ofFragments: List<Pair<FragmentConfig, PracticeFilePlanner.Selection?>>
    ) {
        val isEmpty: Boolean get() = ofWhole == null && ofFragments.all { (_, selection) -> selection == null }
    }

    private fun chooseFiles(config: Config, original: Score, whole: Boolean, fragments: List<FragmentConfig>): ChosenFiles {
        val planner = PracticeFilePlanner(config)
        val asked = PracticeFilePlanner.Selection(parts, parts = !tuttiOnly, tutti = !partsOnly && parts.isEmpty())
        val ofFragments = fragments.map { it to planner.select(original, it, asked) }
        return ChosenFiles(if (whole) planner.select(original, null, asked) else null, ofFragments)
    }

    /**
     * Plans the [chosen] files, and shows them with their settings.
     *
     * @param score [original] with the parts that are added to it
     */
    private fun planAll(config: Config, original: Score, score: Score, chosen: ChosenFiles, out: Path): List<Variant> {
        val settingsOfWhole = describeSettings(config, original)
        settingsOfWhole.forEach(::echo)
        val variants = mutableListOf<Variant>()
        if (chosen.ofWhole != null) variants += plan(config, score, null, chosen.ofWhole, out)
        for ((fragment, selection) in chosen.ofFragments) {
            echo("Fragment:    ${fragment.name}: ${fragment.describe()}${if (selection == null) "; skipped" else ""}")
            if (selection == null) continue
            val own = config.forFragment(fragment)
            (describeSettings(own, original) - settingsOfWhole.toSet()).forEach(::echo)
            variants += plan(own, PracticeFilePlanner(own).prepare(original), fragment, selection, out)
        }
        return variants
    }

    /** Plans the files in [selection] of [score], or of a [fragment] of it, and shows them. */
    private fun plan(config: Config, score: Score, fragment: FragmentConfig?, selection: PracticeFilePlanner.Selection, out: Path): List<Variant> {
        val planner = PracticeFilePlanner(config)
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
        val planner = PracticeFilePlanner(config)
        val levels = config.levels
        val tuttiLevels = config.tuttiLevels
        val pianoSkipReason = planner.pianoSkipReason(original)
        val beatSkipReason = planner.beatSkipReason(original)
        return listOf(
            "Part files:  voice %+.1f dB, other voices %+.1f dB, accompaniment %+.1f dB, pan %.2f; dynamics %s".format(
                levels.focusDb, levels.otherVoicesDb, levels.accompanimentDb, levels.pan, planner.dynamics.describe()
            ),
            "Tutti file:  accompaniment %+.1f dB; dynamics %s".format(tuttiLevels.accompanimentDb, planner.tuttiDynamics.describe()),
            "Speeds:      part files ${planner.speeds.joinToString()}; tutti file ${planner.tuttiSpeeds.joinToString()}",
            "Measures:    part files ${describeLead(planner.lead)}; tutti file ${describeLead(planner.tuttiLead)}",
            "SoundFont:   ${config.soundFontName}",
            "Sections:    ${describeSections(planner.sections(original))}",
            if (pianoSkipReason == null) "Piano:       plays along, %+.1f dB".format(levels.pianoDb) else "Piano:       not added ($pianoSkipReason)",
            if (beatSkipReason == null) "Beat track:  ${describeBeat(config)}" else "Beat track:  not added ($beatSkipReason)",
        )
    }

    /** Searches MuseScore for the first score, and warns about its metronome then. */
    private fun findMuseScore(settings: Settings): MuseScore = museScore ?: MuseScore.locate(settings.museScorePath).also {
        museScore = it
        it.metronomeWarning()?.let { warning -> echo("Warning: $warning", err = true) }
    }

    private fun export(museScore: MuseScore, config: Config, score: Score, variants: List<Variant>, out: Path): List<Path> {
        echo("Exporting ${variants.size} files with ${museScore.executable} ...")
        val start = System.nanoTime()
        val files = Renderer(museScore).render(score, variants, out, config.soundFontName, config.bitrate, workDir, progressLines)
        echo("Done in %.1f s.".format((System.nanoTime() - start) / 1e9))
        return files
    }

    /** Keeps the settings [used] for the [files] of a score; see [RenderRecord]. */
    private fun keepSettings(scorePath: Path, settings: Settings, used: Config, museScore: MuseScore, out: Path, files: List<Path>) {
        val now = OffsetDateTime.now()
        val header = RenderRecord.Header(now, commandLine, VERSION, museScore.executable, out.toAbsolutePath().normalize(), files)
        val record = RenderRecord.write(scorePath, RenderRecord.text(scorePath, used, header), now, settings.renderSettingsPath)
        echo("Settings used: $record")
    }

    /** A line for each file: the name when MuseScore starts on it, and the result when it is finished. */
    private val progressLines = object : ExportListener {
        override fun started(output: Path) = echo("Rendering ${output.name} ... ", trailingNewline = false)

        override fun finished(output: Path, success: Boolean) = echo(if (success) "DONE" else "FAILED")
    }

    /** Found at the first score that is exported, then used for the others. */
    private var museScore: MuseScore? = null
}
