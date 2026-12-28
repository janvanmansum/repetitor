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

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonPropertyOrder
import repetitor.core.RepetitorException
import repetitor.core.edit.BeatTrack
import repetitor.core.edit.DynamicsSettings
import repetitor.core.edit.LeadMeasures
import repetitor.core.musescore.SoundFonts

/**
 * Settings for a score, read from layers that override each other in this order: built-in defaults, the defaults
 * for every score ([ConfigFiles.defaultsPath]), the file next to the score (Name.repetitor.yml), and command-line options.
 * What only applies to the part files is in [part], what only applies to the tutti file in [tutti].
 * Settings of repetitor itself (MuseScore, directories) are in [Settings].
 */
@JsonPropertyOrder(
    "voices",
    "labels",
    "sections",
    "sound",
    "skip",
    "part",
    "tutti",
    "beat",
    "bitrate",
    "wholeScore",
    "fragments"
)
data class Config(
    /** MP3 bitrate in kbps; MuseScore's default (128) when not set. */
    val bitrate: Int? = null,
    /** Part name -> label used in the file name, e.g. "Soprano" -> "S1". */
    val labels: Map<String, String> = emptyMap(),
    /** Names of the parts that get a practice file; when not set, every part with a voice instrument. */
    val voices: List<String>? = null,
    /** Names of the parts that are muted in every file. */
    val skip: List<String> = emptyList(),
    /** The SoundFont, and the sound of each part. */
    val sound: SoundConfig? = null,
    /** Section name -> section. Every voice must be in exactly one section. Replaced as a whole by a later layer. */
    val sections: Map<String, SectionConfig>? = null,
    val part: PartFileConfig? = null,
    val tutti: TuttiFileConfig? = null,
    val beat: BeatConfig? = null,
    /** Make the files of the whole score; yes when not set. Only useful with [fragments]. */
    val wholeScore: Boolean? = null,
    /** Parts of the score that get files of their own. Replaced as a whole by a later layer. */
    val fragments: List<FragmentConfig>? = null,
) {
    fun overriddenBy(other: Config?): Config = if (other == null) this else Config(
        bitrate = other.bitrate ?: bitrate,
        labels = labels + other.labels,
        voices = other.voices ?: voices,
        skip = (skip + other.skip).distinct(),
        sound = (sound ?: SoundConfig()).overriddenBy(other.sound),
        sections = other.sections ?: sections,
        part = (part ?: PartFileConfig()).overriddenBy(other.part),
        tutti = (tutti ?: TuttiFileConfig()).overriddenBy(other.tutti),
        beat = (beat ?: BeatConfig()).overriddenBy(other.beat),
        wholeScore = other.wholeScore ?: wholeScore,
        fragments = other.fragments ?: fragments,
    )

    /** The settings for the files of [fragment]: these, with its own over them. */
    fun forFragment(fragment: FragmentConfig): Config = copy(
        part = (part ?: PartFileConfig()).overriddenBy(fragment.ownPart),
        tutti = (tutti ?: TuttiFileConfig()).overriddenBy(fragment.ownTutti),
    )

    /** The fragments, when they all have a usable name and valid settings. */
    fun checkedFragments(): List<FragmentConfig> = fragments.orEmpty().also { FragmentValidator.validate(it) }

    @get:JsonIgnore
    val playAlongPianoEnabled: Boolean get() = part?.piano ?: false

    @get:JsonIgnore
    val beatInParts: Boolean get() = part?.beat ?: false

    @get:JsonIgnore
    val beatInTutti: Boolean get() = tutti?.beat ?: false

    /** A beat track is added to the score: it is in the part files, the tutti file, or both. */
    @get:JsonIgnore
    val beatEnabled: Boolean get() = beatInParts || beatInTutti

    @get:JsonIgnore
    val beatGroups: Map<String, String> get() = beat?.groups.orEmpty()

    /** The speeds of the part files, each once. */
    @get:JsonIgnore
    val partSpeeds: List<Speed> get() = speeds("part", part?.speeds)

    /** The speeds of the tutti file, each once. */
    @get:JsonIgnore
    val tuttiSpeeds: List<Speed> get() = speeds("tutti", tutti?.speeds)

    /** The measures added before and after the score in the part files. */
    @get:JsonIgnore
    val partLead: Lead get() = lead("part", part?.leadInMeasures, part?.leadOutMeasures, part?.fillIncompleteMeasures)

    /** The measures added before and after the score in the tutti file. */
    @get:JsonIgnore
    val tuttiLead: Lead get() = lead("tutti", tutti?.leadInMeasures, tutti?.leadOutMeasures, tutti?.fillIncompleteMeasures)

    private fun lead(section: String, leadIn: Int?, leadOut: Int?, fill: String?): Lead {
        fun check(name: String, n: Int?) = (n ?: 0).also { if (it < 0) throw RepetitorException("$section $name must be 0 or more") }
        return Lead(
            check("leadInMeasures", leadIn), check("leadOutMeasures", leadOut),
            DynamicsSettings.parseEnum("$section fillIncompleteMeasures", fill, FillMeasures.AUTO)
        )
    }

    /** The SoundFont of every file. */
    @get:JsonIgnore
    val soundFontName: String get() = sound?.font ?: SoundFonts.BASIC

    private fun speeds(section: String, speeds: List<Speed>?): List<Speed> = (speeds ?: listOf(Speed.NORMAL)).distinct()
        .ifEmpty { throw RepetitorException("'$section: speeds:' is empty; give at least one speed, or leave it out") }

    @get:JsonIgnore
    val levels: Levels
        get() {
            val m = ConfigFiles.DEFAULT_MIX.overriddenBy(part?.mix)
            return Levels(m.focusDb!!, m.otherVoicesDb!!, m.accompanimentDb!!, m.pan!!, m.beatDb!!, m.pianoDb!!)
        }

    @get:JsonIgnore
    val tuttiLevels: TuttiLevels
        get() {
            val m = ConfigFiles.DEFAULT_TUTTI_MIX.overriddenBy(tutti?.mix)
            return TuttiLevels(m.accompanimentDb!!, m.beatDb!!)
        }
}

