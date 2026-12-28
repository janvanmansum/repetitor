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
import repetitor.core.score.Frac
import repetitor.core.score.ScoreEdit
import repetitor.core.score.children

/**
 * What the classes that cut a fragment share: the score of [edit], and the [range] of it that is kept. It has the measures and
 * positions of the whole score, also while that is being cut, so it has to be made before anything is changed.
 *
 * @param where the fragment, for the errors
 */
internal class CutContext(val edit: ScoreEdit, val range: Range, val where: String) {
    /** What does not sound in the fragment as it does in the whole score. */
    val warnings = mutableListOf<String>()

    val stream = DynamicsEdit(edit)
    val staves: List<Element> = edit.scoreElement.children("Staff")

    /** The start and end of the fragment, from the start of the score. */
    val start: Frac = stream.tick(range.first, range.from)
    val end: Frac = stream.tick(range.last, range.to)

    private val measureInfo = BeatTrack.measures(edit.scoreElement)

    fun length(measure: Int): Frac = measureInfo[measure].length

    fun tick(e: DynamicsEdit.Event): Frac = stream.tick(e.measure, e.offset)

    /** Whether the whole measures [measures] are in the fragment. */
    fun contains(measures: IntRange): Boolean = measures.first >= range.first && measures.last <= range.last &&
            (measures.first > range.first || range.wholeStart) && (measures.last < range.last || range.wholeEnd)

    /** Where in its measure something comes after cutting the start off. */
    fun moved(measure: Int, offset: Frac): Frac = if (measure == range.first) maxOf(offset, range.from) - range.from else offset
}
