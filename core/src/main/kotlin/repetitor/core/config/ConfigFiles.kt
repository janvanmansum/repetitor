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
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.name
import repetitor.core.Os

/** Where the settings for scores are, and reading them; see [Config] for the layers. */
object ConfigFiles {
    private val yaml = ObjectMapper(YAMLFactory())
        .registerModule(KotlinModule.Builder().enable(KotlinFeature.NullIsSameAsDefault).build())

    /** The text of the built-in defaults, with comments; `config --init` writes it to [defaultsPath]. */
    val DEFAULTS_TEXT: String = resourceText("score-defaults.yml")

    /**
     * The built-in defaults, from the resource score-defaults.yml. The sounds are as in the old Python version:
     * "oohs" for the women's voices, "aahs" for the men's. All sections have the same size, so by default only a
     * split section is corrected.
     */
    val DEFAULTS: Config = yaml.readValue(DEFAULTS_TEXT, Config::class.java)

    /**
     * The old Python version used MIDI volumes 127 / 50 / 110 (out of 127) for part / other voices / piano.
     * As a MIDI volume of v sounds about 40*log10(v/127) dB, that is about 0 / -16 / -3 dB.
     */
    val DEFAULT_MIX: MixConfig = DEFAULTS.part!!.mix!!

    /** The tutti file: the accompaniment as in the score. */
    val DEFAULT_TUTTI_MIX: TuttiMixConfig = DEFAULTS.tutti!!.mix!!

    fun load(path: Path): Config? {
        if (!Files.isRegularFile(path)) return null
        val tree = try {
            yaml.readTree(path.toFile())
        } catch (e: Exception) {
            throw settingsError(path, e)
        }
        if (tree == null || tree.isMissingNode || tree.isNull) return null // an empty file
        return try {
            yaml.treeToValue(tree, Config::class.java)
        } catch (e: Exception) {
            throw settingsError(path, e)
        }
    }

    /** The directory with settings.yml and score-defaults.yml. */
    fun configDir(): Path {
        val home = System.getProperty("user.home")
        return when (Os.current) {
            Os.WINDOWS -> Path(System.getenv("APPDATA") ?: home, "repetitor")
            Os.MAC -> Path(home, "Library", "Application Support", "repetitor")
            Os.LINUX -> Path(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "repetitor")
        }
    }

    /** The defaults for every score; the place `config --init` writes to. */
    fun defaultsPath(): Path = configDir().resolve("score-defaults.yml")

    /** Stuk.mscz -> Stuk.repetitor.yml in the same directory. */
    fun scoreConfigPath(score: Path): Path = score.resolveSibling(score.name.removeSuffix(".mscz") + ".repetitor.yml")

    /** The settings for a score without a settings file of its own. */
    fun forAnyScore(): Config = DEFAULTS.overriddenBy(load(defaultsPath()))

    fun forScore(score: Path): Config = forAnyScore().overriddenBy(load(scoreConfigPath(score)))

    /** The file the fragments of [score] are in: its own, or the defaults for every score. */
    internal fun fragmentsPath(score: Path): Path =
        scoreConfigPath(score).takeIf { load(it)?.fragments != null } ?: defaultsPath()
}

/** The text of the resource [name] in this package. */
internal fun resourceText(name: String): String =
    (ConfigFiles::class.java.getResourceAsStream(name) ?: error("Resource $name is missing")).use { it.readBytes().toString(Charsets.UTF_8) }
