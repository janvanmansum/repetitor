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
import repetitor.core.score.element

/** Silences the voices that start later or end earlier than the fragment. */
internal class PartSilencer(private val context: CutContext, private val notes: NoteCutter, private val lines: LineCutter) {
    private val stream = context.stream

    /** Makes [staff] silent outside [own], or everywhere when that is null. Everything but the notes stays, such as dynamics and tempos. */
    fun silenceOutside(staff: Element, own: Range?, held: HeldNotes) {
        // Nothing is from 0 until 0.
        val from = own?.let { stream.tick(it.first, it.from) } ?: Frac.ZERO
        val to = own?.let { stream.tick(it.last, it.to) } ?: Frac.ZERO
        if (from == context.start && to == context.end) return
        if (own != null && held == HeldNotes.OMIT) lines.omitTied(stream.events(staff), from, to)

        stream.events(staff).flatMap(Line::allOf).filter { it.onNote }.forEach { cutLine(it, from, to, held) }
        for ((voice, events) in stream.events(staff).groupBy { it.voice }) {
            val measure = events.first().measure
            val measureStart = stream.tick(measure, Frac.ZERO)
            val full = context.length(measure)
            if (measureStart >= from && measureStart + full <= to) continue
            silenceVoice(voice, events, from - measureStart, to - measureStart, full, measure, held)
        }
    }

    /** Removes the tie or slur [l] when it is not completely between [from] and [to], except a tie of a note that is struck again. */
    private fun cutLine(l: Line, from: Frac, to: Frac, held: HeldNotes) {
        val here = context.tick(l.event)
        val there = stream.tick(l.otherMeasure, l.otherOffset)
        val (lineStart, lineEnd) = if (l.isStart) here to there else there to here
        if (lineStart >= from && lineEnd < to) return
        if (l.type != "Tie" || held != HeldNotes.PLAY || lineStart >= from || lineEnd <= from || lineEnd >= to) {
            stream.remove(l.element)
            return
        }
        // A note that is struck again keeps its tie to the next one, from the last of the notes it is written as.
        val moved = lineEnd - notes.noteValues(lineEnd - from).last().length - lineStart
        l.setDistance(l.otherMeasure - l.event.measure, l.otherOffset - l.event.offset + if (l.isStart) -moved else moved)
    }

    /** Replaces the notes in a [voice] of a measure with length [full] by rests, except from [from] to [to]. */
    private fun silenceVoice(voice: Element, events: List<DynamicsEdit.Event>, from: Frac, to: Frac, full: Frac, measure: Int, held: HeldNotes) {
        val items = mutableListOf<Item>()
        var silentTupletEnd: DynamicsEdit.Event? = null
        events.forEachIndexed { i, event ->
            val element = event.element
            val offset = event.offset
            val silent = offset < from || offset >= to
            silentTupletEnd?.let { last ->
                if (event === last) silentTupletEnd = null
                if (element.tagName in listOf("Chord", "Rest", "Tuplet", "endTuplet")) return@forEachIndexed
            }
            when (element.tagName) {
                "location" -> Unit
                "Tuplet" -> {
                    val last = notes.tupletEnd(events, i)
                    val end = last?.offset ?: full
                    notes.checkTuplet(offset, end, from, to, measure)
                    if (silent) {
                        // Without the tuplet, the fragment can start or end in the middle of it for the other voices.
                        items += notes.rests(offset, end, wholeMeasure = false)
                        silentTupletEnd = last ?: events.last()
                    } else items += Item(element, offset)
                }

                "Rest" -> items += Item(element, offset, if (event.duration == Frac.ZERO) full else event.duration)
                "Chord" ->
                    if (DynamicsEdit.isGrace(element)) {
                        if (!silent) items += Item(element, offset)
                    } else items += silenceChord(event, from, to, held)
                // Chord symbols sound too, and so does a sign that repeats the measure before it.
                "Harmony", "FretDiagram" -> if (!silent) items += Item(element, offset)
                "MeasureRepeat" -> items += if (silent) notes.rests(Frac.ZERO, full, wholeMeasure = true) else listOf(Item(element, offset))
                else -> items += Item(element, offset)
            }
        }
        notes.write(voice, items, Frac.ZERO)
    }

    /** The chord of [event] as far as it is between [from] and [to], with rests around it. */
    private fun silenceChord(event: DynamicsEdit.Event, from: Frac, to: Frac, held: HeldNotes): List<Item> {
        val chord = event.element
        val start = event.offset
        val end = start + event.duration
        val soundFrom = maxOf(start, from)
        val soundTo = minOf(end, to)
        return when {
            soundFrom >= soundTo || start < from && held == HeldNotes.OMIT -> listOf(Item(notes.restFor(chord), start, event.duration))
            soundFrom == start && soundTo == end -> listOf(Item(chord, start, event.duration))
            else -> notes.rests(start, soundFrom, wholeMeasure = false) +
                    notes.shorten(chord, soundFrom, soundTo, struckAgain = start < from) +
                    notes.rests(soundTo, end, wholeMeasure = false)
        }
    }
}
