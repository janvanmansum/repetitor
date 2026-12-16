package repetitor.cli

import repetitor.core.RepetitorException
import repetitor.core.PartFileConfig
import repetitor.core.BeatTrack
import repetitor.core.Config
import repetitor.core.DynamicsConfig
import repetitor.core.MixConfig
import repetitor.core.MuseScore
import repetitor.core.PracticePlanner
import repetitor.core.RenderRecord
import repetitor.core.Renderer
import repetitor.core.Role
import repetitor.core.Score
import repetitor.core.Section
import repetitor.core.Settings
import repetitor.core.Sound
import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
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

class RepetitorCommand : CliktCommand(name = "repetitor") {
    override fun help(context: Context) = "Makes practice tracks for every voice of a choir piece from a MuseScore 4 score."
    override fun run() = Unit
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
        echo("%-4s  %-20s  %-13s  %-6s  %-18s  %8s  %7s  %-36s  %s".format("Id", "Name", "Role", "Label", "Section", "Volume", "Balance", "Sound", "Mixer"))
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
                !track.isSoundFont -> "(not a SoundFont; not changed)"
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
        echo("Piano:          ${if (pianoSkipReason == null) "added for ${planner.voices(score).joinToString { it.name }}" else "not added: $pianoSkipReason"}")
        echo("Dynamics:       ${describeConflicts(planner, score, planner.voices(score)).ifEmpty { "no voice is 2 or more levels softer than another" }}")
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
        settings under 'tutti:'.

