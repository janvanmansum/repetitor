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
package repetitor.core

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.name

open class RepetitorException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Something is wrong with a fragment in the settings; see [namingFragmentsFile]. */
class FragmentException(message: String, cause: Throwable? = null) : RepetitorException(message, cause)

/**
 * A MuseScore 4 score (.mscz). The file is a zip archive holding the score itself (.mscx, XML) and the
 * mixer settings (audiosettings.json). Everything is read into memory; the original file is never changed.
 */
class Score private constructor(
    val path: Path,
    private val entries: Map<String, ByteArray>,
    private val rootFile: String,
    /** The score itself: the parts and the music. */
    val scoreXml: ScoreXml,
    /** The mixer settings, or null when the file has none. */
    val audioSettings: AudioSettings?,
) {
    val parts: List<Part> get() = scoreXml.parts
    val baseName: String get() = path.name.removeSuffix(".mscz")
    val soundProfile: String? get() = audioSettings?.soundProfile
    val mixerTracks: List<MixerTrack> get() = audioSettings?.tracks ?: emptyList()

    /** A value from the style of the score, or null when it is not there. */
    internal fun styleValue(name: String): String? = entries.entries.firstOrNull { it.key.endsWith(".mss") && '/' !in it.key }
        ?.let { parseXml(it.value).documentElement.getElementsByTagName(name).item(0)?.textContent?.trim() }

    /** A copy of this score (same path) with a new .mscx and, if given, new mixer settings. Nothing is written to disk. */
    fun with(scoreXml: ScoreXml, audioSettings: AudioSettings? = this.audioSettings): Score =
        Score(path, entries + (rootFile to scoreXml.toBytes()) + entry(audioSettings), rootFile, scoreXml, audioSettings)

    /**
     * Returns the bytes of a new .mscz that is this score with [mix] applied (see [AudioSettings.withMix]), and with
     * [soundProfile] if given (see [AudioSettings.withSoundProfile]).
     * The parts made in MuseScore (File > Parts) are left out: they are not needed for an export, and MuseScore crashes
     * when they have other measures than the score, as after adding or removing some.
     */
    fun withMix(mix: Mix, soundProfile: String? = null): ByteArray {
        val settings = audioSettings
            ?: throw RepetitorException("$path has no ${AudioSettings.FILE_NAME}. Open it in MuseScore 4 and save it once.")
        return zip(entries.filterKeys { !it.startsWith(EXCERPTS) } + entry((soundProfile?.let(settings::withSoundProfile) ?: settings).withMix(mix)))
    }

    companion object {
        /** The directory in the .mscz with the parts made in MuseScore. */
        private const val EXCERPTS = "Excerpts/"

        fun open(path: Path): Score {
            if (!Files.isRegularFile(path)) throw RepetitorException("Not a file: $path")
            val entries = try {
                readZip(path)
            } catch (e: Exception) {
                throw RepetitorException("Cannot read $path as a MuseScore file: ${e.message}", e)
            }
            return fromEntries(path, entries)
        }

        private fun fromEntries(path: Path, entries: Map<String, ByteArray>): Score {
            val rootFile = findRootFile(entries) ?: throw RepetitorException("$path contains no .mscx score")
            val audio = entries[AudioSettings.FILE_NAME]?.let { AudioSettings.parse(it, path) }
            return Score(path, entries, rootFile, ScoreXml(entries.getValue(rootFile)), audio)
        }

        /** The mixer settings as a file in the .mscz; none when there are no settings. */
        private fun entry(audioSettings: AudioSettings?): Map<String, ByteArray> =
            audioSettings?.let { mapOf(AudioSettings.FILE_NAME to it.toBytes()) } ?: emptyMap()

        private fun readZip(path: Path): Map<String, ByteArray> =
            ZipFile(path.toFile()).use { zip ->
                zip.entries().asSequence()
                    .filterNot { it.isDirectory }
                    .associate { it.name to zip.getInputStream(it).use { s -> s.readBytes() } }
            }

        private fun zip(entries: Map<String, ByteArray>): ByteArray {
            val bytes = ByteArrayOutputStream()
            ZipOutputStream(bytes).use { zip ->
                for ((name, data) in entries) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(data)
                    zip.closeEntry()
                }
            }
            return bytes.toByteArray()
        }

        /** META-INF/container.xml names the score file; older files may lack it. */
        private fun findRootFile(entries: Map<String, ByteArray>): String? {
            val container = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8)
            val fromContainer = container?.let { Regex("""full-path="([^"]+\.mscx)"""").find(it)?.groupValues?.get(1) }
            return fromContainer?.takeIf { it in entries }
                ?: entries.keys.firstOrNull { it.endsWith(".mscx") && '/' !in it }
        }
    }
}
