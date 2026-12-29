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

import repetitor.core.RepetitorException
import repetitor.core.score.Level

enum class OthersDynamics { WRITTEN, FOLLOW, CAP }
enum class PianoDynamics { WRITTEN, STEADY }

/**
 * The other voices are [levels] softer in measures where they sing [pitch] (a MIDI number, written as [name]) or higher,
 * but not softer than [floor].
 */
data class HighNotes(val pitch: Int, val levels: Int, val name: String, val floor: Level) {
    /** The level instead of [own], which stays as it is when it is not above the floor. */
    fun lowered(own: Level): Level = if (own <= floor) own else maxOf(own.plus(-levels), floor)

    companion object {
        private val NOTE = Regex("([A-Ga-g])([#b]?)([0-9])")
        private val STEPS = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)

        /** The MIDI number of a note such as "B4", "C#5" or "Bb4"; C4 is middle C, 60. */
        fun parsePitch(s: String): Int {
            val (step, accidental, octave) = NOTE.matchEntire(s.trim())?.destructured
                ?: throw RepetitorException("""part dynamics highNotes from must be a note like B4, C#5 or Bb4, or none, not "$s"""")
            val alter = when (accidental) {
                "#" -> 1
                "b" -> -1
                else -> 0
            }
            return 12 * (octave.toInt() + 1) + STEPS.getValue(step.single().uppercaseChar()) + alter
        }
    }
}

/** How repetitor changes the dynamics of a score; see [DynamicsConfig] and [TuttiDynamicsConfig]. The defaults change nothing. */
data class DynamicsSettings(
    /** Levels outside this range are moved to its edge; null keeps all levels. */
    val range: ClosedRange<Level>? = null,
    val others: OthersDynamics = OthersDynamics.WRITTEN,
    val capLevels: Int = 0,
    val piano: PianoDynamics = PianoDynamics.WRITTEN,
    /** Null when high notes of the other voices make no difference. */
    val highNotes: HighNotes? = null,
) {
    val changesScore: Boolean
        get() = range != null || others != OthersDynamics.WRITTEN || highNotes != null || piano != PianoDynamics.WRITTEN

    fun describe(): String = listOfNotNull(
        range?.let { "range ${it.start}-${it.endInclusive}" },
        when (others) {
            OthersDynamics.WRITTEN -> null
            OthersDynamics.FOLLOW -> "other voices follow the voice"
            OthersDynamics.CAP -> "other voices at most ${if (capLevels == 0) "as loud as" else "$capLevels level(s) louder than"} the voice"
        },
        highNotes?.let { "other voices ${it.levels} level(s) softer, but not below ${it.floor}, where they sing ${it.name} or higher" },
        "steady piano".takeIf { piano == PianoDynamics.STEADY },
    ).joinToString(", ").ifEmpty { "as written" }

    companion object {
        fun parseRange(s: String?): ClosedRange<Level>? {
            if (s == null || s.isBlank() || s.trim() == "written") return null
            val (low, high) = s.split('-').map { Level.of(it) }.takeIf { it.size == 2 && it.all { l -> l != null } }
                ?.map { it!! }
                ?: throw RepetitorException("""Dynamics range "$s" must be two levels like "p-f" (${Level.entries.joinToString(" ")})""")
            if (low > high) throw RepetitorException("""Dynamics range "$s": the first level must be the softer one""")
            return low..high
        }
    }
}
