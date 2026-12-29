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
import repetitor.core.config.HeldNotes
import repetitor.core.score.Frac
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element

/** Cuts the ties, slurs, hairpins and other lines. */
internal class LineCutter(private val context: CutContext, private val notes: NoteCutter) {
    private val edit = context.edit
    private val stream = context.stream
    private val range = context.range

    /**
     * Removes the notes from [start] to [end] that are tied to a note from before [start]. A chord without notes becomes a rest.
     *
     * @return the rests, by the chord they replace
     */
    fun omitTied(events: List<DynamicsEdit.Event>, start: Frac = context.start, end: Frac = context.end): Map<Element, Element> {
        val replaced = mutableMapOf<Element, Element>()
        val omitted = mutableSetOf<Pair<Frac, String?>>()
        for (e in events.filter { it.element.tagName == "Chord" && context.tick(it) >= start && context.tick(it) < end }.sortedBy(context::tick)) {
            val inChord = e.element.children("Note")
            val tied = inChord.filter { note ->
                Line.onNote(note, e).filter { it.type == "Tie" }.any { tie ->
                    val origin = stream.tick(tie.otherMeasure, tie.otherOffset)
                    !tie.isStart && (origin < start || (origin to note.childText("pitch")) in omitted)
                }
            }
            tied.forEach { omitted += context.tick(e) to it.childText("pitch"); e.element.removeChild(it) }
            if (tied.isEmpty() || tied.size < inChord.size) continue
            val rest = notes.restFor(e.element)
            generateSequence(e.element.previousSibling) { it.previousSibling }.filterIsInstance<Element>()
                .takeWhile(DynamicsEdit::isGrace).toList().forEach { it.parentNode.removeChild(it) }
            e.voice.replaceChild(rest, e.element)
            replaced[e.element] = rest
        }
        return replaced
    }

    /**
     * Removes the lines that are not completely in the fragment, and corrects the others.
     *
     * @param dropped the measures of the repeats that are removed
     * @return by the index of a voice, the ends of lines that end where the fragment does; these are in the measure after it
     */
    fun cut(events: List<DynamicsEdit.Event>, dropped: List<IntRange>, held: HeldNotes): Map<Int, List<Element>> {
        val endings = mutableMapOf<Int, MutableList<Element>>()
        for (l in events.flatMap(Line::allOf)) {
            if (l.element.parentNode == null) continue
            val here = context.tick(l.event)
            val there = stream.tick(l.otherMeasure, l.otherOffset)
            val (from, to) = if (l.isStart) here to there else there to here
            val startMeasure = if (l.isStart) l.event.measure else l.otherMeasure
            val heldTie = isHeldTie(l, from, to, held)
            if (!heldTie && !isInside(l, from, to) || l.type == "Volta" && dropped.any { startMeasure in it }) {
                stream.remove(l.element)
                continue
            }
            // The last of the notes it is written as, when one is not enough.
            val tieFrom = if (heldTie) to - context.start - notes.noteValues(to - context.start).last().length else null
            if (l.isStart && !l.onNote && to == context.end && l.otherMeasure > range.last) {
                val voice = (l.event.voice.parentNode as Element).children("voice").indexOf(l.event.voice)
                endings.getOrPut(voice) { mutableListOf() } += endWithFragment(l)
            } else {
                val ownOffset = tieFrom.takeIf { l.isStart } ?: context.moved(l.event.measure, l.event.offset)
                val otherOffset = tieFrom.takeIf { !l.isStart } ?: context.moved(l.otherMeasure, l.otherOffset)
                l.setDistance(l.otherMeasure - l.event.measure, otherOffset - ownOffset)
            }
        }
        return endings
    }

    /** Whether [l] is the tie of a note that is struck again at the start, which keeps its tie to the next one. */
    private fun isHeldTie(l: Line, from: Frac, to: Frac, held: HeldNotes) =
        l.type == "Tie" && held == HeldNotes.PLAY && from < context.start && to > context.start && to < context.end

    private fun isInside(l: Line, from: Frac, to: Frac) =
        from >= context.start && (if (l.onNote) to < context.end else to > context.start && to <= context.end)

    /** Lets [l] end in the last measure instead of at the start of the one after it, and returns its new end. */
    private fun endWithFragment(l: Line): Element {
        val measures = range.last - l.event.measure
        val fractions = context.moved(range.last, range.to) - context.moved(l.event.measure, l.event.offset)
        l.setDistance(measures, fractions)
        return Line.newEnd(edit, l.type, -measures, -fractions)
    }
}
