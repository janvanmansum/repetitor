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

import kotlin.math.log10
import kotlin.math.pow
import repetitor.core.FragmentException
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
import repetitor.core.score.Mix
import repetitor.core.score.Part
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.Sound
import repetitor.core.score.TrackSetting

/**
 * One practice file to make: [label] ends up in the file name, e.g. "Stuk-S1.mp3".
 *
 * @param score the score to use for this file when it differs from the others (e.g. changed dynamics); null for the common one
 * @param voices the voices the file is for: one, or those heard as one in a fragment; empty for the tutti file
 * @param speed the speed of the file; [score] already has it, and the measures before and after it
 */
data class Variant(
    val label: String,
    val description: String,
    val mix: Mix,
    val score: Score? = null,
    val voices: List<Part> = emptyList(),
    val speed: Speed = Speed.NORMAL,
    /** The name of the fragment the file is of, as used in the file name; null for the whole score. */
    val fragment: String? = null,
    /** What does not sound in the fragment as it does in the whole score. */
    val warnings: List<String> = emptyList(),
) {
    /** What comes after the name of the score in the file name: "S1", "S1_75pc" at another speed, "Name-S1" for a fragment. */
    val fileLabel: String get() = listOfNotNull(fragment, label).joinToString("-") + speed.suffix
}

/**
 * A section as found in a score: its voices, and the gain each of them gets so that the sections relate as their
 * sizes and a split section is as loud as an unsplit one.
 */
data class Section(val name: String, val size: Double, val voices: List<Part>, val gainDb: Double)

/** Decides which practice files to make for a score, and with which mix. */
class PracticePlanner(private val config: Config) {
    private val levels = config.levels
    private val tuttiLevels = config.tuttiLevels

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

    fun role(part: Part): Role = when {
        part.name in config.skip -> Role.SKIPPED
        part.isGeneratedBeat -> Role.BEAT
        PlayAlongPianoTrack.voiceOf(part) != null -> Role.PIANO
        config.voices?.contains(part.name) ?: part.isVoice -> Role.VOICE
        else -> Role.ACCOMPANIMENT
    }

    fun voices(score: Score): List<Part> = score.parts.filter { role(it) == Role.VOICE }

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

    /** The sound the settings choose for [part], or null to keep the one in the score. */
    fun sound(part: Part): Sound? = config.sound?.instruments?.sound(part.name)

    /** Where a voice may be drowned out by a louder voice in [score] (as given, so with the dynamics of one file of [fragment]). */
    fun conflicts(score: Score, voice: Part, fragment: FragmentConfig? = null): List<Conflict> {
        val others = partFiles(score, fragment).filter { voice !in it.voices }.flatMap { it.sounding }
        return Conflicts.find(score, voice, others)
    }

    /**
     * The sections of [score] that have voices in it. Fails when a voice is in no section or in two, or a section
     * has no valid size.
     *
     * A section of size n with k voices gets 10*log10(n/k) dB per voice (voices add up as independent sources),
     * relative to the average size of these sections; with equal sizes that is -3 dB for each of 2 voices.
     */
    fun sections(score: Score): List<Section> {
        val configured = config.sections.orEmpty()
        val where = "'sections' in ${ConfigFiles.scoreConfigPath(score.path).fileName} or ${ConfigFiles.defaultsPath()}"
        configured.forEach { (name, section) ->
            val size = section.size ?: throw RepetitorException("Section '$name' has no size; set it in $where")
            if (!(size > 0)) throw RepetitorException("Section '$name' has size $size; it must be more than 0")
        }
        val inSections = configured.flatMap { (name, s) -> s.voices.map { it to name } }.groupBy({ it.first }, { it.second })
        inSections.filterValues { it.size > 1 }.entries.firstOrNull()?.let { (voice, names) ->
            throw RepetitorException("'$voice' is in several sections (${names.joinToString()}); fix $where")
        }
        val voices = voices(score)
        val missing = voices.filter { it.name !in inSections }
        if (missing.isNotEmpty()) {
            throw RepetitorException(
                "Not in a section: ${missing.joinToString { it.name }}. Add to $where (see 'repetitor init')."
            )
        }
        val found = configured.mapNotNull { (name, section) ->
            voices.filter { it.name in section.voices }.takeIf { it.isNotEmpty() }?.let { Triple(name, section.size!!, it) }
        }
        val average = found.map { it.second }.average()
        return found.map { (name, size, parts) ->
            Section(name, size, parts, 10 * log10(size / average) - 10 * log10(parts.size.toDouble()))
        }
    }

