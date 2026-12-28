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

import com.fasterxml.jackson.annotation.JsonPropertyOrder
import repetitor.core.RepetitorException
import repetitor.core.edit.BeatTrack
import repetitor.core.edit.DynamicsSettings
import repetitor.core.edit.HighNotes
import repetitor.core.edit.LeadMeasures
import repetitor.core.edit.Level
import repetitor.core.edit.OthersDynamics
import repetitor.core.edit.PianoDynamics
import repetitor.core.edit.PlayAlongPianoTrack

/** Levels in dB of the part files (one per voice), relative to the mix saved in the score. Null means "not set here". */
data class MixConfig(
    /** Gain of the voice the practice file is for. */
    val focusDb: Double? = null,
    /** Gain of the other voices. */
    val otherVoicesDb: Double? = null,
    /** Gain of the parts that are not voices (piano, wood blocks, ...). */
    val accompanimentDb: Double? = null,
    /** 0.0 = no panning; 1.0 = focus voice fully left, other voices fully right. */
    val pan: Double? = null,
    /** Gain of the beat track that repetitor adds (see [BeatTrack]). */
    val beatDb: Double? = null,
    /** Gain of the piano that plays along with the practiced voice (see [PlayAlongPianoTrack]). */
    val pianoDb: Double? = null,
) {
    fun overriddenBy(other: MixConfig?): MixConfig = if (other == null) this else MixConfig(
        focusDb = other.focusDb ?: focusDb,
        otherVoicesDb = other.otherVoicesDb ?: otherVoicesDb,
        accompanimentDb = other.accompanimentDb ?: accompanimentDb,
        pan = other.pan ?: pan,
        beatDb = other.beatDb ?: beatDb,
        pianoDb = other.pianoDb ?: pianoDb,
    )
}

/**
 * How repetitor changes the dynamics in the part files, so that the practiced voice is not drowned out. Null means
 * "not set here"; every setting is off when not set anywhere. See [DynamicsSettings].
 */
data class DynamicsConfig(
    /** "p-f": softer and louder markings are moved to these levels. */
    val range: String? = null,
    /** "written", "follow" (the other voices get the dynamics of the voice) or "cap" (never louder than it). */
    val others: String? = null,
    /** With others: cap, how many levels the other voices may be louder than the practiced voice. */
    val capLevels: Int? = null,
    /** The other voices softer where they sing high. */
    val highNotes: HighNotesConfig? = null,
    /** "written" or "steady" (the play-along piano always mf). */
    val piano: String? = null,
) {
    fun overriddenBy(other: DynamicsConfig?): DynamicsConfig = if (other == null) this else DynamicsConfig(
        range = other.range ?: range,
        others = other.others ?: others,
        capLevels = other.capLevels ?: capLevels,
        highNotes = highNotes?.overriddenBy(other.highNotes) ?: other.highNotes,
        piano = other.piano ?: piano,
    )

    fun settings(): DynamicsSettings = DynamicsSettings(
        range = DynamicsSettings.parseRange(range),
        others = DynamicsSettings.parseEnum("part dynamics others", others, OthersDynamics.WRITTEN),
        capLevels = (capLevels ?: 0).also { if (it < 0) throw RepetitorException("part dynamics capLevels must be 0 or more") },
        highNotes = highNotes?.settings(),
        piano = DynamicsSettings.parseEnum("part dynamics piano", piano, PianoDynamics.WRITTEN),
    )
}

/** Makes the other voices softer in the measures where they sing high and at least as loud as the practiced voice. */
data class HighNotesConfig(
    /** The note from which a measure counts as high, such as "B4", or "none". */
    val from: String? = null,
    /** How many levels softer. */
    val lowerBy: Int? = null,
    /** The softest level a voice is lowered to, such as "mp"; a voice at this level or a softer one stays as it is. */
    val notBelow: String? = null,
) {
    fun overriddenBy(other: HighNotesConfig?): HighNotesConfig = if (other == null) this else HighNotesConfig(
        from = other.from ?: from,
        lowerBy = other.lowerBy ?: lowerBy,
        notBelow = other.notBelow ?: notBelow,
    )

    /** Null when it is off. */
    fun settings(): HighNotes? {
        val levels = lowerBy ?: DEFAULT_LOWER_BY
        if (levels < 1) throw RepetitorException("part dynamics highNotes lowerBy must be 1 or more")
        val floor = Level.of(notBelow ?: DEFAULT_NOT_BELOW)
            ?: throw RepetitorException("""part dynamics highNotes notBelow must be a level such as p, mp or mf, not "$notBelow"""")
        if (from == null || from.trim().equals(NONE, ignoreCase = true)) return null
        return HighNotes(HighNotes.parsePitch(from), levels, from.trim(), floor)
    }

    companion object {
        const val NONE = "none"
        const val DEFAULT_LOWER_BY = 2
        const val DEFAULT_NOT_BELOW = "mp"
    }
}

/** The part files: one for each voice, with that voice louder than the others. */
@JsonPropertyOrder("speeds", "leadInMeasures", "leadOutMeasures", "fillIncompleteMeasures", "mix", "dynamics", "piano", "beat")
data class PartFileConfig(
    /** A file is made at each of these speeds. Replaced as a whole by a later layer. */
    val speeds: List<Speed>? = null,
    /** Measures added before the score, to get ready (see [LeadMeasures]). */
    val leadInMeasures: Int? = null,
    /** Measures added after the score, e.g. for playing on repeat. */
    val leadOutMeasures: Int? = null,
    /** "auto" or "always": when a pickup and a short last measure are filled up (see [FillMeasures]). */
    val fillIncompleteMeasures: String? = null,
    val mix: MixConfig? = null,
    val dynamics: DynamicsConfig? = null,
    /** Add a piano that plays along with the voice of each file (see [PlayAlongPianoTrack]). */
    val piano: Boolean? = null,
    /** Add a beat track (see [BeatTrack]). */
    val beat: Boolean? = null,
) {
    fun overriddenBy(other: PartFileConfig?): PartFileConfig = if (other == null) this else PartFileConfig(
        speeds = other.speeds ?: speeds,
        leadInMeasures = other.leadInMeasures ?: leadInMeasures,
        leadOutMeasures = other.leadOutMeasures ?: leadOutMeasures,
        fillIncompleteMeasures = other.fillIncompleteMeasures ?: fillIncompleteMeasures,
        mix = (mix ?: MixConfig()).overriddenBy(other.mix),
        dynamics = (dynamics ?: DynamicsConfig()).overriddenBy(other.dynamics),
        piano = other.piano ?: piano,
        beat = other.beat ?: beat,
    )
}

/** Levels of the part files with every value filled in. */
data class Levels(
    val focusDb: Double,
    val otherVoicesDb: Double,
    val accompanimentDb: Double,
    val pan: Double,
    val beatDb: Double,
    val pianoDb: Double
)
