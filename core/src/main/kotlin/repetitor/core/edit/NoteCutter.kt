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
import repetitor.core.score.Frac
import repetitor.core.score.children
import repetitor.core.score.element

/** An element in a voice, with its place in the measure; [duration] is zero for everything but notes and rests. */
internal class Item(val element: Element, val offset: Frac, val duration: Frac = Frac.ZERO)

/** Shortens notes, makes rests, and writes them in a voice. */
internal class NoteCutter(private val context: CutContext) {
    private val edit = context.edit
    private val stream = context.stream

    /** Splits [length] into note values, longest first. */
    fun noteValues(length: Frac): List<NoteValue> = NoteValue.split(length)
        ?: throw FragmentException("${context.where} cannot start or end here: a note cannot be cut there")

    /** A rest as long as [chord], which loses its note value to it. */
    fun restFor(chord: Element): Element = edit.doc.element("Rest").also { rest ->
        (chord.children("dots") + chord.children("durationType")).forEach(rest::appendChild)
    }

    /** Rests from [from] to [to]: one for a [wholeMeasure], else as many as are needed. */
    fun rests(from: Frac, to: Frac, wholeMeasure: Boolean): List<Item> {
        if (wholeMeasure) return listOf(Item(BeatTrack.Rest("measure", "${to - from}").toXml(edit.doc), from, to - from))
        var at = from
        return noteValues(to - from).map { d -> Item(edit.doc.element("Rest").also { d.applyTo(it, edit) }, at, d.length).also { at += d.length } }
    }

    /** [chord] from [from] to [to], as several tied chords if needed. */
    fun shorten(chord: Element, from: Frac, to: Frac, struckAgain: Boolean): List<Item> {
        val values = noteValues(to - from)
        if (struckAgain) (chord.children("Lyrics") + chord.children("Arpeggio")).forEach(chord::removeChild)
        val chords = values.mapIndexed { i, _ ->
            if (i == 0) chord else edit.doc.element("Chord", *chord.children("Note").map { note ->
                stream.copyOf(note).also { n -> (n.children("Spanner") + n.children("Accidental")).forEach(n::removeChild) }
            }.toTypedArray())
        }
        if (chords.size > 1) moveTies(chords.first(), chords.last())
        var at = from
        return chords.mapIndexed { i, c ->
            val d = values[i]
            d.applyTo(c, edit)
            if (i < chords.size - 1) c.children("Note").forEach { tie(it, true, d.length) }
            if (i > 0) c.children("Note").forEach { tie(it, false, -values[i - 1].length) }
            Item(c, at, d.length).also { at += d.length }
        }
    }

    /** Moves the ties to a next note from the [first] of the chords that a chord is written as to the [last]. */
    private fun moveTies(first: Element, last: Element) = first.children("Note").forEachIndexed { i, note ->
        note.children("Spanner").filter { it.getAttribute("type") == "Tie" && it.children("next").isNotEmpty() }
            .forEach { tie -> last.children("Note")[i].let { it.insertBefore(tie, it.firstChild) } }
    }

    /** Ties [note] to the one that is [distance] away; that is the next one when [isStart], else the one before. */
    private fun tie(note: Element, isStart: Boolean, distance: Frac) {
        val location = edit.doc.element("location", edit.doc.element("fractions", text = "$distance"))
        val tie = edit.doc.element(
            "Spanner",
            *listOfNotNull(
                if (isStart) edit.doc.element("Tie") else null,
                edit.doc.element(if (isStart) "next" else "prev", location),
            ).toTypedArray()
        )
        tie.setAttribute("type", "Tie")
        note.insertBefore(tie, note.firstChild)
    }

    /** The end of the tuplet that starts at index [start] of [events]. */
    fun tupletEnd(events: List<DynamicsEdit.Event>, start: Int): DynamicsEdit.Event? {
        var depth = 0
        return events.drop(start).firstOrNull { e ->
            if (e.element.tagName == "Tuplet") depth++
            if (e.element.tagName == "endTuplet") depth--
            depth == 0
        }
    }

    /** Fails when [from] or [to] is in the middle of the tuplet from [start] to [end]. */
    fun checkTuplet(start: Frac, end: Frac, from: Frac, to: Frac, measure: Int) {
        for (edge in listOf(from, to)) if (start < edge && edge < end) {
            throw FragmentException(
                "${context.where} ${if (edge == from) "starts" else "ends"} in the middle of a tuplet in measure " +
                        "${stream.measureNumber(stream.tick(measure, Frac.ZERO))}; choose another beat"
            )
        }
    }

    /** Makes [items] the contents of [voice], which starts at [from]. */
    fun write(voice: Element, items: List<Item>, from: Frac) {
        while (voice.firstChild != null) voice.removeChild(voice.firstChild)
        var cursor = from
        for (item in items) {
            if (item.offset != cursor) voice.appendChild(stream.location(item.offset - cursor, timeTick = item.offset < cursor))
            voice.appendChild(item.element)
            cursor = item.offset + item.duration
        }
    }
}
