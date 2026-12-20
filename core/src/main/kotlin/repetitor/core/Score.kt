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

import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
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

/** A mixer channel, as stored in audiosettings.json. */
data class MixerTrack(
    val partId: String,
    val instrumentId: String,
    val volumeDb: Double,
    val balance: Double,
    val mute: Boolean,
    val solo: Boolean,
    /** The SoundFont sound chosen in the mixer; null if none is chosen (the instrument's default) or the track is not a SoundFont. */
    val sound: Sound?,
    /** False for Muse Sounds and other sound libraries, whose sound repetitor cannot change. */
    val isSoundFont: Boolean,
)

/**
 * How to change one part's mixer channel for a practice file. The gain is added to the volume
 * saved in the score, so your own balancing in MuseScore's mixer is kept.
 *
 * @param balance -1.0 (left) to 1.0 (right); null keeps the balance saved in the score
 */
data class TrackSetting(val gainDb: Double = 0.0, val balance: Double? = null, val mute: Boolean = false, val sound: Sound? = null)

/** Mixer changes, keyed by part id. Parts that are not in the map are left as they are. */
typealias Mix = Map<String, TrackSetting>

/**
 * A MuseScore 4 score (.mscz). The file is a zip archive holding the score itself (.mscx, XML) and the
 * mixer settings (audiosettings.json). Everything is read into memory; the original file is never changed.
 */
class Score private constructor(
    val path: Path,
    private val entries: Map<String, ByteArray>,
    private val rootFile: String,
    val parts: List<Part>,
    private val audioSettings: ObjectNode?,
) {
    val baseName: String get() = path.name.removeSuffix(".mscz")
    val soundProfile: String? get() = audioSettings?.get("activeSoundProfile")?.asText()

    val mixerTracks: List<MixerTrack>
        get() = audioSettings?.get("tracks")?.map { t ->
            MixerTrack(
                partId = t.path("partId").asText(),
                instrumentId = t.path("instrumentId").asText(),
                volumeDb = t.path("out").path("volumeDb").asDouble(0.0),
                balance = t.path("out").path("balance").asDouble(0.0),
                mute = t.path("soloMuteState").path("mute").asBoolean(false),
                solo = t.path("soloMuteState").path("solo").asBoolean(false),
                sound = t.path("in").path("resourceMeta").path("attributes").let { a ->
                    a.path("presetProgram").asText().toIntOrNull()?.let { Sound(it, a.path("presetBank").asText().toIntOrNull() ?: 0) }
                },
                isSoundFont = t.path("in").path("resourceMeta").path("type").asText("fluid_soundfont") == SOUND_FONT_TYPE,
            )
        } ?: emptyList()

    /** The score itself (.mscx, XML). */
    val scoreXml: ByteArray get() = entries.getValue(rootFile)

    /** The mixer settings (audiosettings.json), or null when the file has none. */
    val audioSettingsCopy: ObjectNode? get() = audioSettings?.deepCopy()

    /** A value from the style of the score, or null when it is not there. */
    internal fun styleValue(name: String): String? = entries.entries.firstOrNull { it.key.endsWith(".mss") && '/' !in it.key }
        ?.let { parseXml(it.value).documentElement.getElementsByTagName(name).item(0)?.textContent?.trim() }

    /** A copy of this score (same path) with a new .mscx and, if given, new mixer settings. Nothing is written to disk. */
    fun with(scoreXml: ByteArray, audioSettings: ObjectNode? = this.audioSettings): Score {
        val changed = entries + (rootFile to scoreXml) +
            (audioSettings?.let { mapOf(AUDIO_SETTINGS to mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(it)) } ?: emptyMap())
        return fromEntries(path, changed)
    }

    /**
     * Returns the bytes of a new .mscz that is this score with [mix] applied. Solo is switched off on every channel.
     * The parts made in MuseScore (File > Parts) are left out: they are not needed for an export, and MuseScore crashes
     * when they have other measures than the score, as after adding or removing some.
     */
    fun withMix(mix: Mix): ByteArray {
        val settings = audioSettings?.deepCopy()
            ?: throw RepetitorException("$path has no $AUDIO_SETTINGS. Open it in MuseScore 4 and save it once.")
        val tracks = settings.get("tracks") as? ArrayNode
            ?: throw RepetitorException("$AUDIO_SETTINGS in $path has no tracks")
        for (node in tracks) {
            val track = node as ObjectNode
            val soloMute = track.objectProperty("soloMuteState")
            soloMute.put("solo", false)
            val setting = mix[track.path("partId").asText()] ?: continue
            val out = track.objectProperty("out")
            // MuseScore applies a mute a moment after the export starts, so without this the first notes are heard.
            val volume = if (setting.mute) MIN_VOLUME_DB else out.path("volumeDb").asDouble(0.0) + setting.gainDb
            out.put("volumeDb", volume.coerceIn(MIN_VOLUME_DB, MAX_VOLUME_DB))
            setting.balance?.let { out.put("balance", it.coerceIn(-1.0, 1.0)) }
            soloMute.put("mute", setting.mute)
            setting.sound?.let { setSound(track, it) }
        }
        val json = mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(settings)
        return zip(entries.filterKeys { !it.startsWith(EXCERPTS) } + (AUDIO_SETTINGS to json))
    }

    /** Chooses a SoundFont sound for a track, as MuseScore's mixer does. Tracks that use Muse Sounds are left alone. */
    private fun setSound(track: ObjectNode, sound: Sound) {
        val meta = track.path("in").path("resourceMeta") as? ObjectNode ?: return
        if (meta.path("type").asText() != SOUND_FONT_TYPE) return
        val attributes = meta.objectProperty("attributes")
        val soundFont = attributes.path("soundFontName").asText().ifEmpty { meta.path("id").asText().substringBefore('\\') }
        attributes.put("presetBank", "${sound.bank}")
        attributes.put("presetProgram", "${sound.program}")
        attributes.put("presetName", sound.name)
        meta.put("id", "$soundFont\\${sound.bank}\\${sound.program}")
    }

    companion object {
        const val AUDIO_SETTINGS = "audiosettings.json"
        /** The directory in the .mscz with the parts made in MuseScore. */
        private const val EXCERPTS = "Excerpts/"
        private const val SOUND_FONT_TYPE = "fluid_soundfont"

        /** The range of MuseScore's mixer faders. */
        const val MIN_VOLUME_DB = -60.0
        const val MAX_VOLUME_DB = 12.0

        private val mapper = jacksonObjectMapper()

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
            val audio = entries[AUDIO_SETTINGS]?.let { mapper.readTree(it) as? ObjectNode }
            return Score(path, entries, mscx, parts, audio)
        }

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

private fun ObjectNode.objectProperty(name: String): ObjectNode = get(name) as? ObjectNode ?: putObject(name)

internal fun Element.children(name: String): List<Element> {
    val nodes = childNodes
    return (0 until nodes.length).map { nodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == name }
}

internal fun Element.childText(name: String): String? =
    children(name).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
