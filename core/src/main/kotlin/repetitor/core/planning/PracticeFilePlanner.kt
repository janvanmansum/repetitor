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
package repetitor.core.planning

import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.DynamicsConfig
import repetitor.core.config.DynamicsSettings
import repetitor.core.config.FragmentConfig
import repetitor.core.config.FragmentOverride
import repetitor.core.config.Lead
import repetitor.core.config.SectionConfig
import repetitor.core.config.Speed
import repetitor.core.config.TuttiDynamicsConfig
import repetitor.core.config.TuttiFileConfig
import repetitor.core.edit.BeatTrack
import repetitor.core.edit.Conflict
import repetitor.core.edit.Conflicts
import repetitor.core.edit.Cut
import repetitor.core.edit.Dynamics
import repetitor.core.edit.Fragment
import repetitor.core.edit.LeadMeasures
import repetitor.core.edit.PlayAlongPianoTrack
import repetitor.core.edit.Tempo
import repetitor.core.score.Part
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.Sound

/** Decides which practice files to make for a score, and with which mix. */
class PracticeFilePlanner(private val config: Config) {
    private val settings = PartSettings(config)
    private val sections = Sections(config, settings)
    private val partFiles = PartFiles(config, settings)
    private val mixes = Mixes(config, settings)

    /** The dynamics of the part files. */
    val dynamics: DynamicsSettings = (config.part?.dynamics ?: DynamicsConfig()).settings()

    /** The dynamics of the tutti file. */
    val tuttiDynamics: DynamicsSettings = (config.tutti?.dynamics ?: TuttiDynamicsConfig()).settings()

    /** The speeds of the part files. */
    val speeds: List<Speed> = config.partSpeeds

    /** The speeds of the tutti file. */
    val tuttiSpeeds: List<Speed> = config.tuttiSpeeds

    /** The measures added to the part files. */
    val lead: Lead = config.partLead

    /** The measures added to the tutti file. */
    val tuttiLead: Lead = config.tuttiLead

    fun role(part: Part): Role = settings.role(part)

    fun voices(score: Score): List<Part> = settings.voices(score)

    /** The label of the file for the voice [part], or null when the settings have none; [plan] refuses such a voice. */
    fun label(part: Part): String? = settings.label(part)

    /** The sound the settings choose for [part], or null to keep the one in the score. */
    fun sound(part: Part): Sound? = settings.sound(part)

    /** The sections of [score] that have voices in it, with the gain of those voices; see [Sections.of]. */
    fun sections(score: Score): List<Section> = sections.of(score)

    /** The sections to write in the settings file of [score], and whether every voice was in one already; see [Sections.forInit]. */
    fun sectionsForInit(score: Score): Pair<Map<String, SectionConfig>, Boolean> = sections.forInit(score)

    /** The overrides of [fragment], by the id of the part they are for; see [OverrideMatcher.overrides]. */
    fun overrides(score: Score, fragment: FragmentConfig): Map<String, FragmentOverride> =
        OverrideMatcher(config, settings, score, fragment).overrides()

    /** Why no beat track is added, or null if it is. */
    fun beatSkipReason(score: Score): String? = when {
        !config.beatEnabled -> "off"
        score.parts.any { it.isGeneratedBeat } -> "already added"
        else -> score.parts.firstOrNull { it.instrumentId == BeatTrack.INSTRUMENT_ID && role(it) != Role.SKIPPED }
            ?.let { """the score has its own wood blocks (${it.name}); add "${it.name}" to 'skip' to use the beat track instead""" }
    }

    /** Why no piano parts are added, or null if they are. */
    fun pianoSkipReason(score: Score): String? = when {
        !config.playAlongPianoEnabled -> "off"
        score.parts.any { role(it) == Role.PIANO } -> "already added"
        else -> null
    }

    /** The score with a beat track and play-along pianos added, as far as the settings ask for them. */
    fun prepare(score: Score): Score {
        var prepared = score
        if (pianoSkipReason(score) == null) prepared = PlayAlongPianoTrack.addTo(prepared, voices(prepared))
        if (beatSkipReason(score) == null) prepared = BeatTrack.addTo(prepared, config.beatGroups)
        return prepared
    }

    /** Where a voice may be drowned out by a louder voice in [score] (as given, so with the dynamics of one file of [fragment]). */
    fun conflicts(score: Score, voice: Part, fragment: FragmentConfig? = null): List<Conflict> {
        val others = partFiles.of(score, fragment).filter { voice !in it.voices }.flatMap { it.sounding }
        return Conflicts.find(score, voice, others)
    }

    /** Which files to make: [only], [parts] and [tutti] as in [plan]. */
    data class Selection(val only: List<String>, val parts: Boolean, val tutti: Boolean)

