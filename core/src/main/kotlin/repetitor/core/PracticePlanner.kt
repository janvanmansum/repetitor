package repetitor.core

/** One practice file to make: [label] ends up in the file name, e.g. "Stuk-S1.mp3". */
data class Variant(val label: String, val description: String, val mix: Mix)

enum class Role { VOICE, ACCOMPANIMENT, CLICK, SKIPPED }

/** Decides which practice files to make for a score, and with which mix. */
class PracticePlanner(private val config: Config) {
    private val levels = config.levels

    fun role(part: Part): Role = when {
        part.name in config.skip -> Role.SKIPPED
        part.isGeneratedClick -> Role.CLICK
        config.voices?.contains(part.name) ?: part.isVoice -> Role.VOICE
        else -> Role.ACCOMPANIMENT
    }

    fun voices(score: Score): List<Part> = score.parts.filter { role(it) == Role.VOICE }

    /** Why no click track is added, or null if it is. */
    fun clickSkipReason(score: Score): String? = when {
        !config.clickEnabled -> "off"
        score.parts.any { it.isGeneratedClick } -> "already added"
        else -> score.parts.firstOrNull { it.instrumentId == ClickTrack.INSTRUMENT_ID && role(it) != Role.SKIPPED }
            ?.let { "the score has its own wood blocks (${it.name}); add \"${it.name}\" to 'skip' to use the click track instead" }
    }

    /** The score with a click track added, if the settings ask for one; see [clickSkipReason]. */
    fun prepare(score: Score): Score =
        if (clickSkipReason(score) == null) ClickTrack.addTo(score, config.click?.groups.orEmpty()) else score

    fun label(part: Part): String = config.labels[part.name] ?: abbreviate(part.name)

    /**
     * @param only labels or part names (any case) to make files for; empty means all voices
     * @param tutti also make a file with all voices at the level saved in the score
     * @param minusOne also make, for each voice, a file without that voice
     */
    fun plan(score: Score, only: Collection<String> = emptyList(), tutti: Boolean = true, minusOne: Boolean = false): List<Variant> {
        val voices = voices(score)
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

        return buildList {
            for (voice in selected) {
                val label = labels.getValue(voice)
                add(Variant(label, "${voice.name} prominent", focusMix(score, voice)))
                if (minusOne) add(Variant("$label-minus", "without ${voice.name}", minusOneMix(score, voice)))
            }
            if (tutti && voices.size > 1) add(Variant(tuttiLabel(labels.values), "all voices", tuttiMix(score)))
        }
    }

    private fun mix(score: Score, voiceSetting: (Part) -> TrackSetting, accompaniment: TrackSetting): Mix =
        score.parts.associate { part ->
            part.id to when (role(part)) {
                Role.SKIPPED -> TrackSetting(mute = true)
                Role.VOICE -> voiceSetting(part)
                Role.ACCOMPANIMENT -> accompaniment
                Role.CLICK -> TrackSetting(levels.clickDb)
            }
        }

    private fun focusMix(score: Score, focus: Part): Mix {
        val pan = levels.pan.takeIf { it != 0.0 }
        return mix(score, { part ->
            if (part == focus) TrackSetting(levels.focusDb, pan?.let { -it })
            else TrackSetting(levels.otherVoicesDb, pan)
        }, TrackSetting(levels.accompanimentDb))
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
