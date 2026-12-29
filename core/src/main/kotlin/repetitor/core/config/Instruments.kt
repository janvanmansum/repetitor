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

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonValue
import com.fasterxml.jackson.databind.JsonNode
import repetitor.core.RepetitorException
import repetitor.core.score.Sound

/**
 * The sound of each part. In a settings file this is either a mapping, or [Sound.FROM_SCORE] for the sounds chosen in the
 * score for all parts.
 *
 * @param byPart part name -> sound ("Voice Oohs", a number 0-127, or [Sound.FROM_SCORE]); a part that is not in it has the
 *   sound chosen in the score
 * @param replaces whether the sounds of an earlier layer of settings no longer count
 */
@ConsistentCopyVisibility
data class Instruments private constructor(private val byPart: Map<String, String>, private val replaces: Boolean) {
    constructor(byPart: Map<String, String>) : this(byPart, false)

    /** The sound the settings choose for the part [name], or null for the one chosen in the score. */
    fun sound(name: String): Sound? = byPart[name]?.takeUnless(::isFromScore)?.let(Sound::parse)

    fun overriddenBy(other: Instruments?): Instruments = when {
        other == null -> this
        other.replaces -> other
        else -> copy(byPart = byPart + other.byPart)
    }

    /** What to write in a settings file. */
    @JsonValue
    fun toJson(): Any = if (replaces && byPart.isEmpty()) Sound.FROM_SCORE else byPart

    companion object {
        /** The sounds chosen in the score, for all parts. */
        val FROM_SCORE = Instruments(emptyMap(), true)

        private fun isFromScore(text: String) = text.trim().equals(Sound.FROM_SCORE, ignoreCase = true)

        @JvmStatic
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        fun fromJson(value: JsonNode): Instruments = when {
            value.isObject -> Instruments(value.properties().associate { (part, sound) ->
                if (!sound.isValueNode || sound.isNull) throw RepetitorException("""The sound of "$part" must be a name, a number or ${Sound.FROM_SCORE}""")
                part to sound.asText()
            })

            value.isTextual && isFromScore(value.asText()) -> FROM_SCORE
            else -> throw RepetitorException("instruments must be ${Sound.FROM_SCORE}, or a sound for each part")
        }
    }
}