    /**
     * For `repetitor init`: the configured sections that have voices in [score], with only those voices, plus a
     * section of its own for each voice that is in none; and whether every voice was in a section already.
     */
    fun sectionsForInit(score: Score): Pair<Map<String, SectionConfig>, Boolean> {
        val voices = voices(score).map { it.name }
        val configured = config.sections.orEmpty()
            .mapValues { (_, s) -> s.copy(voices = s.voices.filter { it in voices }) }
            .filterValues { it.voices.isNotEmpty() }
        val missing = voices.filter { v -> configured.values.none { v in it.voices } }
        val own = missing.associate { v -> v.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-') to SectionConfig(1.0, listOf(v)) }
        return (configured + own) to missing.isEmpty()
    }

    fun label(part: Part): String = config.labels[part.name] ?: abbreviate(part.name)

    /**
     * A part file to make: for one voice, or for voices that sing together in a fragment.
     *
     * @param voices the voices it is for
     * @param sounding those of [voices] whose notes sound in it
     */
    private class PartFile(val label: String, val voices: List<Part>, val sounding: List<Part>)

    /** The part files of [score], or of a [fragment] of it, in the order of the score. */
    private fun partFiles(score: Score, fragment: FragmentConfig?): List<PartFile> {
        val overrides = fragment?.let { overrides(score, it) }.orEmpty()
        fun sounds(voice: Part) = overrides[voice.id]?.skip != true
        val files = voices(score).groupBy { overrides[it.id]?.togetherAs ?: it.id }.values.mapNotNull { voices ->
            val together = overrides[voices.first().id]?.togetherAs
            val sounding = voices.filter(::sounds)
            if (sounding.isEmpty()) null else PartFile(together?.label ?: label(voices.first()), voices, sounding)
        }
        for (together in fragment?.overrides.orEmpty().mapNotNull { it.togetherAs }) {
            if (files.count { it.label.equals(together.label, true) } > 1) {
                throw FragmentException("Fragment '${fragment?.name}': several files would get the label ${together.label}; change it in 'togetherAs'")
            }
        }
        return files
    }

    private fun Part.isCalled(wanted: String) = name.equals(wanted, true) || label(this).equals(wanted, true)

    /** Those of [files] with one of these [names]: the label of the file, or the label or name of a voice it is for. */
    private fun find(files: List<PartFile>, names: Collection<String>): List<PartFile> =
        files.filter { f -> names.any { wanted -> f.label.equals(wanted, true) || f.voices.any { it.isCalled(wanted) } } }

    /** An error when one of [names] is not a voice of [score] and not a label for voices together in one of [fragments]. */
    private fun checkNames(score: Score, names: Collection<String>, fragments: List<FragmentConfig>, where: String = "", alsoKnown: String = "") {
        val voices = voices(score)
        val together = fragments.flatMap { it.overrides.orEmpty() }.mapNotNull { it.togetherAs?.label }
        val unknown = names.filter { wanted -> voices.none { it.isCalled(wanted) } && together.none { it.equals(wanted, true) } }
        if (unknown.isNotEmpty()) {
            val known = (voices.map(::label) + together).distinct()
            val message = "${where}Unknown voice(s): ${unknown.joinToString()}. Known: ${known.joinToString()}$alsoKnown"
            throw if (where.isEmpty()) RepetitorException(message) else FragmentException(message) // without where: from the command line
        }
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
        checkNames(score, asked.only, config.fragments.orEmpty() + listOfNotNull(fragment))
        val files = partFiles(score, fragment)
        val onlyFor = fragment?.onlyFor
        if (asked.only.isEmpty() && onlyFor == null && fragment?.overrides.isNullOrEmpty()) return asked
        val (tuttiNames, voiceNames) = onlyFor.orEmpty().partition { it.equals(TuttiFileConfig.LABEL, true) }
        checkNames(score, voiceNames, listOfNotNull(fragment), "Fragment '${fragment?.name}': onlyFor: ", ", ${TuttiFileConfig.LABEL}")
        val allowed = if (onlyFor == null) files else find(files, voiceNames)
        val chosen = if (asked.only.isEmpty()) allowed else find(allowed, asked.only)
        val selected = if (asked.parts) chosen else emptyList()
        val tutti = asked.tutti && (onlyFor == null || tuttiNames.isNotEmpty())
        return Selection(selected.map { it.label }, selected.isNotEmpty(), tutti).takeIf { it.parts || it.tutti }
    }

    /**
     * The overrides of [fragment], by the id of the part they are for. A name in [FragmentOverride.voices] is the label
     * of a voice, the name of a part, or else the name of a section. A play-along piano has the override of its voice.
     * Voices in a [FragmentOverride.togetherAs] whose notes are not used are skipped.
     */
    fun overrides(score: Score, fragment: FragmentConfig): Map<String, FragmentOverride> {
        val overrides = fragment.overrides.orEmpty()
        if (overrides.isEmpty()) return emptyMap()
        fun fail(why: String): Nothing = throw FragmentException("Fragment '${fragment.name}': overrides: $why")
        val voices = voices(score)
        val parts = score.parts.filter { !it.isGeneratedBeat && PlayAlongPianoTrack.voiceOf(it) == null }
        val sections = config.sections.orEmpty().mapValues { (_, s) -> voices.filter { it.name in s.voices } }.filterValues { it.isNotEmpty() }

        fun find(wanted: String): List<Part> =
            parts.filter { it.name.equals(wanted, true) || it in voices && label(it).equals(wanted, true) }
                .ifEmpty { sections.filterKeys { it.equals(wanted, true) }.values.flatten() }
                .ifEmpty {
                    val known = voices.map(::label) + (parts - voices.toSet()).map { it.name } + sections.keys
                    fail("unknown voice: $wanted. Known: ${known.joinToString()}")
                }

        val result = mutableMapOf<String, FragmentOverride>()
        for (override in overrides) {
            val found = override.voices.flatMap(::find).distinct()
            val together = override.togetherAs
            val sounding = together?.notesFrom?.flatMap(::find) ?: found
            if (together != null) {
                found.firstOrNull { it !in voices }?.let { fail("togetherAs ${together.label}: ${it.name} is not a voice") }
                (sounding - found.toSet()).firstOrNull()?.let {
                    fail("togetherAs ${together.label}: notesFrom has ${it.name}, which is not in its voices (${override.voices.joinToString()})")
                }
            }
            for (part in found) {
                val own = if (part in sounding) override else override.copy(skip = true)
                if (result.put(part.id, own) != null) fail("${part.name} is in more than one of them")
            }
        }
        if (voices.isNotEmpty() && voices.all { result[it.id]?.skip == true }) fail("every voice is skipped")
        for (part in score.parts) when (role(part)) {
            Role.PIANO -> voices.firstOrNull { it.name == PlayAlongPianoTrack.voiceOf(part) }?.let { result[it.id] }?.let { result[part.id] = it }
            // Does not sound in any file, so the fragment need not be long enough for it.
            Role.SKIPPED -> result[part.id] = FragmentOverride(skip = true)
            else -> Unit
        }
        return result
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
        val labels = voices.associateWith(::label)
        val duplicates = labels.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys +
                labels.values.filter { it.equals(TuttiFileConfig.LABEL, true) } // the tutti file has that label
        if (duplicates.isNotEmpty()) {
            throw RepetitorException(
                "Several voices get the label ${duplicates.joinToString()}. " +
                        "Set 'labels:' in ${ConfigFiles.scoreConfigPath(score.path)} (see 'repetitor init')."
            )
        }

        checkNames(score, only, listOfNotNull(fragment))
        val files = partFiles(score, fragment)
        val chosen = if (only.isEmpty()) files else find(files, only)
        if (tutti && !parts && voices.size < 2) {
            throw RepetitorException("${score.path.fileName} has one voice, so there is no file with all voices")
        }
        val sectionDb = voiceGains(score, files)
        val selected = if (parts) chosen else emptyList()

        return buildList {
            for (file in selected) {
                addAll(
                    files(
                        score, speeds, lead, fragment, Variant(
                            file.label,
                            "${file.sounding.joinToString(" + ") { it.name }} prominent",
                            focusMix(score, file.sounding, sectionDb),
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
                            tuttiMix(score, sectionDb),
                            if (tuttiDynamics.changesScore) Dynamics.apply(score, tuttiDynamics, emptyList(), ::role) else null
                        )
                    )
                )
            }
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

    /**
     * @param beat the setting of the beat track
     * @param piano the setting of a play-along piano part; muted unless given
     */
    private fun mix(
        score: Score,
        voiceSetting: (Part) -> TrackSetting,
        accompaniment: TrackSetting,
        beat: TrackSetting,
        piano: (Part) -> TrackSetting = { TrackSetting(mute = true) },
    ): Mix =
        score.parts.associate { part ->
            part.id to when (role(part)) {
                Role.SKIPPED -> TrackSetting(mute = true)
                Role.VOICE -> voiceSetting(part).copy(sound = sound(part))
                Role.ACCOMPANIMENT -> accompaniment.copy(sound = sound(part))
                Role.BEAT -> beat
                Role.PIANO -> piano(part)
            }
        }

    /**
     * The gain of each voice from its section (see [sections]). Voices together in one of [files] have their gains
     * added up and shared out among those that sound, so that they are as loud as all of them.
     */
    private fun voiceGains(score: Score, files: List<PartFile>): Map<Part, Double> {
        val gains = sections(score).flatMap { s -> s.voices.map { it to s.gainDb } }.toMap()
        val together = files.filter { it.voices.size > 1 }.flatMap { file ->
            val total = file.voices.sumOf { 10.0.pow(gains.getValue(it) / 10) }
            file.sounding.map { it to 10 * log10(total / file.sounding.size) }
        }
        return gains + together
    }

    /**
     * @param focus the voices the file is for; several are together as loud as one
     * @param sectionDb the gain of each voice; see [voiceGains]
     */
    private fun focusMix(score: Score, focus: List<Part>, sectionDb: Map<Part, Double>): Mix {
        val shareDb = 10 * log10(focus.size.toDouble())
        val pan = levels.pan.takeIf { it != 0.0 }
        return mix(score, { part ->
            if (part in focus) TrackSetting(levels.focusDb - shareDb, pan?.let { -it })
            else TrackSetting(levels.otherVoicesDb + sectionDb.getValue(part), pan)
        }, TrackSetting(levels.accompanimentDb), beatSetting(config.beatInParts, levels.beatDb), { piano ->
            if (focus.any { it.name == PlayAlongPianoTrack.voiceOf(piano) }) TrackSetting(levels.pianoDb - shareDb, pan?.let { -it })
            else TrackSetting(mute = true)
        })
    }

    private fun tuttiMix(score: Score, sectionDb: Map<Part, Double>): Mix =
        mix(
            score, { TrackSetting(sectionDb.getValue(it)) }, TrackSetting(tuttiLevels.accompanimentDb),
            beatSetting(config.beatInTutti, tuttiLevels.beatDb)
        )

    /** The beat track is in the score when the part files or the tutti file have it; muted in the others. */
    private fun beatSetting(on: Boolean, gainDb: Double) = if (on) TrackSetting(gainDb) else TrackSetting(mute = true)

    companion object {
        /** "Soprano 2" -> "S2", "Mezzo Soprano" -> "MS". */
        fun abbreviate(name: String): String =
            name.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString("") { word ->
                if (word.all { it.isDigit() }) word else word.first().uppercase()
            }
    }
}
