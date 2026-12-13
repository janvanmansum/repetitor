package repetitor.core

/**
 * One practice file to make: [label] ends up in the file name, e.g. "Stuk-S1.mp3".
 *
 * @param score the score to use for this file when it differs from the others (e.g. changed dynamics); null for the common one
 * @param voice the voice the file is for; null for the file with all voices and the minus-one files
 */
data class Variant(val label: String, val description: String, val mix: Mix, val score: Score? = null, val voice: Part? = null)

enum class Role { VOICE, ACCOMPANIMENT, BEAT, PIANO, SKIPPED }

/** Decides which practice files to make for a score, and with which mix. */
class PracticePlanner(private val config: Config) {
    private val levels = config.levels
    val dynamics: DynamicsSettings = (config.dynamics ?: DynamicsConfig()).settings()

    fun role(part: Part): Role = when {
        part.name in config.skip -> Role.SKIPPED
        part.isGeneratedBeat -> Role.BEAT
        PianoTrack.voiceOf(part) != null -> Role.PIANO
        config.voices?.contains(part.name) ?: part.isVoice -> Role.VOICE
        else -> Role.ACCOMPANIMENT
    }

    fun voices(score: Score): List<Part> = score.parts.filter { role(it) == Role.VOICE }

    /** Why no beat track is added, or null if it is. */
    fun beatSkipReason(score: Score): String? = when {
        !config.beatEnabled -> "off"
        score.parts.any { it.isGeneratedBeat } -> "already added"
        else -> score.parts.firstOrNull { it.instrumentId == BeatTrack.INSTRUMENT_ID && role(it) != Role.SKIPPED }
            ?.let { "the score has its own wood blocks (${it.name}); add \"${it.name}\" to 'skip' to use the beat track instead" }
    }

    /** Why no piano parts are added, or null if they are. */
    fun pianoSkipReason(score: Score): String? = when {
        !config.pianoEnabled -> "off"
        score.parts.any { role(it) == Role.PIANO } -> "already added"
        else -> null
    }

    /** The score with a beat track and play-along pianos added, as far as the settings ask for them. */
    fun prepare(score: Score): Score {
        var prepared = score
        if (pianoSkipReason(score) == null) prepared = PianoTrack.addTo(prepared, voices(prepared))
        if (beatSkipReason(score) == null) prepared = BeatTrack.addTo(prepared, config.beat?.groups.orEmpty())
        return prepared
    }

    /** The sound the settings choose for [part], or null to keep the one in the score. */
    fun sound(part: Part): Sound? {
        if (config.scoreSounds == true) return null
        val setting = config.sounds[part.name] ?: return null
        return if (setting.equals(Sound.SCORE, ignoreCase = true)) null else Sound.parse(setting)
    }

    /** Where a voice may be drowned out by a louder voice in [score] (as given, so with the dynamics of one file). */
    fun conflicts(score: Score, voice: Part): List<Conflict> =
        Dynamics.conflicts(score, voice, voices(score).filter { it != voice })

    fun label(part: Part): String = config.labels[part.name] ?: abbreviate(part.name)

    /**
     * @param only labels or part names (any case) to make files for; empty means all voices
     * @param tutti also make a file with all voices at the level saved in the score
     * @param minusOne also make, for each voice, a file without that voice
     */
    fun plan(score: Score, only: Collection<String> = emptyList(), tutti: Boolean = true, minusOne: Boolean = false): List<Variant> {
        val voices = voices(score)
        score.parts.forEach(::sound) // fails early on a sound name that does not exist
        if (voices.isEmpty()) {
            throw RepetitorException("No voices found in ${score.path.fileName}. Use 'voices:' in the score's settings file.")
        }
        val labels = voices.associateWith(::label)
        val duplicates = labels.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (duplicates.isNotEmpty()) {
            throw RepetitorException(
                "Several voices get the label ${duplicates.joinToString()}. " +
                    "Set 'labels:' in ${Config.scoreConfigPath(score.path)} (see 'repetitor init')."
            )
        }

        val unknown = only.filter { name -> voices.none { it.name.equals(name, true) || labels[it].equals(name, true) } }
        if (unknown.isNotEmpty()) {
            throw RepetitorException("Unknown voice(s): ${unknown.joinToString()}. Known: ${labels.values.joinToString()}")
        }
        val selected = if (only.isEmpty()) voices else voices.filter { v ->
            only.any { v.name.equals(it, true) || labels[v].equals(it, true) }
        }
        val allVoicesScore by lazy { if (dynamics.changesOtherFiles) Dynamics.apply(score, dynamics, null, ::role) else null }

        return buildList {
            for (voice in selected) {
                val label = labels.getValue(voice)
                add(Variant(label, "${voice.name} prominent", focusMix(score, voice),
                    if (dynamics.changesVoiceFiles) Dynamics.apply(score, dynamics, voice, ::role) else null, voice))
                if (minusOne) add(Variant("$label-minus", "without ${voice.name}", minusOneMix(score, voice), allVoicesScore))
            }
            if (tutti && voices.size > 1) add(Variant(tuttiLabel(labels.values), "all voices", tuttiMix(score), allVoicesScore))
        }
    }

    /** @param piano the setting of a play-along piano part; muted unless given */
    private fun mix(
        score: Score,
        voiceSetting: (Part) -> TrackSetting,
        accompaniment: TrackSetting,
        piano: (Part) -> TrackSetting = { TrackSetting(mute = true) },
    ): Mix =
        score.parts.associate { part ->
            part.id to when (role(part)) {
                Role.SKIPPED -> TrackSetting(mute = true)
                Role.VOICE -> voiceSetting(part).copy(sound = sound(part))
                Role.ACCOMPANIMENT -> accompaniment.copy(sound = sound(part))
                Role.BEAT -> TrackSetting(levels.beatDb)
                Role.PIANO -> piano(part)
            }
        }

    private fun focusMix(score: Score, focus: Part): Mix {
        val pan = levels.pan.takeIf { it != 0.0 }
        return mix(score, { part ->
            if (part == focus) TrackSetting(levels.focusDb, pan?.let { -it })
            else TrackSetting(levels.otherVoicesDb, pan)
        }, TrackSetting(levels.accompanimentDb), { piano ->
            if (PianoTrack.voiceOf(piano) == focus.name) TrackSetting(levels.pianoDb, pan?.let { -it })
            else TrackSetting(mute = true)
        })
    }

    private fun minusOneMix(score: Score, left: Part): Mix =
        mix(score, { part -> TrackSetting(mute = part == left) }, TrackSetting())

    private fun tuttiMix(score: Score): Mix = mix(score, { TrackSetting() }, TrackSetting())

    companion object {
        /** "Soprano 2" -> "S2", "Mezzo Soprano" -> "MS". */
        fun abbreviate(name: String): String =
            name.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString("") { word ->
                if (word.all { it.isDigit() }) word else word.first().uppercase()
            }

        /** Labels S1, S2, A, T, Bar, B -> "SATB", as in the old Python version. */
        fun tuttiLabel(labels: Collection<String>): String {
            val letters = labels.map { it.first().uppercaseChar() }.toSet()
            val label = "SATB".filter { it in letters } + (letters - "SATB".toSet()).sorted().joinToString("")
            return if (label.length > 1) label else "tutti"
        }
    }
}