    /**
     * What is left of [asked] for [fragment], or for the whole score when that is null: the files that are also in its
     * [FragmentConfig.onlyFor], without those of the voices that are skipped in it. A label for voices together in one
     * fragment can be asked for, but gives no files elsewhere.
     *
     * @return null when there are none
     */
    fun select(score: Score, fragment: FragmentConfig?, asked: Selection): Selection? {
        checkLabels(score, voices(score))
        partFiles.checkNames(score, asked.only, config.fragments.orEmpty() + listOfNotNull(fragment))
        val files = partFiles.of(score, fragment)
        val onlyFor = fragment?.onlyFor
        if (asked.only.isEmpty() && onlyFor == null && fragment?.overrides.isNullOrEmpty()) return asked
        val (tuttiNames, voiceNames) = onlyFor.orEmpty().partition { it.equals(TuttiFileConfig.LABEL, true) }
        partFiles.checkNames(score, voiceNames, listOfNotNull(fragment), "Fragment '${fragment?.name}': onlyFor: ", ", ${TuttiFileConfig.LABEL}")
        val allowed = if (onlyFor == null) files else partFiles.find(files, voiceNames)
        val chosen = if (asked.only.isEmpty()) allowed else partFiles.find(allowed, asked.only)
        val selected = if (asked.parts) chosen else emptyList()
        val tutti = asked.tutti && (onlyFor == null || tuttiNames.isNotEmpty())
        return Selection(selected.map { it.label }, selected.isNotEmpty(), tutti).takeIf { it.parts || it.tutti }
    }

    /** [fragment] cut out of [score], with its overrides. */
    fun cut(score: Score, fragment: FragmentConfig): Cut = Fragment.cut(score, fragment, overrides(score, fragment))

    /**
     * A file for each voice and the tutti file, each at all of its speeds.
     *
     * @param only labels or part names (any case) to make files for, also of voices together in [fragment]; empty means all voices
     * @param parts make the part files
     * @param tutti make the tutti file: all voices as balanced in the score. By default only when no voices are chosen.
     *   With one voice there is no tutti file; that is an error when it is all that is asked for.
     * @param fragment the part of the score to make the files of; null for the whole score. The settings of the
     *   fragment itself must already be in those of this planner (see [Config.forFragment]).
     */
    fun plan(
        score: Score,
        only: Collection<String> = emptyList(),
        parts: Boolean = true,
        tutti: Boolean = only.isEmpty(),
        fragment: FragmentConfig? = null
    ): List<Variant> {
        val voices = voices(score)
        score.parts.forEach(::sound) // fails early on a sound name that does not exist
        if (voices.isEmpty()) {
            throw RepetitorException("No voices found in ${score.path.fileName}. Use 'voices:' in the score's settings file.")
        }
        checkLabels(score, voices)

        partFiles.checkNames(score, only, listOfNotNull(fragment))
        val files = partFiles.of(score, fragment)
        val chosen = if (only.isEmpty()) files else partFiles.find(files, only)
        if (tutti && !parts && voices.size < 2) {
            throw RepetitorException("${score.path.fileName} has one voice, so there is no file with all voices")
        }
        val sectionDb = sections.voiceGains(score, files)
        val selected = if (parts) chosen else emptyList()

        return buildList {
            for (file in selected) {
                addAll(
                    files(
                        score, speeds, lead, fragment, Variant(
                            file.label,
                            "${file.sounding.joinToString(" + ") { it.name }} prominent",
                            mixes.ofPartFile(score, file.sounding, sectionDb),
                            if (dynamics.changesScore) Dynamics.apply(score, dynamics, file.sounding, ::role) else null,
                            file.sounding
                        )
                    )
                )
            }
            if (tutti && voices.size > 1) {
                addAll(
                    files(
                        score, tuttiSpeeds, tuttiLead, fragment, Variant(
                            TuttiFileConfig.LABEL,
                            "all voices",
                            mixes.ofTutti(score, sectionDb),
                            if (tuttiDynamics.changesScore) Dynamics.apply(score, tuttiDynamics, emptyList(), ::role) else null
                        )
                    )
                )
            }
        }
    }

    /** An error when one of [voices] has no label, or when several files would get the same label. */
    private fun checkLabels(score: Score, voices: List<Part>) {
        val missing = voices.filter { label(it) == null }
        if (missing.isNotEmpty()) {
            throw RepetitorException(
                "No label for: ${missing.joinToString { it.name }}. Add to 'labels' in " +
                        "${ConfigFiles.scoreConfigPath(score.path)} or ${ConfigFiles.defaultsPath()} (see 'repetitor init')."
            )
        }
        val labels = voices.associateWith(settings::labelOrName)
        val duplicates = labels.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys +
                labels.values.filter { it.equals(TuttiFileConfig.LABEL, true) } // the tutti file has that label
        if (duplicates.isNotEmpty()) {
            throw RepetitorException(
                "Several voices get the label ${duplicates.joinToString()}. " +
                        "Set 'labels:' in ${ConfigFiles.scoreConfigPath(score.path)} (see 'repetitor init')."
            )
        }
    }

    /** [variant] of [score], or of a [fragment] of it, with the measures of [lead] added, at each of [speeds]. */
    private fun files(score: Score, speeds: List<Speed>, lead: Lead, fragment: FragmentConfig?, variant: Variant): List<Variant> {
        val own = variant.score ?: score
        val cut = fragment?.let { cut(own, it) }
        val withLead = LeadMeasures.addTo(cut?.score ?: own, lead.leadIn, lead.leadOut, config.beatGroups, lead.fill, cut?.let { it.start to it.end })
        return speeds.map { speed ->
            variant.copy(
                score = Tempo.apply(withLead, speed).takeIf { it !== score }, speed = speed,
                fragment = fragment?.fileName, warnings = cut?.warnings.orEmpty()
            )
        }
    }
}