        With --all, every score in the project directory ('projectDir' in settings.yml) is rendered to 'outputDir',
        or to the directory given with -o.
    """.trimIndent()

    private val scorePath by argument("SCORE", help = "The score; leave out with --all").path(mustExist = true, canBeDir = false).optional()
    private val outputDirArgument by argument("OUTPUT_DIR", help = "Same as -o").path().optional()
    private val outputDirOption by option("-o", "--output", help = "Output directory; default: 'outputDir' in settings.yml, " +
        "else the current directory").path()
    private val all by option("--all", help = "Render every score (*.mscz) in the project directory").flag()
    private val parts by option("-p", "--parts", help = "Only these voices (labels or names), e.g. -p S1,A; " +
        "'tutti' for the tutti file").split(",").default(emptyList())
    private val noTutti by option("--no-tutti", help = "Don't make the tutti file (unless -p asks for it)").flag()
    private val tutti by option("--tutti", help = "Make the tutti file also when using --parts").flag()
    private val pan by option("--pan", help = "0..1: put the voice left and the other voices right").double()
    private val focusDb by option("--focus-db", help = "Gain of the practised voice in dB").double()
    private val othersDb by option("--others-db", help = "Gain of the other voices in dB").double()
    private val accompanimentDb by option("--accompaniment-db", help = "Gain of piano, wood blocks etc. in dB").double()
    private val beat by option(help = "Add a beat track (wood blocks on every beat) to the part files, or not").switch("--beat" to true, "--no-beat" to false)
    private val beatDb by option("--beat-db", help = "Gain of the beat track in dB").double()
    private val piano by option(help = "Add a piano that plays along with the practised voice, or not").switch("--piano" to true, "--no-piano" to false)
    private val pianoDb by option("--piano-db", help = "Gain of the play-along piano in dB").double()
    private val dynamicsRange by option("--dynamics-range", help = "Part files: move softer and louder dynamics to these levels, e.g. p-f")
    private val others by option("--others", help = "Dynamics of the other voices in the file of a voice: as written, " +
        "following that voice, or capped at its level").choice("written", "follow", "cap")
    private val capLevels by option("--cap-levels", help = "With --others cap: how many levels the others may be louder").int()
    private val pianoDynamics by option(help = "Play-along piano always mf, or with the dynamics of the voice")
        .switch("--piano-steady" to "steady", "--piano-written" to "written")
    private val scoreSounds by option("--score-sounds", help = "Use the sounds chosen in the score; ignore 'sounds' in the settings").flag()
    private val soundProfile by option("--sound-profile", help = "\"MuseScore Basic\" or \"MuseSounds\"")
    private val bitrate by option("-b", "--bitrate", help = "MP3 bitrate in kbps").int()
    private val museScorePath by option("--musescore", help = "MuseScore executable")
    private val workDir by option("--keep-temp", help = "Keep the temporary scores and MuseScore's log in this directory").path()
    private val dryRun by option("-n", "--dry-run", help = "Only show what would be made").flag()

    override fun run() {
        val settings = Settings.load().overriddenBy(Settings(musescore = museScorePath))
        if (outputDirArgument != null && outputDirOption != null) throw UsageError("Give the output directory once: as OUTPUT_DIR or with -o")
        val out = outputDirOption ?: outputDirArgument ?: settings.outputPath ?: Path("")
        echo("Output: ${out.toAbsolutePath().normalize()}")
        val single = scorePath
        if (!all) {
            if (single == null) throw UsageError("Give a SCORE, or use --all for every score in the project directory")
            renderScore(single, settings, out)
            return
        }
        if (single != null) throw UsageError("Give no SCORE with --all; the scores come from 'projectDir' in ${Settings.path()}")
        val project = settings.projectPath ?: throw RepetitorException("--all needs 'projectDir' in ${Settings.path()}")
        if (!Files.isDirectory(project)) throw RepetitorException("Project directory $project does not exist")
        val scores = Files.list(project).use { files ->
            files.filter { Files.isRegularFile(it) && it.name.endsWith(".mscz") && !it.name.startsWith(".") }.sorted().toList()
        }
        if (scores.isEmpty()) throw RepetitorException("No scores (*.mscz) in $project")
        echo("${scores.size} score(s) in $project")

        val failed = linkedMapOf<Path, String>()
        for (score in scores) {
            echo()
            echo("== ${score.name}")
            try {
                renderScore(score, settings, out)
            } catch (e: Exception) { // e.g. a damaged score: go on with the others
                val why = (e as? RepetitorException)?.message ?: e.toString()
                echo("Error: $why", err = true)
                failed[score] = why
            }
        }
        echo()
        val done = scores.size - failed.size
        echo("${if (dryRun) "Checked" else "Rendered"} $done of ${scores.size} score(s).")
        if (failed.isNotEmpty()) {
            throw RepetitorException("${failed.size} score(s) failed:\n" + failed.entries.joinToString("\n") { (score, why) -> "  ${score.name}: $why" })
        }
    }

    /** Shows what will be made for [scorePath] and, unless --dry-run, makes it and writes its render.yml. */
    private fun renderScore(scorePath: Path, settings: Settings, out: Path) {
        val fromCommandLine = Config(
            soundProfile = soundProfile,
            bitrate = bitrate,
            scoreSounds = scoreSounds.takeIf { it },
            part = PartFileConfig(
                mix = MixConfig(focusDb = focusDb, otherVoicesDb = othersDb, accompanimentDb = accompanimentDb, pan = pan, beatDb = beatDb, pianoDb = pianoDb),
                dynamics = DynamicsConfig(range = dynamicsRange, others = others, capLevels = capLevels, piano = pianoDynamics),
                piano = piano,
                beat = beat,
            ),
        )
        val config = Config.forScore(scorePath).overriddenBy(fromCommandLine)
        val planner = PracticePlanner(config)
        val original = Score.open(scorePath)
        val score = planner.prepare(original)
        val variants = planner.plan(score, only = parts, tutti = !noTutti && (parts.isEmpty() || tutti))
        val levels = config.levels
        val tuttiLevels = config.tuttiLevels
        echo("Part files:  voice %+.1f dB, other voices %+.1f dB, accompaniment %+.1f dB, pan %.2f; dynamics %s".format(
            levels.focusDb, levels.otherVoicesDb, levels.accompanimentDb, levels.pan, planner.dynamics.describe()))
        echo("Tutti file:  accompaniment %+.1f dB; dynamics %s".format(tuttiLevels.accompanimentDb, planner.tuttiDynamics.describe()))
        echo("Sections:    ${describeSections(planner.sections(score))}")
        val pianoSkipReason = planner.pianoSkipReason(original)
        echo(if (pianoSkipReason == null) "Piano:       plays along, %+.1f dB".format(levels.pianoDb) else "Piano:       not added ($pianoSkipReason)")
        val beatSkipReason = planner.beatSkipReason(original)
        echo(if (beatSkipReason == null) "Beat track:  ${describeBeat(config)}" else "Beat track:  not added ($beatSkipReason)")
        for (v in variants) {
            echo("  %-10s %-28s -> %s".format(v.label, v.description, Renderer.outputFile(score, v, out)))
            v.voice?.let { voice -> planner.conflicts(v.score ?: score, voice).forEach { echo("             may be drowned out in $it") } }
        }
        if (dryRun) return

        val museScore = this.museScore ?: MuseScore.locate(settings.musescore).also {
            this.museScore = it
            it.metronomeWarning()?.let { warning -> echo("Warning: $warning", err = true) }
        }
        val used = RenderRecord.settingsUsed(config, original)
        echo("Exporting ${variants.size} files with ${museScore.executable} ...")
        val start = System.nanoTime()
        val files = Renderer(museScore).render(score, variants, out, config.soundProfile, config.bitrate, workDir)
        echo("Done in %.1f s.".format((System.nanoTime() - start) / 1e9))

        val header = RenderRecord.Header(OffsetDateTime.now(), commandLine, VERSION, museScore.executable, out.toAbsolutePath().normalize(), files)
        val archived = RenderRecord.write(scorePath, RenderRecord.text(scorePath, used, header), settings.historyPath(scorePath))
        echo("Settings used: ${RenderRecord.path(scorePath)}${archived?.let { " (previous one: $it)" } ?: ""}")
    }

    /** Found at the first score that is exported, then used for the others. */
    private var museScore: MuseScore? = null
}

class InitCommand : CliktCommand(name = "init") {
    override fun help(context: Context) = "Write a settings file next to the score (Name.repetitor.yml) with the parts found."
    private val scorePath by argument("SCORE").path(mustExist = true, canBeDir = false)
    private val force by option("-f", "--force", help = "Overwrite an existing settings file").flag()

    override fun run() {
        val target = Config.scoreConfigPath(scorePath)
        if (target.exists() && !force) throw RepetitorException("$target already exists; use --force to overwrite it")
        val score = Score.open(scorePath)
        val planner = PracticePlanner(Config.forScore(scorePath))
        val voices = planner.voices(score)
        val others = score.parts.filter { planner.role(it) != Role.VOICE }

        val text = buildString {
            appendLine("# repetitor settings for ${scorePath.name}. These override ${Config.defaultsFile()}.")
            appendLine()
            appendLine("# Parts that get their own practice file.")
            appendLine("voices:")
            voices.forEach { appendLine("  - ${quote(it.name)}") }
            appendLine()
            appendLine("# Label per voice, used in the file names. Labels must be unique.")
            appendLine("labels:")
            voices.forEach { appendLine("  ${quote(it.name)}: ${quote(planner.label(it))}") }
            appendLine()
            appendSections(planner.sectionsForInit(score))
            appendLine("# Sound per part: a General MIDI name (\"Voice Oohs\", \"Choir Aahs\", ...), a number from 0 to 127,")
            appendLine("# or \"score\" for the sound chosen in the score. Only for the \"MuseScore Basic\" sound profile.")
            appendLine("# These are the current values; uncomment to change them for this score only.")
            appendLine("# sounds:")
            score.parts.filter { planner.role(it) == Role.VOICE || planner.role(it) == Role.ACCOMPANIMENT }.forEach { part ->
                appendLine("#   ${quote(part.name)}: ${quote(planner.sound(part)?.name ?: Sound.SCORE)}")
            }
            appendLine()
            appendLine("# Parts to mute in every file. Other parts: ${others.joinToString { it.name }.ifEmpty { "none" }}")
            appendLine("skip: []")
            appendLine()
            appendLine("# The part files, the tutti file and the beat track. These are the current values; uncomment to")
            appendLine("# change them for this score only.")
            appendFileSettings(Config.forScore(scorePath), "# ")
        }
        Files.writeString(target, text)
        echo("Wrote $target")
    }
}

class ConfigCommand : CliktCommand(name = "config") {
    override fun help(context: Context) = "Show where the settings files are, and which MuseScore will be used."
    private val init by option("--init", help = "Write settings.yml and score-defaults.yml with the defaults (asks before overwriting an existing file)").flag()

    override fun run() {
        val settingsPath = Settings.path()
        val defaultsPath = Config.defaultsPath()
        if (init) {
            write(settingsPath, defaultSettings())
            write(defaultsPath, defaultScoreDefaults())
        }
        val settings = Settings.load(settingsPath)
        echo("Settings:        $settingsPath${if (settingsPath.exists()) "" else " (not present; using defaults)"}")
        echo("Score defaults:  ${describeDefaultsFile()}")
        echo("Project dir:     ${settings.projectPath ?: "(not set)"}")
        echo("Output dir:      ${settings.outputPath ?: "(not set; the current directory)"}")
        echo("History dir:     ${describeHistoryDir(settings)}")
        val museScore = runCatching { MuseScore.locate(settings.musescore).executable.toString() }
        echo("MuseScore:       ${museScore.getOrElse { it.message }}")
        MuseScore.candidates().drop(1).forEach { echo("                 (also found: $it)") }
    }

    private fun describeHistoryDir(settings: Settings): String {
        val dir = settings.historyDir ?: return "(not set; history/ next to each score)"
        val example = Path("score.mscz").toAbsolutePath()
        val path = settings.historyPath(example)
        return if (path.startsWith(example.parent) && settings.projectPath == null) "$dir/ next to each score" else path.toString()
    }

    private fun describeDefaultsFile(): String {
        val path = Config.defaultsPath()
        val legacy = Config.legacyDefaultsPath()
        return when {
            Config.defaultsFile() == legacy -> "$legacy (old name; rename it to ${path.name})"
            path.exists() && legacy.exists() -> "$path ($legacy is no longer read)"
            path.exists() -> path.toString()
            else -> "$path (not present; using defaults)"
        }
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

    private fun defaultSettings(): String = buildString {
        appendLine("# Settings of repetitor itself. The defaults for scores are in ${Config.defaultsPath().name}.")
        appendLine()
        appendLine("# MuseScore executable; found automatically when not set.")
        appendLine("# musescore: /opt/musescore/MuseScore-Studio.AppImage")
        appendLine()
        appendLine("# The directory with your scores. A relative outputDir is taken relative to it.")
        appendLine("# projectDir: ~/Koor")
        appendLine()
        appendLine("# Where 'repetitor render' puts the MP3s when no output directory is given; the current directory")
        appendLine("# when not set. Every file name starts with the name of the score, so one directory for all scores works.")
        appendLine("# outputDir: mp3")
        appendLine()
        appendLine("# Where an earlier Name.render.yml goes before a new render, named after the score and the time it was")
        appendLine("# rendered. A relative path is taken relative to projectDir, or else to the directory of the score.")
        appendLine("# \"history\" next to each score when not set.")
        appendLine("# historyDir: _history")
    }

    private fun defaultScoreDefaults(): String = buildString {
        appendLine("# Defaults for every score. A Name.repetitor.yml next to a score overrides these for that score.")
        appendLine("# Settings of repetitor itself (MuseScore, directories) are in ${Settings.path().name}.")
        appendLine()
        appendLine("# \"MuseScore Basic\" or \"MuseSounds\"; the score's own sound profile when not set.")
        appendLine("# soundProfile: MuseSounds")
        appendLine()
        appendLine("# MP3 bitrate in kbps (MuseScore's default is 128).")
        appendLine("# bitrate: 192")
        appendLine()
        appendFileSettings(Config.DEFAULTS, "")
        appendLine()
        appendLine("# Sound per part: a General MIDI name, a number from 0 to 127, or \"score\" for the sound chosen in the")
        appendLine("# score. Only for the \"MuseScore Basic\" sound profile. Use --score-sounds to ignore these for one run.")
        appendLine("sounds:")
        Config.DEFAULT_SOUNDS.forEach { (name, sound) -> appendLine("  ${quote(name)}: ${quote(sound)}") }
        appendLine()
        appendLine("# Sections of the choir: the voices that sing in each, and its size (number of singers or a percentage;")
        appendLine("# only the ratio counts). A section with several voices is shared out among them, so a split section is")
        appendLine("# not louder. Every voice must be in exactly one section. The practised voice itself is not changed.")
        appendLine("sections:")
        Config.DEFAULT_SECTIONS.forEach { (name, section) ->
            appendLine("  $name:")
            appendLine("    size: ${sizeText(section.size!!)}")
            appendLine("    voices:")
            section.voices.forEach { appendLine("      - ${quote(it)}") }
        }
        appendLine()
        appendLine("# Labels used in file names; parts not listed are abbreviated (\"Soprano 2\" -> \"S2\").")
        appendLine("labels:")
        Config.DEFAULT_LABELS.forEach { (name, label) -> appendLine("  ${quote(name)}: ${quote(label)}") }
    }
}

/**
 * The part:, tutti: and beat: settings with the values of [config], each line starting with [prefix] ("# " to write
 * them as comments).
 */
private fun StringBuilder.appendFileSettings(config: Config, prefix: String) {
    val m = config.levels
    val d = config.part?.dynamics
    val t = config.tuttiLevels
    fun yesNo(b: Boolean) = if (b) "yes" else "no"
    /** A line with the comment at a fixed column, so that the comments line up. */
    fun line(text: String, comment: String? = null) =
        appendLine(prefix + if (comment == null) text else text.padEnd(28) + "# " + comment)
    line("part:", "the part files: one for each voice, that voice louder than the others")
    line("  mix:", "levels in dB, relative to the mixer settings saved in the score")
    line("    focusDb: ${m.focusDb}", "the voice the file is for")
    line("    otherVoicesDb: ${m.otherVoicesDb}", "the other voices")
    line("    accompanimentDb: ${m.accompanimentDb}", "piano, wood blocks, ... of the score")
    line("    pan: ${m.pan}", "0..1: the voice to the left, the others to the right")
    line("    beatDb: ${m.beatDb}", "the beat track, if added")
    line("    pianoDb: ${m.pianoDb}", "the play-along piano, if added")
    line("  dynamics:", "so that the voice is not drowned out; 'repetitor info' shows where it may be")
    line("    range: ${d?.range ?: "written"}", "or e.g. p-f: softer and louder markings become p and f")
    line("    others: ${d?.others ?: "written"}", "written | follow | cap: the other voices")
    line("    capLevels: ${d?.capLevels ?: 0}", "with cap: how many levels the others may be louder than the voice")
    line("    piano: ${d?.piano ?: "written"}", "written | steady: the play-along piano always mf")
    line("  piano: ${yesNo(config.pianoEnabled)}", "a piano that plays along with the voice")
    line("  beat: ${yesNo(config.beatInParts)}", "wood blocks on every beat")
    appendLine()
    line("tutti:", "the tutti file: all voices, as balanced in the score and by the sections")
    line("  mix:")
    line("    accompanimentDb: ${t.accompanimentDb}", "piano, wood blocks, ... of the score")
    line("    beatDb: ${t.beatDb}", "the beat track, if added")
    line("  dynamics:")
    line("    range: ${config.tutti?.dynamics?.range ?: "written"}", "or e.g. p-f")
    line("  beat: ${yesNo(config.beatInTutti)}")
    appendLine()
    line("beat:", "the beat track: high on 1, accents on the main beats, from the time")
    line("  groups:", "signatures; not added to a score that has its own wood blocks")
    if (config.beatGroups.isEmpty()) line("    # \"7/8\": \"3+2+2\"", "defaults: 4/4 = 2+2, 6/8 = 3+3, 5/8 = 3+2, 7/8 = 2+2+3")
    config.beatGroups.forEach { (meter, groups) -> line("    ${quote(meter)}: ${quote(groups)}") }
}

/** "the part files", "the tutti file" or "the part files and the tutti file". */
private fun beatFiles(config: Config): String =
    listOfNotNull("the part files".takeIf { config.beatInParts }, "the tutti file".takeIf { config.beatInTutti }).joinToString(" and ")

private fun describeBeat(config: Config): String = listOfNotNull(
    "part files %+.1f dB".format(config.levels.beatDb).takeIf { config.beatInParts },
    "tutti file %+.1f dB".format(config.tuttiLevels.beatDb).takeIf { config.beatInTutti },
).joinToString(", ")

/**
 * The sections for the settings file of a score: written as comments when every voice is in a section already
 * (so the global sizes keep counting), else written out, with a section of its own for each missing voice.
 */
private fun StringBuilder.appendSections(sections: Pair<Map<String, repetitor.core.SectionConfig>, Boolean>) {
    val (byName, complete) = sections
    val c = if (complete) "# " else ""
    appendLine("# Sections of the choir: the voices in each and its size (only the ratio of the sizes counts). A section")
    appendLine("# with several voices is shared out among them. Every voice must be in exactly one section.")
    if (complete) appendLine("# These are the current values; uncomment to change them for this score only.")
    else appendLine("# Some voices were in no section; each got a section of its own below. Check the sizes.")
    appendLine("${c}sections:")
    byName.forEach { (name, section) ->
        appendLine("$c  $name:")
        appendLine("$c    size: ${sizeText(section.size ?: 1.0)}")
        appendLine("$c    voices:")
        section.voices.forEach { appendLine("$c      - ${quote(it)}") }
    }
    appendLine()
}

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

private fun sizeText(size: Double): String = if (size == Math.floor(size)) size.toLong().toString() else size.toString()

private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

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
        System.err.println("Error: ${e.message}")
        exitProcess(1)
    }
}
