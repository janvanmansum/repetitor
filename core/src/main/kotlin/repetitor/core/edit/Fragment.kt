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
package repetitor.core.edit

import org.w3c.dom.Element
import repetitor.core.FragmentException
import repetitor.core.config.FragmentConfig
import repetitor.core.config.FragmentOverride
import repetitor.core.config.HeldNotes
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.score.Frac
import repetitor.core.score.Part
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit

/**
 * A fragment cut out of a score.
 *
 * @param start where in a full measure its first measure starts, e.g. 3/4 for a pickup of one beat in 4/4
 * @param end where in a full measure its last measure ends
 * @param warnings what does not sound in it as it does in the whole score
 */
data class Cut(val score: Score, val start: Frac, val end: Frac, val warnings: List<String>)

/**
 * Cuts a fragment (see [FragmentConfig]) out of a score. A fragment that starts or ends halfway a measure gets a short
 * measure there. What holds at the start (key, time signature, tempo, dynamics, ...) is taken along; lines, repeats and
 * jumps stay when they are completely inside the fragment.
 */
object Fragment {
    /** What sounds of a part: from where to where (null for nothing), and what happens to the notes held at its start. */
    private class Audible(val range: Range?, val heldNotes: HeldNotes)

    /**
     * Cuts [fragment] out of a copy of [score]. Do this after adding parts and changing dynamics, and before adding
     * measures or changing the tempo. It goes from the earliest start to the latest end of any part; a part that starts
     * later or ends earlier has rests there.
     *
     * @param overrides by the id of a part, what is different for it; see [PracticeFilePlanner.overrides]
     */
    fun cut(score: Score, fragment: FragmentConfig, overrides: Map<String, FragmentOverride> = emptyMap()): Cut {
        val edit = ScoreEdit(score)
        val where = "Fragment '${fragment.name}'"
        val audible = audible(edit, score, fragment, overrides, where)
        val ranges = audible.values.mapNotNull { it.range }
        if (ranges.isEmpty()) throw FragmentException("$where: every part is skipped in it")
        val range = Range.around(ranges)
        val context = CutContext(edit, range, where)
        val cutter = Cutter(context)
        val heldNotes = mutableMapOf<Element, HeldNotes>()
        for ((part, own) in audible) for (staff in edit.stavesOf(part.id)) {
            heldNotes[staff] = own.heldNotes
            cutter.silenceOutside(staff, own.range, own.heldNotes)
        }
        cutter.run { staff -> heldNotes[staff] ?: HeldNotes.OMIT } // omit for the beat track
        return Cut(edit.result(), range.startPosition, range.endPosition, context.warnings.distinct())
    }

    /** What sounds of each part, except the beat track. */
    private fun audible(
        edit: ScoreEdit, score: Score, fragment: FragmentConfig, overrides: Map<String, FragmentOverride>, where: String
    ): Map<Part, Audible> {
        val common = Audible(Range.of(edit, fragment, where), fragment.heldNotes)
        return score.parts.filter { !it.isGeneratedBeat }.associateWith { part ->
            val override = overrides[part.id] ?: return@associateWith common
            if (override.skip == true) return@associateWith Audible(null, HeldNotes.OMIT)
            val own = fragment.forVoices(override)
            Audible(Range.of(edit, own, "$where: override for ${part.name}"), own.heldNotes)
        }
    }
}
