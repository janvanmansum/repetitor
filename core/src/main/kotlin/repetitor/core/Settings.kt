package repetitor.core

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinModule
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path

/**
 * Settings of repetitor itself, not of a score: read from settings.yml in the config directory, which must exist and
 * have every setting. There are no defaults in the code: `config --init` writes the file with the values in the
 * resource settings.yml. The defaults for scores are in a file of their own ([Config.defaultsPath]).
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

        fun path(): Path = Config.configDir().resolve("settings.yml")

        fun load(path: Path = path()): Settings {
            if (!Files.isRegularFile(path)) throw RepetitorException("$path does not exist. Run 'repetitor config --init' to make it.")
            val tree = try {
                yaml.readTree(path.toFile()) // null or missing for a file with only comments
            } catch (e: Exception) {
                throw RepetitorException("Error in $path: ${e.message?.lineSequence()?.first()}", e)
            }
            val missing = NAMES.filter { tree == null || !tree.hasNonNull(it) }
            if (missing.isNotEmpty()) {
                throw RepetitorException("Error in $path: ${missing.joinToString()} not set. Add it, or run 'repetitor config --init' to write a new file.")
            }
            return try {
                yaml.treeToValue(tree, Settings::class.java)
            } catch (e: Exception) {
                throw RepetitorException("Error in $path: ${e.message?.lineSequence()?.first()}", e)
            }
        }

        private fun expandHome(path: String): String =
            path.replaceFirst(Regex("^~(?=/|\\\\|$)"), Regex.escapeReplacement(System.getProperty("user.home")))
    }
}
