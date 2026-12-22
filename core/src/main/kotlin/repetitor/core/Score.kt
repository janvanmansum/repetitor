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

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.name

class RepetitorException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** A part of the score (one instrument or voice), as listed in the .mscx file. */
data class Part(val id: String, val name: String, val instrumentId: String) {
    /** MuseScore gives every vocal instrument an id that starts with "voice." (voice.soprano, voice.alto, ...). */
    val isVoice: Boolean get() = instrumentId.startsWith("voice.")

    /** The beat track that repetitor adds; see [BeatTrack]. */
    val isGeneratedBeat: Boolean get() = name == BeatTrack.PART_NAME && instrumentId == BeatTrack.INSTRUMENT_ID
}

/**
 * A MuseScore 4 score (.mscz). The file is a zip archive holding the score itself (.mscx, XML) and the
 * mixer settings (audiosettings.json). Everything is read into memory; the original file is never changed.
 */
class Score private constructor(
    val path: Path,
    private val entries: Map<String, ByteArray>,
    private val rootFile: String,
    val parts: List<Part>,
    /** The mixer settings, or null when the file has none. */
    val audioSettings: AudioSettings?,
) {
    val baseName: String get() = path.name.removeSuffix(".mscz")
    val soundProfile: String? get() = audioSettings?.soundProfile
    val mixerTracks: List<MixerTrack> get() = audioSettings?.tracks ?: emptyList()

    /** The score itself (.mscx, XML). */
    val scoreXml: ByteArray get() = entries.getValue(rootFile)

    /** A value from the style of the score, or null when it is not there. */
    internal fun styleValue(name: String): String? = entries.entries.firstOrNull { it.key.endsWith(".mss") && '/' !in it.key }
        ?.let { parseXml(it.value).documentElement.getElementsByTagName(name).item(0)?.textContent?.trim() }

    /** A copy of this score (same path) with a new .mscx and, if given, new mixer settings. Nothing is written to disk. */
    fun with(scoreXml: ByteArray, audioSettings: AudioSettings? = this.audioSettings): Score =
        fromEntries(path, entries + (rootFile to scoreXml) + entry(audioSettings))

    /**
     * Returns the bytes of a new .mscz that is this score with [mix] applied (see [AudioSettings.withMix]).
     * The parts made in MuseScore (File > Parts) are left out: they are not needed for an export, and MuseScore crashes
     * when they have other measures than the score, as after adding or removing some.
     */
    fun withMix(mix: Mix): ByteArray {
        val settings = audioSettings
            ?: throw RepetitorException("$path has no ${AudioSettings.FILE_NAME}. Open it in MuseScore 4 and save it once.")
        return zip(entries.filterKeys { !it.startsWith(EXCERPTS) } + entry(settings.withMix(mix)))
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
            val mscx = findRootFile(entries) ?: throw RepetitorException("$path contains no .mscx score")
            val parts = parseParts(entries.getValue(mscx))
            val audio = entries[AudioSettings.FILE_NAME]?.let { AudioSettings.parse(it, path) }
            return Score(path, entries, mscx, parts, audio)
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

        private fun parseParts(xml: ByteArray): List<Part> {
            val score = parseXml(xml).scoreElement()
            return score.children("Part").map { part ->
                val id = part.getAttribute("id")
                val instrument = part.children("Instrument").firstOrNull()
                Part(
                    id = id,
                    name = part.childText("trackName") ?: instrument?.childText("longName") ?: "Part $id",
                    instrumentId = instrument?.childText("instrumentId") ?: "",
                )
            }
        }
    }
}

internal fun parseXml(xml: ByteArray): Document {
    val factory = DocumentBuilderFactory.newInstance().apply {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }
    return factory.newDocumentBuilder().parse(xml.inputStream())
}

/** The top-level <Score> element of an .mscx document. */
internal fun Document.scoreElement(): Element =
    documentElement.children("Score").firstOrNull() ?: throw RepetitorException("No <Score> element in the .mscx file")

internal fun Element.children(name: String): List<Element> {
    val nodes = childNodes
    return (0 until nodes.length).map { nodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == name }
}

internal fun Element.childText(name: String): String? =
    children(name).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
