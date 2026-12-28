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
import repetitor.core.edit.BeatTrack
import repetitor.core.edit.DynamicsSettings
import repetitor.core.edit.LeadMeasures

/** Levels in dB of the tutti file, relative to the mix saved in the score. The voices are as in the score. */
data class TuttiMixConfig(
    /** Gain of the parts that are not voices (piano, wood blocks, ...). */
    val accompanimentDb: Double? = null,
    /** Gain of the beat track that repetitor adds. */
    val beatDb: Double? = null,
) {
    fun overriddenBy(other: TuttiMixConfig?): TuttiMixConfig = if (other == null) this else TuttiMixConfig(
        accompanimentDb = other.accompanimentDb ?: accompanimentDb,
        beatDb = other.beatDb ?: beatDb,
    )
}

/** The dynamics of the tutti file. */
data class TuttiDynamicsConfig(
    /** "p-f": softer and louder markings are moved to these levels. */
    val range: String? = null,
) {
    fun overriddenBy(other: TuttiDynamicsConfig?): TuttiDynamicsConfig = if (other == null) this else TuttiDynamicsConfig(
        range = other.range ?: range,
    )

    fun settings(): DynamicsSettings = DynamicsSettings(range = DynamicsSettings.parseRange(range))
}

/** The tutti file: all voices, as balanced in the score (and by the sections). */
@JsonPropertyOrder("speeds", "leadInMeasures", "leadOutMeasures", "fillIncompleteMeasures", "mix", "dynamics", "beat")
data class TuttiFileConfig(
    /** A file is made at each of these speeds. Replaced as a whole by a later layer. */
    val speeds: List<Speed>? = null,
    /** Measures added before the score, to get ready (see [LeadMeasures]). */
    val leadInMeasures: Int? = null,
    /** Measures added after the score, e.g. for playing on repeat. */
    val leadOutMeasures: Int? = null,
    /** "auto" or "always": when a pickup and a short last measure are filled up (see [FillMeasures]). */
    val fillIncompleteMeasures: String? = null,
    val mix: TuttiMixConfig? = null,
    val dynamics: TuttiDynamicsConfig? = null,
    /** Add a beat track (see [BeatTrack]). */
    val beat: Boolean? = null,
) {
    fun overriddenBy(other: TuttiFileConfig?): TuttiFileConfig = if (other == null) this else TuttiFileConfig(
        speeds = other.speeds ?: speeds,
        leadInMeasures = other.leadInMeasures ?: leadInMeasures,
        leadOutMeasures = other.leadOutMeasures ?: leadOutMeasures,
        fillIncompleteMeasures = other.fillIncompleteMeasures ?: fillIncompleteMeasures,
        mix = (mix ?: TuttiMixConfig()).overriddenBy(other.mix),
        dynamics = (dynamics ?: TuttiDynamicsConfig()).overriddenBy(other.dynamics),
        beat = other.beat ?: beat,
    )

    companion object {
        /** The label of the tutti file, as in Stuk-TUTTI.mp3. */
        const val LABEL = "TUTTI"
    }
}

/** Levels of the tutti file with every value filled in. */
data class TuttiLevels(val accompanimentDb: Double, val beatDb: Double)
