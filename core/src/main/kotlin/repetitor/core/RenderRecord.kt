package repetitor.core

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator.Feature as YamlFeature
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper
import com.fasterxml.jackson.module.kotlin.KotlinModule
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.readText

/**
 * The settings a score was rendered with, kept next to the score as Name.render.yml. It is in the format of
 * Name.repetitor.yml with every value filled in, so renaming it starts from the last render. What is not a setting
 * (when, the command line, the files made) is in comments at the top. An earlier Name.render.yml with other settings
 * is first copied to a history directory (see [Settings.historyPath]).
 */
object RenderRecord {
    /** What goes in the comments at the top. */
    data class Header(
        val rendered: OffsetDateTime,
        val commandLine: String,
        val repetitorVersion: String,
        val museScore: Path,
        val outputDir: Path,
        val files: List<Path>,
    )

    private const val RENDERED = "# rendered: "

    private val yaml = YAMLMapper.builder(
        YAMLFactory.builder()
            .disable(YamlFeature.WRITE_DOC_START_MARKER)
            .enable(YamlFeature.MINIMIZE_QUOTES)
            .enable(YamlFeature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS)
            .enable(YamlFeature.INDENT_ARRAYS_WITH_INDICATOR)
            .build()
    )
        .addModule(KotlinModule.Builder().build())
        .serializationInclusion(JsonInclude.Include.NON_EMPTY)
        .build()

    /** Stuk.mscz -> Stuk.render.yml in the same directory. */
    fun path(score: Path): Path = score.resolveSibling(score.name.removeSuffix(".mscz") + ".render.yml")

    /**
     * [config] with every value filled in for [score] (the score as opened, before a beat track or piano is added),
     * limited to its parts, so that it gives the same files when used as the score's settings file.
     */
    fun settingsUsed(config: Config, score: Score): Config {
        val planner = PracticePlanner(config)
        val voices = planner.voices(score)
        val names = score.parts.map { it.name }.toSet()
        val withSound = score.parts.filter { planner.role(it) == Role.VOICE || planner.role(it) == Role.ACCOMPANIMENT }
        val groups = config.beatGroups
        return Config(
            soundProfile = config.soundProfile,
            bitrate = config.bitrate,
            labels = voices.associate { it.name to planner.label(it) },
            voices = voices.map { it.name },
            skip = config.skip.filter { it in names },
            part = PartFileConfig(
                mix = Config.DEFAULT_MIX.overriddenBy(config.part?.mix),
                dynamics = DynamicsConfig(range = "written", others = "written", capLevels = 0, piano = "written")
                    .overriddenBy(config.part?.dynamics),
                piano = config.pianoEnabled,
                beat = config.beatInParts,
            ),
            tutti = TuttiFileConfig(
                mix = Config.DEFAULT_TUTTI_MIX.overriddenBy(config.tutti?.mix),
                dynamics = TuttiDynamicsConfig(range = "written").overriddenBy(config.tutti?.dynamics),
                beat = config.beatInTutti,
            ),
            beat = BeatConfig(
                groups = BeatTrack.meters(score).associate { it.toString() to BeatTrack.groups(it, groups).joinToString("+") },
            ),
            sounds = withSound.associate { it.name to (planner.sound(it)?.name ?: Sound.SCORE) },
            sections = planner.sections(score).associate { s -> s.name to SectionConfig(s.size, s.voices.map { it.name }) },
        )
    }

    fun text(scorePath: Path, settings: Config, header: Header): String = buildString {
        val modified = scorePath.getLastModifiedTime().toInstant().atZone(ZoneId.systemDefault()).toOffsetDateTime()
        appendLine("# Settings ${scorePath.name} was rendered with. Rename this file to ${Config.scoreConfigPath(scorePath).name}")
        appendLine("# to start from them; until then it is not read. Options that are not settings (-p, --tutti,")
        appendLine("# --no-tutti, the output directory) are only in the command line below.")
        appendLine("$RENDERED${header.rendered.truncatedTo(ChronoUnit.SECONDS)}")
        appendLine("# command: ${header.commandLine}")
        appendLine("# repetitor: ${header.repetitorVersion}")
        appendLine("# MuseScore: ${header.museScore}")
        appendLine("# score: ${scorePath.name}, modified ${modified.truncatedTo(ChronoUnit.SECONDS)}, sha256 ${sha256(scorePath).take(16)}")
        appendLine("# sound profile: ${settings.soundProfile ?: "the score's own"}; bitrate: ${settings.bitrate?.let { "$it kbps" } ?: "MuseScore's default"}")
        appendLine("# output: ${header.outputDir}")
        header.files.forEach { appendLine("#   ${it.name}") }
        appendLine()
        append(yaml.writeValueAsString(settings))
    }

    /**
     * Writes [text] to the score's render.yml. An existing one is first copied to [historyDir], named after the score
     * and the time it was rendered, unless its settings are the same as the new ones.
     *
     * @return the file in the history, or null if nothing was moved there
     */
    fun write(scorePath: Path, text: String, historyDir: Path): Path? {
        val target = path(scorePath)
        val archived = if (target.exists() && body(target.readText()) != body(text)) archive(scorePath, target, historyDir) else null
        Files.writeString(target, text)
        return archived
    }

    private fun archive(scorePath: Path, file: Path, dir: Path): Path {
        Files.createDirectories(dir)
        val stamp = renderedAt(file).format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss"))
        val base = scorePath.name.removeSuffix(".mscz") + "-" + stamp
        val target = generateSequence(1) { it + 1 }
            .map { n -> dir.resolve(if (n == 1) "$base.render.yml" else "$base-$n.render.yml") }
            .first { !it.exists() }
        Files.copy(file, target)
        return target
    }

    /** The time in the comments at the top, or else the time the file was last changed. */
    internal fun renderedAt(file: Path): OffsetDateTime =
        file.readLines().firstOrNull { it.startsWith(RENDERED) }
            ?.let { runCatching { OffsetDateTime.parse(it.removePrefix(RENDERED).trim()) }.getOrNull() }
            ?: file.getLastModifiedTime().toInstant().atZone(ZoneId.systemDefault()).toOffsetDateTime()

    /** The text without the comments and blank lines at the top. */
    internal fun body(text: String): String = text.lines().dropWhile { it.isBlank() || it.startsWith("#") }.joinToString("\n").trim()

    private fun sha256(path: Path): String =
        MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)).joinToString("") { "%02x".format(it) }
}
