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
package repetitor.core.config

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinModule
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import repetitor.core.RepetitorException
import repetitor.core.musescore.MuseScoreSettings
import repetitor.core.render.RenderRecord

/**
 * Settings of repetitor itself, not of a score: read from settings.yml in the config directory, which must exist and
 * have every setting. There are no defaults in the code: `config --init` writes the file with the values in the
 * resource settings.yml. The defaults for scores are in a file of their own ([ConfigFiles.defaultsPath]).
 */
data class Settings(
    /** Path to the MuseScore executable, or [AUTO] to find it automatically. */
    val musescore: String,
    /** The directory with the scores. */
    val scoresDir: String,
    /** Where the MP3s go when no output directory is given on the command line. */
    val outputDir: String,
    /** Where the settings of each render are kept (see [RenderRecord]). */
    val renderSettingsDir: String,
) {
    /** [musescore], or null to find it automatically. */
    val museScorePath: String? get() = musescore.takeUnless { it == AUTO }

    /** [scoresDir] with ~ expanded. */
    val scoresPath: Path get() = Path(expandHome(scoresDir))

    /** [outputDir] with ~ expanded and, when relative, resolved against [scoresPath]. */
    val outputPath: Path get() = scoresPath.resolve(expandHome(outputDir))

    /** [renderSettingsDir] with ~ expanded and, when relative, resolved against [scoresPath]. */
    val renderSettingsPath: Path get() = scoresPath.resolve(expandHome(renderSettingsDir))

    companion object {
        const val AUTO = "auto"
        private val NAMES = listOf("musescore", "scoresDir", "outputDir", "renderSettingsDir")
        private val yaml = ObjectMapper(YAMLFactory()).registerModule(KotlinModule.Builder().build())

        /** The text `config --init` writes to [path]: the resource settings.yml, with MuseScore's scores directory filled in. */
        fun initialText(): String =
            resourceText("settings.yml").replace("<museScoreScoresDir>", MuseScoreSettings.defaultScoresDir().toString())

        fun path(): Path = ConfigFiles.configDir().resolve("settings.yml")

        fun load(path: Path = path()): Settings {
            if (!Files.isRegularFile(path)) throw RepetitorException("$path does not exist. Run 'repetitor config --init' to make it.")
            val tree = try {
                yaml.readTree(path.toFile()) // null or missing for a file with only comments
            } catch (e: Exception) {
                throw settingsError(path, e)
            }
            val missing = NAMES.filter { tree == null || !tree.hasNonNull(it) }
            if (missing.isNotEmpty()) {
                throw RepetitorException("Error in $path: ${missing.joinToString()} not set. Add it, or run 'repetitor config --init' to write a new file.")
            }
            return try {
                yaml.treeToValue(tree, Settings::class.java)
            } catch (e: Exception) {
                throw settingsError(path, e)
            }
        }

        private fun expandHome(path: String): String =
            path.replaceFirst(Regex("^~(?=/|\\\\|$)"), Regex.escapeReplacement(System.getProperty("user.home")))
    }
}
