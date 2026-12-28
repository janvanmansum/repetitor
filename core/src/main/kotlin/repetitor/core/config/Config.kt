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
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.name
import repetitor.core.FragmentException
import repetitor.core.RepetitorException
import repetitor.core.edit.BeatTrack
import repetitor.core.edit.DynamicsSettings
import repetitor.core.edit.FillMeasures
import repetitor.core.edit.Fragment
import repetitor.core.edit.HeldNotes
import repetitor.core.edit.HighNotes
import repetitor.core.edit.LeadMeasures
import repetitor.core.edit.Level
import repetitor.core.edit.OthersDynamics
import repetitor.core.edit.PianoDynamics
import repetitor.core.edit.PlayAlongPianoTrack
import repetitor.core.musescore.SoundFonts
import repetitor.core.planning.PracticePlanner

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

/** Levels of the part files with every value filled in. */
data class Levels(
    val focusDb: Double,
    val otherVoicesDb: Double,
    val accompanimentDb: Double,
    val pan: Double,
    val beatDb: Double,
    val pianoDb: Double
)

/** Levels of the tutti file with every value filled in. */
data class TuttiLevels(val accompanimentDb: Double, val beatDb: Double)

/** The number of measures added before and after the score, and when incomplete ones are filled up; see [LeadMeasures]. */
data class Lead(val leadIn: Int, val leadOut: Int, val fill: FillMeasures = FillMeasures.AUTO)

/**
 * Settings for a score, read from layers that override each other in this order: built-in defaults, the defaults
 * for every score ([defaultsPath]), the file next to the score (Name.repetitor.yml), and command-line options.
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
    fun checkedFragments(): List<FragmentConfig> {
        val fragments = fragments.orEmpty()
        val names = mutableMapOf<String, String>()
        for ((i, f) in fragments.withIndex()) {
            if (f.fileName.isEmpty()) throw FragmentException("Fragment ${i + 1} in 'fragments:' has no name")
            fun fail(why: String): Nothing = throw FragmentException("Fragment '${f.name}': $why")
            names.put(f.fileName.lowercase(), f.name!!)?.let { fail("its files would have the same names as those of fragment '$it'") }
            fun checkBeats(startMeasure: Int?, startBeat: BigDecimal?, endMeasure: Int?, endBeforeBeat: BigDecimal?, where: String = "") {
                if (startBeat != null && startMeasure == null) fail("${where}startBeat needs startMeasure")
                if (endBeforeBeat != null && endMeasure == null) fail("${where}endBeforeBeat needs endMeasure")
                if (listOfNotNull(startBeat, endBeforeBeat).any { it < BigDecimal.ONE }) fail("${where}beats are counted from 1")
            }
            checkBeats(f.startMeasure, f.startBeat, f.endMeasure, f.endBeforeBeat)
            if (f.onlyFor?.isEmpty() == true) fail("onlyFor is empty; leave it out to make all files")
            f.heldNotes
            val togetherLabels = mutableSetOf<String>()
            for ((j, o) in f.overrides.orEmpty().withIndex()) {
                if (o.voices.isEmpty()) fail("override ${j + 1} has no voices")
                checkBeats(o.startMeasure, o.startBeat, o.endMeasure, o.endBeforeBeat, "override for ${o.voices.joinToString()}: ")
                f.forVoices(o).heldNotes
                o.togetherAs?.let { together ->
                    val where = "override for ${o.voices.joinToString()}: "
                    if (o.skip == true) fail("${where}use either skip or togetherAs, not both")
                    if (together.label.isBlank()) fail("${where}togetherAs has no label")
                    if (together.label.equals(PracticePlanner.TUTTI_LABEL, true)) fail("${where}${together.label} is the label of the tutti file")
                    if (together.notesFrom?.isEmpty() == true) fail("${where}notesFrom is empty; leave it out to hear all the voices")
                    if (!togetherLabels.add(together.label.lowercase())) fail("several overrides have togetherAs with the label ${together.label}")
                }
            }
        }
        return fragments
    }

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
            val m = DEFAULT_MIX.overriddenBy(part?.mix)
            return Levels(m.focusDb!!, m.otherVoicesDb!!, m.accompanimentDb!!, m.pan!!, m.beatDb!!, m.pianoDb!!)
        }

    @get:JsonIgnore
    val tuttiLevels: TuttiLevels
        get() {
            val m = DEFAULT_TUTTI_MIX.overriddenBy(tutti?.mix)
            return TuttiLevels(m.accompanimentDb!!, m.beatDb!!)
        }

    companion object {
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
            val os = System.getProperty("os.name").lowercase()
            return when {
                os.contains("win") -> Path(System.getenv("APPDATA") ?: home, "repetitor")
                os.contains("mac") -> Path(home, "Library", "Application Support", "repetitor")
                else -> Path(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "repetitor")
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
}

/** The text of the resource [name] in this package. */
internal fun resourceText(name: String): String =
    (Config::class.java.getResourceAsStream(name) ?: error("Resource $name is missing")).use { it.readBytes().toString(Charsets.UTF_8) }

/** The size of a section as written in a settings file: 12, not 12.0. */
fun sizeText(size: Double): String = if (size == Math.floor(size)) size.toLong().toString() else size.toString()
