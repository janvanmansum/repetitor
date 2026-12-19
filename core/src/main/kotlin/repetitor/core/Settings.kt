package repetitor.core

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path

/**
 * Settings of repetitor itself, not of a score: read from settings.yml in the config directory.
 * The defaults for scores are in a file of their own ([Config.defaultsPath]).
 */
data class Settings(
    /** Path to the MuseScore executable; found automatically when not set. */
    val musescore: String? = null,
    /** The directory with the scores. A relative [outputDir] is taken relative to it. */
    val projectDir: String? = null,
    /** Where the MP3s go when no output directory is given on the command line. */
    val outputDir: String? = null,
    /** Where an earlier Name.render.yml goes before a new render; "history" next to the score when not set. */
    val historyDir: String? = null,
) {
    fun overriddenBy(other: Settings?): Settings = if (other == null) this else Settings(
        musescore = other.musescore ?: musescore,
        projectDir = other.projectDir ?: projectDir,
        outputDir = other.outputDir ?: outputDir,
        historyDir = other.historyDir ?: historyDir,
    )

    /** [projectDir] with ~ expanded, or null. */
    val projectPath: Path? get() = projectDir?.let { Path(expandHome(it)) }

    /** [outputDir] with ~ expanded and, when relative, resolved against [projectDir]; or null. */
    val outputPath: Path?
        get() = outputDir?.let { dir ->
            val path = Path(expandHome(dir))
            projectPath?.takeIf { !path.isAbsolute }?.resolve(path) ?: path
        }

    /**
     * The history directory for [score]: [historyDir] with ~ expanded and, when relative, resolved against
     * [projectDir], or the score's directory when that is not set; "history" next to the score by default.
     */
    fun historyPath(score: Path): Path {
        val path = Path(expandHome(historyDir ?: return score.resolveSibling("history")))
        if (path.isAbsolute) return path
        return (projectPath ?: score.toAbsolutePath().parent).resolve(path)
    }

    companion object {
        private val yaml = ObjectMapper(YAMLFactory())
            .registerModule(KotlinModule.Builder().enable(KotlinFeature.NullIsSameAsDefault).build())

        /** The text of a settings.yml with every setting as a comment; `config --init` writes it to [path]. */
        val TEMPLATE_TEXT: String = resourceText("settings.yml")

        fun path(): Path = Config.configDir().resolve("settings.yml")

        fun load(path: Path = path()): Settings {
            if (!Files.isRegularFile(path)) return Settings()
            return try {
                val tree = yaml.readTree(path.toFile()) // null or missing for a file with only comments
                if (tree == null || tree.isMissingNode || tree.isNull) Settings() else yaml.treeToValue(tree, Settings::class.java)
            } catch (e: Exception) {
                throw RepetitorException("Error in $path: ${e.message?.lineSequence()?.first()}", e)
            }
        }

        private fun expandHome(path: String): String =
            path.replaceFirst(Regex("^~(?=/|\\\\|$)"), Regex.escapeReplacement(System.getProperty("user.home")))
    }
}
