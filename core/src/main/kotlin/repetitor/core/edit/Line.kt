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
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element

/**
 * A line, such as a tie, slur or hairpin, seen from the [element] at one of its ends.
 *
 * @param event the note, chord or moment that end is at
 * @param isStart whether that end is the start of the line
 */
internal class Line(val element: Element, val event: DynamicsEdit.Event, val otherMeasure: Int, val otherOffset: Frac, val isStart: Boolean) {
    val type: String get() = element.getAttribute("type")

    /** Attached to a note or chord, like a tie or slur; not to a moment. */
    val onNote: Boolean get() = element.parentNode !== event.voice

    /** Changes the distance to the other end into [measures] and [fractions]. */
    fun setDistance(measures: Int, fractions: Frac) = setDistance(element, isStart, measures, fractions)

    companion object {
        /** The line that [e] is an end of, or null when it is something else. */
        fun inVoice(e: DynamicsEdit.Event): Line? = if (e.element.tagName == "Spanner") line(e.element, e) else null

        /** The lines that start or end at [e]: itself, or those of a chord and its notes. */
        fun allOf(e: DynamicsEdit.Event): List<Line> = when (e.element.tagName) {
            "Spanner" -> listOfNotNull(line(e.element, e))
            "Chord" -> onChord(e) + e.element.children("Note").flatMap { onNote(it, e) }
            else -> emptyList()
        }

        private fun onChord(e: DynamicsEdit.Event): List<Line> = e.element.children("Spanner").mapNotNull { line(it, e) }

        /** The lines that start or end at a [note] of the chord [e]. */
        fun onNote(note: Element, e: DynamicsEdit.Event): List<Line> = note.children("Spanner").mapNotNull { line(it, e) }

        /** The end, in a voice, of a line of this [type] that starts [measures] and [fractions] away. */
        fun newEnd(edit: ScoreEdit, type: String, measures: Int, fractions: Frac): Element {
            val end = edit.doc.element("Spanner", edit.doc.element("prev", edit.doc.element("location")))
            end.setAttribute("type", type)
            setDistance(end, isStart = false, measures, fractions)
            return end
        }

        private fun line(element: Element, event: DynamicsEdit.Event): Line? {
            val isStart = element.children("next").isNotEmpty()
            val side = element.children(if (isStart) "next" else "prev").firstOrNull() ?: return null
            val location = side.children("location").firstOrNull()
            return Line(
                element, event, event.measure + (location?.childText("measures")?.toIntOrNull() ?: 0),
                event.offset + (Frac.parse(location?.childText("fractions")) ?: Frac.ZERO), isStart
            )
        }

        private fun setDistance(line: Element, isStart: Boolean, measures: Int, fractions: Frac) {
            val doc = line.ownerDocument
            val side = line.children(if (isStart) "next" else "prev").first()
            val location = side.children("location").firstOrNull() ?: doc.element("location").also { side.appendChild(it) }
            (location.children("measures") + location.children("fractions")).forEach { location.removeChild(it) }
            if (fractions != Frac.ZERO) location.insertBefore(doc.element("fractions", text = "$fractions"), location.firstChild)
            if (measures != 0) location.insertBefore(doc.element("measures", text = "$measures"), location.firstChild)
        }
    }
}
