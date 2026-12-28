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
import java.math.BigDecimal
import repetitor.core.FragmentException
import repetitor.core.RepetitorException
import repetitor.core.edit.DynamicsSettings
import repetitor.core.edit.Fragment
import repetitor.core.planning.PracticePlanner

/** Voices that sing the same in a fragment and get one part file there; see [FragmentOverride.togetherAs]. */
data class TogetherConfig(
    /** Used in the file name instead of the labels of the voices. */
    val label: String = "",
    /** The voices whose notes are played for all of them, named as in [FragmentOverride.voices]; every voice when not set. */
    val notesFrom: List<String>? = null,
)

/** What is different for some of the voices in a fragment; see [FragmentConfig.forVoices]. */
data class FragmentOverride(
    /** Labels or names of parts, or names of sections; see [PracticePlanner.overrides]. */
    val voices: List<String> = emptyList(),
    /** These are as in [FragmentConfig]. */
    val startMeasure: Int? = null,
    val startBeat: BigDecimal? = null,
    val endMeasure: Int? = null,
    val endBeforeBeat: BigDecimal? = null,
    val heldNotesAtStart: String? = null,
    /** Silent in the whole fragment, and no part file. */
    val skip: Boolean? = null,
    /** One part file for all [voices]. */
    val togetherAs: TogetherConfig? = null,
)

/**
 * A part of the score that gets files of its own (see [Fragment]), e.g. a difficult passage or a song from a medley.
 * Measures are numbered as in MuseScore, beats as in the time signature.
 */
data class FragmentConfig(
    /** Used in the file names. */
    val name: String? = null,
    /** The first measure; the start of the score when not set. */
    val startMeasure: Int? = null,
    /** The beat of the first measure to start at, e.g. 4 for a pickup; 4.5 is halfway beat 4. */
    val startBeat: BigDecimal? = null,
    /** The last measure; the end of the score when not set. */
    val endMeasure: Int? = null,
    /** The first beat of the last measure that is not in the fragment; the whole measure is when not set. */
    val endBeforeBeat: BigDecimal? = null,
    /** "omit" or "play" (strike again): notes that began before the start and still sound there (see [HeldNotes]). */
    val heldNotesAtStart: String? = null,
    /** The files to make: labels or names of voices, and "TUTTI" for the tutti file; all files when not set. See [PracticePlanner.select]. */
    val onlyFor: List<String>? = null,
    /** These four are for the part files and the tutti file; what is in [part] and [tutti] goes before them. */
    val speeds: List<Speed>? = null,
    val leadInMeasures: Int? = null,
    val leadOutMeasures: Int? = null,
    val fillIncompleteMeasures: String? = null,
    /** What is different in the part files of this fragment. */
    val part: PartFileConfig? = null,
    /** What is different in the tutti file of this fragment. */
    val tutti: TuttiFileConfig? = null,
    /** The voices that start or end elsewhere, or are not in this fragment. */
    val overrides: List<FragmentOverride>? = null,
) {
    @get:JsonIgnore
    val heldNotes: HeldNotes
        get() = try {
            DynamicsSettings.parseEnum("Fragment '$name': heldNotesAtStart", heldNotesAtStart, HeldNotes.OMIT)
        } catch (e: RepetitorException) {
            throw FragmentException(e.message!!, e)
        }

    /** The name as used in file names: without characters that are not allowed there. */
    @get:JsonIgnore
    val fileName: String get() = name.orEmpty().trim().replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_")

    /** [part] and [tutti] with the settings for both filled in. */
    @get:JsonIgnore
    val ownPart: PartFileConfig get() = PartFileConfig(speeds, leadInMeasures, leadOutMeasures, fillIncompleteMeasures).overriddenBy(part)

    @get:JsonIgnore
    val ownTutti: TuttiFileConfig get() = TuttiFileConfig(speeds, leadInMeasures, leadOutMeasures, fillIncompleteMeasures).overriddenBy(tutti)

    /** This fragment for the voices of [override]. A measure and its beat go together, so a new measure does not get the old beat. */
    fun forVoices(override: FragmentOverride): FragmentConfig {
        val ownStart = override.startMeasure != null
        val ownEnd = override.endMeasure != null
        return copy(
            startMeasure = if (ownStart) override.startMeasure else startMeasure,
            startBeat = if (ownStart) override.startBeat else startBeat,
            endMeasure = if (ownEnd) override.endMeasure else endMeasure,
            endBeforeBeat = if (ownEnd) override.endBeforeBeat else endBeforeBeat,
            heldNotesAtStart = override.heldNotesAtStart ?: heldNotesAtStart,
        )
    }

    /** "measure 1 to measure 16 before beat 4, only for S1, A; B: measure 1 to measure 17; A2: skipped". */
    fun describe(): String = (listOf(describeRange() + onlyFor?.let { ", only for ${it.joinToString()}" }.orEmpty()) +
            overrides.orEmpty().map { "${it.voices.joinToString()}: ${describe(it)}" })
        .joinToString("; ")

    private fun describe(override: FragmentOverride): String {
        if (override.skip == true) return "skipped"
        val together = override.togetherAs ?: return forVoices(override).describeRange()
        val ownRange = override.startMeasure != null || override.endMeasure != null
        return listOfNotNull(
            "together as ${together.label}",
            together.notesFrom?.let { "notes from ${it.joinToString()}" },
            forVoices(override).describeRange().takeIf { ownRange },
        ).joinToString(", ")
    }

    private fun describeRange(): String {
        val start =
            listOfNotNull(startMeasure?.let { "measure $it" } ?: "the start", startBeat?.let { "beat ${it.toPlainString()}" }).joinToString(" ")
        val end = listOfNotNull(endMeasure?.let { "measure $it" } ?: "the end",
            endBeforeBeat?.let { "before beat ${it.toPlainString()}" }).joinToString(" ")
        return "$start to $end"
    }

    /** This fragment with [other] (from the command line) over its own settings for the files. */
    fun overriddenBy(other: Config): FragmentConfig {
        val part = ownPart.overriddenBy(other.part)
        val tutti = ownTutti.overriddenBy(other.tutti)
        return copy(
            speeds = null, leadInMeasures = null, leadOutMeasures = null, fillIncompleteMeasures = null,
            part = part.copy(mix = part.mix.takeIf { it != MixConfig() }, dynamics = part.dynamics.takeIf { it != DynamicsConfig() })
                .takeIf { it != PartFileConfig() },
            tutti = tutti.copy(mix = tutti.mix.takeIf { it != TuttiMixConfig() }, dynamics = tutti.dynamics.takeIf { it != TuttiDynamicsConfig() })
                .takeIf { it != TuttiFileConfig() },
        )
    }
}

/** What happens to notes that began before the start of a fragment and still sound there. */
enum class HeldNotes { OMIT, PLAY }
