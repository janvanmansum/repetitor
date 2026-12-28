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
package repetitor.core.musescore

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/**
 * MuseScore's own settings (MuseScore4.ini). The metronome is one of them: it is a setting of the program, not of a
 * score, and when it is on, it is heard in every export.
 */
object MuseScoreSettings {
    private const val INI = "MuseScore4.ini"
    private const val USER_DIRS = "user-dirs.dirs"
    private const val METRONOME = "playback\\metronomeEnabled"
    private const val SOUND_FONTS = "paths\\mySoundfonts"
    private val home = System.getProperty("user.home")

    /** The directory MuseScore keeps its settings in on Linux. */
    private fun linuxConfigHome(): Path = System.getenv("XDG_CONFIG_HOME")?.let { Path(it) } ?: Path(home, ".config")

    /**
     * MuseScore4.ini, if it exists. The places for Windows and macOS are where Qt keeps settings in an ini file;
     * they have not been checked on those systems.
     */
    fun iniFile(): Path? = when (MuseScore.os) {
        MuseScore.Companion.Os.LINUX -> linuxConfigHome().resolve("MuseScore").resolve(INI)
        MuseScore.Companion.Os.MAC -> Path(home, "Library", "Preferences", "MuseScore", INI)
        MuseScore.Companion.Os.WINDOWS -> Path(System.getenv("APPDATA") ?: home, "MuseScore", INI)
    }.takeIf { it.isRegularFile() }

    /** The directory MuseScore 4 saves scores in by default: MuseScore4/Scores in the user's documents directory. */
    fun defaultScoresDir(): Path = documentsDir().resolve("MuseScore4").resolve("Scores")

    /**
     * The directories MuseScore looks for SoundFonts in, with their subdirectories: those in its settings or, when there
     * are none, MuseScore4/SoundFonts in the user's documents directory.
     */
    fun soundFontDirs(): List<Path> = iniFile()?.let { soundFontDirs(Files.readString(it)) }.orEmpty()
        .ifEmpty { listOf(documentsDir().resolve("MuseScore4").resolve("SoundFonts")) }

    /** The directories for SoundFonts in the text of MuseScore4.ini; Qt doubles a backslash and quotes a value with a semicolon. */
    internal fun soundFontDirs(ini: String): List<Path> = ini.lineSequence().map { it.trim() }
        .firstOrNull { it.startsWith("$SOUND_FONTS=") }?.substringAfter('=').orEmpty()
        .removeSurrounding("\"").replace("""\\""", """\""")
        .split(';').filter { it.isNotBlank() }.map { Path(it) }

    /** On Linux the name of the documents directory depends on the language; it is in user-dirs.dirs. */
    private fun documentsDir(): Path {
        val userDirs = linuxConfigHome().resolve(USER_DIRS)
        val fromFile =
            if (MuseScore.os == MuseScore.Companion.Os.LINUX && userDirs.isRegularFile()) documentsDir(Files.readString(userDirs)) else null
        return fromFile ?: Path(home, "Documents")
    }

    /** The documents directory in the text of a user-dirs.dirs, or null if it is not there. */
    internal fun documentsDir(userDirs: String): Path? =
        Regex("""^\s*XDG_DOCUMENTS_DIR\s*=\s*"(.+)"\s*$""", RegexOption.MULTILINE).find(userDirs)
            ?.let { it.groupValues[1].replaceFirst("\$HOME", home) }
            ?.let { Path(it) }

    fun metronomeEnabled(ini: Path): Boolean = metronomeEnabled(Files.readString(ini))

    internal fun metronomeEnabled(ini: String): Boolean =
        ini.lineSequence().any { it.trim().replace(" ", "") == "$METRONOME=true" }

    /** [ini] with the metronome off: the setting changed if it is there, else added to the `[application]` section. */
    internal fun withMetronomeOff(ini: String): String {
        val lines = ini.lines()
        if (lines.any { it.trim().startsWith("$METRONOME=") }) {
            return lines.joinToString("\n") { if (it.trim().startsWith("$METRONOME=")) "$METRONOME=false" else it }
        }
        val section = lines.indexOfFirst { it.trim() == "[application]" }
        return if (section >= 0) {
            buildList {
                addAll(lines.subList(0, section + 1))
                add("${this@MuseScoreSettings.METRONOME}=false")
                addAll(
                    lines.subList(
                        section + 1,
                        lines.size
                    )
                )
            }.joinToString("\n")
        } else {
            // The empty line gives the text a line break at the end.
            ini.trimEnd() + (if (ini.isBlank()) "" else "\n\n") +
                    """
                [application]
                $METRONOME=false

                """.trimIndent()
        }
    }

    /**
     * Copies MuseScore's settings directory (Linux) into [configHome]/MuseScore, with the metronome off, and returns
     * [configHome], to be used as XDG_CONFIG_HOME for a MuseScore that exports. The original is not changed.
     * user-dirs.dirs goes with it: without it, MuseScore does not find the documents directory with the SoundFonts
     * when that has another name than Documents.
     */
    fun copyWithMetronomeOff(configHome: Path): Path {
        val target = configHome.resolve("MuseScore")
        Files.createDirectories(target)
        val source = linuxConfigHome().resolve("MuseScore")
        if (source.isDirectory()) {
            Files.walk(source).use { paths ->
                paths.forEach { p ->
                    val dest = target.resolve(source.relativize(p).toString())
                    if (Files.isDirectory(p)) Files.createDirectories(dest) else Files.copy(
                        p,
                        dest,
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
            }
        }
        val userDirs = linuxConfigHome().resolve(USER_DIRS)
        if (userDirs.isRegularFile()) Files.copy(userDirs, configHome.resolve(USER_DIRS), StandardCopyOption.REPLACE_EXISTING)
        val ini = target.resolve(INI)
        Files.writeString(ini, withMetronomeOff(if (ini.isRegularFile()) Files.readString(ini) else ""))
        return configHome
    }
}
