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
import java.nio.file.Path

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
    /** False for Muse Sounds and other sound libraries, for which repetitor cannot choose a sound. */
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
 * The mixer settings of a score (audiosettings.json). They are never changed: [withMix], [withSoundProfile] and [withTrack] return
 * new ones.
 *
 * @param scorePath the score they belong to, for messages
 */
class AudioSettings private constructor(private val json: ObjectNode, private val scorePath: Path) {
    val soundProfile: String? get() = json.get("activeSoundProfile")?.asText()

    val tracks: List<MixerTrack>
        get() = json.get("tracks")?.map { t ->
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

    /** These settings with [mix] applied. Solo is switched off on every channel. */
    fun withMix(mix: Mix): AudioSettings = changed { settings ->
        val tracks = settings.get("tracks") as? ArrayNode ?: throw RepetitorException("$FILE_NAME in $scorePath has no tracks")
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
    }

    /**
     * These settings with another sound profile. MuseScore uses the profile only for channels without a sound of their
     * own, so the sounds that do not belong to it are removed. (MuseScore's option --sound-profile is no alternative: it
     * replaces every sound, also those chosen with [withMix].)
     */
    fun withSoundProfile(profile: String): AudioSettings = changed { settings ->
        val basic = isBasic(profile)
        settings.put("activeSoundProfile", if (basic) BASIC_SOUND_PROFILE else profile)
        for (node in settings.get("tracks") as? ArrayNode ?: return@changed) {
            val track = node as ObjectNode
            val isSoundFont = track.path("in").path("resourceMeta").path("type").asText() == SOUND_FONT_TYPE
            if (basic && !isSoundFont) {
                // The instrument's default sound, which withMix can replace by another one.
                track.putObject("in").putObject("resourceMeta").apply {
                    put("id", BASIC_SOUND_FONT).put("type", SOUND_FONT_TYPE).put("vendor", "Fluid").put("hasNativeEditorSupport", false)
                    putObject("attributes").put("soundFontName", BASIC_SOUND_FONT)
                }
            } else if (!basic && isSoundFont) {
                track.remove("in")
            }
        }
    }

    /**
     * These settings with a channel at 0 dB for a new part.
     *
     * @param instrumentId the instrument id MuseScore uses in its mixer, e.g. "piano" or "wood-blocks"
     */
    fun withTrack(partId: String, instrumentId: String): AudioSettings = changed { settings ->
        (settings.get("tracks") as? ArrayNode)?.addObject()?.apply {
            put("partId", partId)
            put("instrumentId", instrumentId)
            putObject("out").put("volumeDb", 0.0).put("balance", 0.0)
            putObject("soloMuteState").put("mute", false).put("solo", false)
        }
    }

    /** The contents of audiosettings.json. */
    fun toBytes(): ByteArray = mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(json)

    private fun changed(change: (ObjectNode) -> Unit) = AudioSettings(json.deepCopy().also(change), scorePath)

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

    private fun ObjectNode.objectProperty(name: String): ObjectNode = get(name) as? ObjectNode ?: putObject(name)

    companion object {
        /** The name of the file in the .mscz. */
        const val FILE_NAME = "audiosettings.json"
        private const val SOUND_FONT_TYPE = "fluid_soundfont"
        private const val BASIC_SOUND_PROFILE = "MuseScore Basic"
        private const val BASIC_SOUND_FONT = "MS Basic"

        /** Whether [profile] is the sound profile for which sounds can be chosen. */
        fun isBasic(profile: String): Boolean = profile.equals(BASIC_SOUND_PROFILE, ignoreCase = true)

        /** The range of MuseScore's mixer faders. */
        const val MIN_VOLUME_DB = -60.0
        const val MAX_VOLUME_DB = 12.0

        private val mapper = jacksonObjectMapper()

        /** Reads the contents of audiosettings.json; null when it is not a JSON object. */
        fun parse(json: ByteArray, scorePath: Path): AudioSettings? =
            (mapper.readTree(json) as? ObjectNode)?.let { AudioSettings(it, scorePath) }
    }
}
