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
import repetitor.core.score.element

/** A note value, such as a dotted quarter, and how long it lasts. */
internal class NoteValue(val type: String, val dots: Int, val length: Frac) {
    fun applyTo(chordRest: Element, edit: ScoreEdit) {
        (chordRest.children("dots") + chordRest.children("durationType") + chordRest.children("duration")).forEach { chordRest.removeChild(it) }
        chordRest.insertBefore(edit.doc.element("durationType", text = type), chordRest.firstChild)
        if (dots > 0) chordRest.insertBefore(edit.doc.element("dots", text = "$dots"), chordRest.firstChild)
    }

    companion object {
        private val ALL: List<NoteValue> = DynamicsEdit.DURATIONS.filterValues { it <= Frac.of(1, 1) }.flatMap { (type, length) ->
            (0..1).map { dots -> NoteValue(type, dots, if (dots == 0) length else length * Frac.of(3, 2)) }
        }.sortedByDescending { it.length }

        /** Splits [length] into note values, longest first; null when that is not possible. */
        fun split(length: Frac): List<NoteValue>? {
            val result = mutableListOf<NoteValue>()
            var left = length
            while (left > Frac.ZERO) {
                val next = ALL.firstOrNull { it.length <= left } ?: return null
                result += next
                left -= next.length
            }
            return result
        }
    }
}
