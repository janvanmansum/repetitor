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

import repetitor.core.config.Config
import repetitor.core.edit.PlayAlongPianoTrack
import repetitor.core.score.Part
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.Sound

/** What the settings say about each part of a score: what it is for, what it is called, and its sound. */
internal class PartSettings(private val config: Config) {
    fun role(part: Part): Role = when {
        part.name in config.skip -> Role.SKIPPED
        part.isGeneratedBeat -> Role.BEAT
        PlayAlongPianoTrack.voiceOf(part) != null -> Role.PIANO
        config.voices?.contains(part.name) ?: part.isVoice -> Role.VOICE
        else -> Role.ACCOMPANIMENT
    }

    fun voices(score: Score): List<Part> = score.parts.filter { role(it) == Role.VOICE }

    fun label(part: Part): String = config.labels[part.name] ?: abbreviate(part.name)

    /** Whether [wanted] is the name or the label of [part], in upper or lower case. */
    fun isCalled(part: Part, wanted: String): Boolean = part.name.equals(wanted, true) || label(part).equals(wanted, true)

    /** The sound the settings choose for [part], or null to keep the one in the score. */
    fun sound(part: Part): Sound? = config.sound?.instruments?.sound(part.name)

    companion object {
        /** "Soprano 2" -> "S2", "Mezzo Soprano" -> "MS". */
        fun abbreviate(name: String): String =
            name.split(' ', '-', '_').filter { it.isNotEmpty() }.joinToString("") { word ->
                if (word.all { it.isDigit() }) word else word.first().uppercase()
            }
    }
}
