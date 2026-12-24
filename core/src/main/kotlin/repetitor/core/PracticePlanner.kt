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

import kotlin.math.log10

/**
 * One practice file to make: [label] ends up in the file name, e.g. "Stuk-S1.mp3".
 *
 * @param score the score to use for this file when it differs from the others (e.g. changed dynamics); null for the common one
 * @param voice the voice the file is for; null for the tutti file
 * @param speed the speed of the file; [score] already has it, and the measures before and after it
 * @param soundProfile the MuseScore sound profile to export the file with; null for the one of the score
 */
data class Variant(
    val label: String,
    val description: String,
    val mix: Mix,
    val score: Score? = null,
    val voice: Part? = null,
    val speed: Speed = Speed.NORMAL,
    val soundProfile: String? = null,
    /** The name of the fragment the file is of, as used in the file name; null for the whole score. */
    val fragment: String? = null,
    /** What does not sound in the fragment as it does in the whole score. */
    val warnings: List<String> = emptyList(),
) {
    /** What comes after the name of the score in the file name: "S1", "S1_75pc" at another speed, "Name-S1" for a fragment. */
    val fileLabel: String get() = listOfNotNull(fragment, label).joinToString("-") + speed.suffix
}

enum class Role { VOICE, ACCOMPANIMENT, BEAT, PIANO, SKIPPED }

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
    fun sound(part: Part): Sound? {
        if (config.scoreSounds == true) return null
        val setting = config.sounds[part.name] ?: return null
        return if (setting.equals(Sound.SCORE, ignoreCase = true)) null else Sound.parse(setting)
    }

    /** Where a voice may be drowned out by a louder voice in [score] (as given, so with the dynamics of one file of [fragment]). */
    fun conflicts(score: Score, voice: Part, fragment: FragmentConfig? = null): List<Conflict> {
        val skipped = fragment?.let { skippedIn(score, it) }.orEmpty()
        return Dynamics.conflicts(score, voice, voices(score).filter { it != voice && it !in skipped })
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
        val where = "'sections' in ${Config.scoreConfigPath(score.path).fileName} or ${Config.defaultsPath()}"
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

    /** Which files to make: [only], [parts] and [tutti] as in [plan]. */
    data class Selection(val only: List<String>, val parts: Boolean, val tutti: Boolean)

    /**
     * What is left of [asked] for [fragment]: the files that are also in its [FragmentConfig.onlyFor], without those of
     * the voices that are skipped in it.
     *
     * @return null when there are none
     */
    fun select(score: Score, fragment: FragmentConfig, asked: Selection): Selection? {
        val chosen = if (asked.only.isEmpty()) voices(score) else findVoices(score, asked.only)
        val skipped = skippedIn(score, fragment)
        if (fragment.onlyFor == null && skipped.isEmpty()) return asked
        val onlyFor = fragment.onlyFor ?: (voices(score).map(::label) + TUTTI_LABEL)
        val (tuttiNames, voiceNames) = onlyFor.partition { it.equals(TUTTI_LABEL, true) }
        val allowed = findVoices(score, voiceNames, "Fragment '${fragment.name}': onlyFor: ", ", $TUTTI_LABEL")
        val selected = if (asked.parts) chosen.filter { it in allowed && it !in skipped } else emptyList()
        val tutti = asked.tutti && tuttiNames.isNotEmpty()
        return Selection(selected.map(::label), selected.isNotEmpty(), tutti).takeIf { it.parts || it.tutti }
    }

    /**
     * The overrides of [fragment], by the id of the part they are for. A name in [FragmentOverride.voices] is the label
     * of a voice, the name of a part, or else the name of a section. A play-along piano has the override of its voice.
     */
    fun overrides(score: Score, fragment: FragmentConfig): Map<String, FragmentOverride> {
        val overrides = fragment.overrides.orEmpty()
        if (overrides.isEmpty()) return emptyMap()
        fun fail(why: String): Nothing = throw RepetitorException("Fragment '${fragment.name}': overrides: $why")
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
        for (override in overrides) for (part in override.voices.flatMap(::find).distinct()) {
            if (result.put(part.id, override) != null) fail("${part.name} is in more than one of them")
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

    /** The voices that are silent in the whole [fragment]. */
    private fun skippedIn(score: Score, fragment: FragmentConfig): List<Part> {
        val overrides = overrides(score, fragment)
        return voices(score).filter { overrides[it.id]?.skip == true }
    }

    /** [fragment] cut out of [score], with its overrides. */
    fun cut(score: Score, fragment: FragmentConfig): Cut = Fragment.cut(score, fragment, overrides(score, fragment))

    /** The voices with these labels or part names (any case), in the order of the score; an error when one does not exist. */
    private fun findVoices(score: Score, names: Collection<String>, where: String = "", alsoKnown: String = ""): List<Part> {
        val voices = voices(score)
        fun Part.isCalled(wanted: String) = name.equals(wanted, true) || label(this).equals(wanted, true)
        val unknown = names.filter { wanted -> voices.none { it.isCalled(wanted) } }
        if (unknown.isNotEmpty()) {
            throw RepetitorException("${where}Unknown voice(s): ${unknown.joinToString()}. Known: ${voices.joinToString { label(it) }}$alsoKnown")
        }
        return voices.filter { v -> names.any { v.isCalled(it) } }
    }

    /**
     * A file for each voice and the tutti file, each at all of its speeds.
     *
     * @param only labels or part names (any case) to make files for; empty means all voices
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
                labels.values.filter { it.equals(TUTTI_LABEL, true) } // the tutti file has that label
        if (duplicates.isNotEmpty()) {
            throw RepetitorException(
                "Several voices get the label ${duplicates.joinToString()}. " +
                        "Set 'labels:' in ${Config.scoreConfigPath(score.path)} (see 'repetitor init')."
            )
        }

        val chosen = if (only.isEmpty()) voices else findVoices(score, only)
        if (tutti && !parts && voices.size < 2) {
            throw RepetitorException("${score.path.fileName} has one voice, so there is no file with all voices")
        }
        val sectionDb = sections(score).flatMap { s -> s.voices.map { it to s.gainDb } }.toMap()
        val selected = if (parts) chosen else emptyList()

        return buildList {
            for (voice in selected) {
                val label = labels.getValue(voice)
                addAll(
                    files(
                        score, speeds, lead, fragment, Variant(
                            label,
                            "${voice.name} prominent",
                            focusMix(score, voice, sectionDb),
                            if (dynamics.changesScore) Dynamics.apply(score, dynamics, voice, ::role) else null,
                            voice,
                            soundProfile = config.partSoundProfile
                        )
                    )
                )
            }
            if (tutti && voices.size > 1) {
                addAll(
                    files(
                        score, tuttiSpeeds, tuttiLead, fragment, Variant(
                            TUTTI_LABEL,
                            "all voices",
                            tuttiMix(score, sectionDb),
                            if (tuttiDynamics.changesScore) Dynamics.apply(score, tuttiDynamics, null, ::role) else null,
                            soundProfile = config.tuttiSoundProfile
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

    /** @param sectionDb the gain of each voice from its section; see [sections] */
    private fun focusMix(score: Score, focus: Part, sectionDb: Map<Part, Double>): Mix {
        val pan = levels.pan.takeIf { it != 0.0 }
        return mix(score, { part ->
            if (part == focus) TrackSetting(levels.focusDb, pan?.let { -it })
            else TrackSetting(levels.otherVoicesDb + sectionDb.getValue(part), pan)
        }, TrackSetting(levels.accompanimentDb), beatSetting(config.beatInParts, levels.beatDb), { piano ->
            if (PlayAlongPianoTrack.voiceOf(piano) == focus.name) TrackSetting(levels.pianoDb, pan?.let { -it })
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
        /** The label of the tutti file, as in Stuk-TUTTI.mp3. */
        const val TUTTI_LABEL = "TUTTI"

        /** "Soprano 2" -> "S2", "Mezzo Soprano" -> "MS". */
        fun abbreviate(name: String): String =
            name.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString("") { word ->
                if (word.all { it.isDigit() }) word else word.first().uppercase()
            }
    }
}
