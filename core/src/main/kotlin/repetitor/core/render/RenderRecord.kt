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
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import repetitor.core.config.BeatConfig
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.DynamicsConfig
import repetitor.core.config.HighNotesConfig
import repetitor.core.config.Instruments
import repetitor.core.config.PartFileConfig
import repetitor.core.config.SectionConfig
import repetitor.core.config.Settings
import repetitor.core.config.SoundConfig
import repetitor.core.config.TuttiDynamicsConfig
import repetitor.core.config.TuttiFileConfig
import repetitor.core.edit.BeatTrack
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.Sound

/**
 * The settings a score was rendered with, kept in [Settings.renderSettingsPath] as Name-time.render.yml. It is in the
 * format of Name.repetitor.yml with every value filled in, so copying it there starts from that render. What is not
 * a setting (when, the command line, the files made) is in comments at the top.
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

    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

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

    /**
     * [config] with every value filled in for [score] (the score as opened, before a beat track or piano is added),
     * limited to its parts, so that it gives the same files when used as the score's settings file.
     */
    fun settingsUsed(config: Config, score: Score): Config {
        val planner = PracticeFilePlanner(config)
        val voices = planner.voices(score)
        val names = score.parts.map { it.name }.toSet()
        val withSound = score.parts.filter { planner.role(it) == Role.VOICE || planner.role(it) == Role.ACCOMPANIMENT }
        val groups = config.beatGroups
        return Config(
            bitrate = config.bitrate,
            labels = voices.associate { it.name to (planner.label(it) ?: it.name) },
            voices = voices.map { it.name },
            skip = config.skip.filter { it in names },
            part = PartFileConfig(
                speeds = config.partSpeeds,
                leadInMeasures = config.partLead.leadIn,
                leadOutMeasures = config.partLead.leadOut,
                fillIncompleteMeasures = config.partLead.fill.name.lowercase(),
                mix = ConfigFiles.DEFAULT_MIX.overriddenBy(config.part?.mix),
                dynamics = DynamicsConfig(
                    range = "written",
                    others = "written",
                    capLevels = 0,
                    highNotes = HighNotesConfig(HighNotesConfig.NONE, HighNotesConfig.DEFAULT_LOWER_BY, HighNotesConfig.DEFAULT_NOT_BELOW),
                    piano = "written"
                ).overriddenBy(config.part?.dynamics),
                piano = config.playAlongPianoEnabled,
                beat = config.beatInParts,
            ),
            tutti = TuttiFileConfig(
                speeds = config.tuttiSpeeds,
                leadInMeasures = config.tuttiLead.leadIn,
                leadOutMeasures = config.tuttiLead.leadOut,
                fillIncompleteMeasures = config.tuttiLead.fill.name.lowercase(),
                mix = ConfigFiles.DEFAULT_TUTTI_MIX.overriddenBy(config.tutti?.mix),
                dynamics = TuttiDynamicsConfig(range = "written").overriddenBy(config.tutti?.dynamics),
                beat = config.beatInTutti,
            ),
            beat = BeatConfig(
                groups = BeatTrack.meters(score).associate { it.toString() to BeatTrack.groups(it, groups).joinToString("+") },
            ),
            sound = SoundConfig(
                font = config.soundFontName,
                instruments = Instruments(withSound.associate { it.name to (planner.sound(it)?.name ?: Sound.FROM_SCORE) }),
            ),
            wholeScore = config.wholeScore,
            fragments = config.fragments,
            sections = planner.sections(score).associate { s -> s.name to SectionConfig(s.size, s.voices.map { it.name }) },
        )
    }

    fun text(scorePath: Path, settings: Config, header: Header): String = buildString {
        val modified = scorePath.getLastModifiedTime().toInstant().atZone(ZoneId.systemDefault()).toOffsetDateTime()
        appendLine("# Settings ${scorePath.name} was rendered with. To start from them, copy this file to")
        appendLine("# ${ConfigFiles.scoreConfigPath(scorePath).name} next to the score; this file itself is not read. Options that are not")
        appendLine("# settings (-p, --parts-only, --tutti-only, --fragment, the output directory) are only in the command line below.")
        appendLine("# rendered: ${header.rendered.truncatedTo(ChronoUnit.SECONDS)}")
        appendLine("# command: ${header.commandLine}")
        appendLine("# repetitor: ${header.repetitorVersion}")
        appendLine("# MuseScore: ${header.museScore}")
        appendLine("# score: ${scorePath.name}, modified ${modified.truncatedTo(ChronoUnit.SECONDS)}, sha256 ${sha256(scorePath).take(16)}")
        appendLine("# bitrate: ${settings.bitrate?.let { "$it kbps" } ?: "MuseScore's default"}")
        appendLine("# output: ${header.outputDir}")
        header.files.forEach { appendLine("#   ${it.name}") }
        appendLine()
        append(yaml.writeValueAsString(settings))
    }

    /**
     * Writes [text] to a new file in [dir], named after the score and the time it was [rendered]. When the previous
     * render of the score had the same settings, the new file replaces that one.
     *
     * @return the new file
     */
    fun write(scorePath: Path, text: String, rendered: OffsetDateTime, dir: Path): Path {
        Files.createDirectories(dir)
        val name = scorePath.name.removeSuffix(".mscz")
        val same = latest(name, dir)?.takeIf { body(it.readText()) == body(text) }
        val base = "$name-${rendered.format(STAMP)}"
        val target = generateSequence(1) { it + 1 }
            .map { n -> dir.resolve(if (n == 1) "$base.render.yml" else "$base-$n.render.yml") }
            .first { !it.exists() }
        Files.writeString(target, text)
        same?.deleteExisting()
        return target
    }

    /** The file of the last render of the score called [name] (without .mscz), by the time in the file name. */
    private fun latest(name: String, dir: Path): Path? {
        val pattern = Regex(Regex.escape(name) + """-(\d{4}-\d{2}-\d{2}_\d{6})(?:-(\d+))?\.render\.yml""")
        return dir.listDirectoryEntries()
            .mapNotNull { file -> pattern.matchEntire(file.name)?.let { file to it.groupValues } }
            .maxWithOrNull(compareBy({ it.second[1] }, { it.second[2].toIntOrNull() ?: 1 }))?.first
    }

    /** The text without the comments and blank lines at the top. */
    internal fun body(text: String): String = text.lines().dropWhile { it.isBlank() || it.startsWith("#") }.joinToString("\n").trim()

    private fun sha256(path: Path): String =
        MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)).joinToString("") { "%02x".format(it) }
}
