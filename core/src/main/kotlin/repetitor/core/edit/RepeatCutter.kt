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
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element

/** Removes the repeats and jumps that are not completely in the fragment. */
internal class RepeatCutter(private val context: CutContext) {
    private val edit = context.edit
    private val stream = context.stream
    private val range = context.range
    private val staves = context.staves

    private fun isSectionEnd(measure: Element) = measure.children("LayoutBreak").any { it.childText("subtype") == "section" }

    /** Removes the repeats that are not completely in the fragment, and returns where they were. */
    fun cutRepeats(): List<IntRange> {
        val measures = staves.first().children("Measure")
        val endings = stream.events(staves.first()).mapNotNull(Line::inVoice).filter { it.type == "Volta" && it.isStart }.map { v ->
            val lastMeasure = if (v.otherOffset > Frac.ZERO) v.otherMeasure else v.otherMeasure - 1
            v.event.measure..maxOf(v.event.measure, lastMeasure)
        }
        val dropped = mutableListOf<IntRange>()
        var from = 0
        for ((i, measure) in measures.withIndex()) {
            if (i > 0 && isSectionEnd(measures[i - 1])) from = i
            if (measure.children("startRepeat").isNotEmpty()) from = i
            if (measure.children("endRepeat").isEmpty()) continue
            val hasLaterEnding = endings.firstOrNull { i in it }?.let { own -> endings.any { it.first == own.last + 1 } } ?: false
            val region = from..lastMeasureOf(i, endings)
            if (context.contains(region)) {
                if (measures[from].children("startRepeat").isEmpty()) {
                    measures[from].insertBefore(edit.doc.element("startRepeat"), measures[from].firstChild)
                }
            } else if (from in range.first..range.last || i in range.first..range.last) {
                dropped.add(region)
                removeRepeat(from, i)
                context.warnings += "a repeat is only partly in it and is played once"
                if (endings.count { it.first in region && context.contains(it) } > 1) {
                    context.warnings += "its first and second endings are played one after the other"
                }
            }
            if (!hasLaterEnding) from = i + 1
        }
        return dropped
    }

    /** The last measure of the repeat that ends in measure [end]: that of the last of its [endings], if it has those. */
    private fun lastMeasureOf(end: Int, endings: List<IntRange>): Int {
        var last = end
        var next = endings.firstOrNull { end in it }
        while (next != null) {
            last = maxOf(last, next.last)
            next = endings.firstOrNull { it.first == last + 1 }
        }
        return last
    }

    private fun removeRepeat(from: Int, to: Int) {
        for (staff in staves) {
            val measures = staff.children("Measure")
            measures.getOrNull(from)?.let { m -> m.children("startRepeat").forEach(m::removeChild) }
            measures.getOrNull(to)?.let { m -> m.children("endRepeat").forEach(m::removeChild) }
        }
    }

    /** Removes the jumps (D.C., D.S.) from or to something outside the fragment. */
    fun cutJumps() {
        val measures = staves.first().children("Measure")
        val labels = measures.flatMapIndexed { i, m -> m.children("Marker").mapNotNull { it.childText("label")?.let { l -> l to i } } }
            .groupBy({ it.first }, { it.second })

        fun inside(label: String) = labels[label].orEmpty().any { context.contains(it..it) }
        for ((i, measure) in measures.withIndex()) {
            if (i !in range.first..range.last) continue
            val sectionStart = measures.take(i).indexOfLast(::isSectionEnd) + 1
            val sectionEnd = (i until measures.size).firstOrNull { isSectionEnd(measures[it]) } ?: (measures.size - 1)
            for (jump in measure.children("Jump")) {
                val to = jump.childText("jumpTo")
                val until = jump.childText("playUntil")
                val next = jump.childText("continueAt")
                val complete = context.contains(i..i) &&
                        (if (to == null || to == "start") context.contains(sectionStart..sectionStart) else inside(to)) &&
                        (if (until == null || until == "end") context.contains(sectionEnd..sectionEnd) else inside(until)) &&
                        (next == null || inside(next))
                if (complete) continue
                measure.removeChild(jump)
                context.warnings += "a jump (${
                    jump.children("text").firstOrNull()?.textContent?.trim()?.ifEmpty { null } ?: "D.C. or D.S."
                }) goes outside it and is not played"
            }
        }
    }
}