/** What the files sound like. */
@JsonPropertyOrder("font", "instruments")
data class SoundConfig(
    /** The name of the SoundFont for every file (see [SoundFonts]). */
    val font: String? = null,
    /** The sound of each part, or the sounds chosen in the score for all of them. */
    val instruments: Instruments? = null,
) {
    fun overriddenBy(other: SoundConfig?): SoundConfig = if (other == null) this else SoundConfig(
        font = other.font ?: font,
        instruments = instruments?.overriddenBy(other.instruments) ?: other.instruments,
    )
}

/** The beat track that repetitor can add to a score (see [BeatTrack]); whether it is added is in [PartFileConfig] and [TuttiFileConfig]. */
data class BeatConfig(
    /** Time signature -> grouping of the beats, e.g. "7/8": "3+2+2". */
    val groups: Map<String, String> = emptyMap(),
) {
    fun overriddenBy(other: BeatConfig?): BeatConfig = if (other == null) this else BeatConfig(
        groups = groups + other.groups,
    )
}

/**
 * A section of the choir: the voices (part names) that sing in it, and its size. Only the ratio of the sizes counts,
 * so it can be the number of singers or a percentage. A section with several voices (e.g. Soprano and
 * Mezzo-soprano) is shared out among them, so a split does not make the section louder.
 */
data class SectionConfig(
    val size: Double? = null,
    val voices: List<String> = emptyList(),
)

/** The size of a section as written in a settings file: 12, not 12.0. */
fun sizeText(size: Double): String = if (size == Math.floor(size)) size.toLong().toString() else size.toString()

/** The number of measures added before and after the score, and when incomplete ones are filled up; see [LeadMeasures]. */
data class Lead(val leadIn: Int, val leadOut: Int, val fill: FillMeasures = FillMeasures.AUTO)

/** When a pickup and a short last measure are filled up: where measures are added, or always. */
enum class FillMeasures { AUTO, ALWAYS }
