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
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import repetitor.core.config.ConfigFiles
import repetitor.core.config.Settings
import repetitor.core.musescore.MuseScore

class ConfigCommand : CliktCommand(name = "config") {
    override fun help(context: Context) = "Show where the settings files are, and which MuseScore will be used."
    private val init by option(
        "--init",
        help = "Write settings.yml and score-defaults.yml with the defaults (asks before overwriting an existing file)"
    ).flag()

    override fun run() {
        val settingsPath = Settings.path()
        val defaultsPath = ConfigFiles.defaultsPath()
        if (init) {
            write(settingsPath, Settings.initialText())
            write(defaultsPath, ConfigFiles.DEFAULTS_TEXT)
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
        val path = ConfigFiles.defaultsPath()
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
