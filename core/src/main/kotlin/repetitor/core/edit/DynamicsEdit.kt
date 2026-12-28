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
import repetitor.core.score.Level
import repetitor.core.score.ScoreEdit
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element
import repetitor.core.score.removeDescendants

/**
 * Reads and changes the dynamic markings and hairpins of a score. A marking sits in the stream of a voice, just before
 * the note it belongs to; a marking in the middle of a note is placed with <location> moves, as MuseScore does itself.
 */
internal class DynamicsEdit(val edit: ScoreEdit) {
    private val whole = Frac.of(1, 1)
    private val measureInfo = BeatTrack.measures(edit.scoreElement)
    private val measureStarts: List<Frac> = measureInfo.runningFold(Frac.ZERO) { start, m ->
        start + (Frac.parse(m.len) ?: Frac.of(m.meter.numerator.toLong(), m.meter.denominator.toLong()))
    }

    /** Measure numbers as MuseScore shows them. */
    private val measureNumbers: List<Int> = Fragment.measureNumbers(edit.scoreElement, 4 * edit.division)

    /** An element in a voice stream; [duration] is zero for everything but notes and rests. */
    class Event(val element: Element, val voice: Element, val measure: Int, val offset: Frac, val duration: Frac) {
        val isChordRest get() = element.tagName == "Chord" || element.tagName == "Rest"
    }

    class Hairpin(val start: Event, val end: Event?, val startTick: Frac, val endTick: Frac, val crescendo: Boolean)

    val measureCount: Int get() = measureInfo.size

    fun tick(measure: Int, offset: Frac): Frac = measureStarts[measure.coerceIn(0, measureStarts.size - 1)] + offset

    /** The measure that contains [tick] and the offset within it. */
    fun locate(tick: Frac): Pair<Int, Frac> {
        val m = (measureStarts.indexOfLast { it <= tick }).coerceIn(0, maxOf(measureInfo.size - 1, 0))
        return m to (tick - measureStarts[m])
    }

    fun measureNumber(tick: Frac): Int = measureNumbers.getOrElse(locate(tick).first) { measureNumbers.lastOrNull() ?: 1 }

    fun events(staff: Element): List<Event> = staff.children("Measure").flatMapIndexed { m, measure ->
        measure.children("voice").flatMap { voiceEvents(it, m) }
    }

    private fun voiceEvents(voice: Element, measure: Int): List<Event> {
        val result = mutableListOf<Event>()
        var cursor = Frac.ZERO
        val tuplets = ArrayDeque<Frac>()
        for (e in voice.children()) {
            when (e.tagName) {
                "Chord", "Rest" -> {
                    val d = if (isGrace(e)) Frac.ZERO else tuplets.fold(duration(e)) { acc, f -> acc * f }
                    result += Event(e, voice, measure, cursor, d)
                    cursor += d
                }

                "Tuplet" -> {
                    val normal = e.childText("normalNotes")?.toLongOrNull() ?: 1
                    val actual = e.childText("actualNotes")?.toLongOrNull() ?: 1
                    tuplets.addLast(Frac.of(normal, actual))
                    result += Event(e, voice, measure, cursor, Frac.ZERO)
                }

                "endTuplet" -> {
                    tuplets.removeLastOrNull()
                    result += Event(e, voice, measure, cursor, Frac.ZERO)
                }

                "location" -> {
                    cursor += Frac.parse(e.childText("fractions")) ?: Frac.ZERO
                    result += Event(e, voice, measure, cursor, Frac.ZERO)
                }

                else -> result += Event(e, voice, measure, cursor, Frac.ZERO)
            }
        }
        return result
    }

    private fun duration(chordRest: Element): Frac {
        val type = chordRest.childText("durationType") ?: return Frac.ZERO
        if (type == "measure") return Frac.parse(chordRest.childText("duration")) ?: Frac.ZERO
        val base = DURATIONS[type] ?: return Frac.ZERO
        val dots = chordRest.childText("dots")?.toIntOrNull() ?: 0
        // A dotted note lasts 2 - 1/2^dots times its base value.
        return base * Frac.of((1L shl (dots + 1)) - 1, 1L shl dots)
    }

    /** The dynamic markings of a staff with the level they leave behind, in order. */
    fun marks(staff: Element): List<Pair<Frac, Level>> = events(staff)
        .filter { it.element.tagName == "Dynamic" }
        .mapNotNull { e -> Level.after(e.element.childText("subtype") ?: "")?.let { tick(e.measure, e.offset) to it } }
        .sortedBy { it.first }

    fun hairpins(staff: Element): List<Hairpin> {
        val spanners = events(staff).filter { it.element.tagName == "Spanner" && it.element.getAttribute("type") == "HairPin" }
        val ends = spanners.filter { it.element.children("prev").isNotEmpty() }
        return spanners.filter { it.element.children("next").isNotEmpty() }.map { start ->
            val next = start.element.children("next").first().children("location").firstOrNull()
            val endTick = tick(
                start.measure + (next?.childText("measures")?.toIntOrNull() ?: 0),
                start.offset + (next?.let { Frac.parse(it.childText("fractions")) } ?: Frac.ZERO))
            val startTick = tick(start.measure, start.offset)
            val end = ends.firstOrNull { e ->
                val prev = e.element.children("prev").first().children("location").firstOrNull()
                tick(e.measure, e.offset) == endTick && tick(
                    e.measure + (prev?.childText("measures")?.toIntOrNull() ?: 0),
                    e.offset + (prev?.let { Frac.parse(it.childText("fractions")) } ?: Frac.ZERO)) == startTick
            }
            val subtype = start.element.children("HairPin").firstOrNull()?.childText("subtype")?.toIntOrNull() ?: 0
            Hairpin(start, end, startTick, endTick, crescendo = subtype == 0 || subtype == 2)
        }
    }

    fun removeDynamics(staff: Element, onlyLevels: Boolean = false) = events(staff)
        .filter { it.element.tagName == "Dynamic" && (!onlyLevels || Level.after(it.element.childText("subtype") ?: "") != null) }
        .forEach { remove(it.element) }

    /** Removes the markings that change the level in [measures]. */
    fun removeLevels(staff: Element, measures: Set<Int>) = events(staff)
        .filter { it.measure in measures && it.element.tagName == "Dynamic" && Level.after(it.element.childText("subtype") ?: "") != null }
        .forEach { remove(it.element) }

    /** The measures in which [staff] has a note of [pitch] or higher. */
    fun highMeasures(staff: Element, pitch: Int): List<Int> = events(staff)
        .filter { e -> e.element.tagName == "Chord" && e.element.children("Note").any { (it.childText("pitch")?.toIntOrNull() ?: 0) >= pitch } }
        .map { it.measure }
        .distinct()

    /** The measures where playback can arrive from elsewhere than the measure before: repeats, voltas and jumps. */
    fun arrivals(): List<Int> {
        val measures = edit.scoreElement.children("Staff").firstOrNull()?.children("Measure").orEmpty()
        return measures.indices.filter { m ->
            val measure = measures[m]
            m == 0 || measures[m - 1].children("endRepeat").isNotEmpty() ||
                    measure.children().any { it.tagName == "startRepeat" || it.tagName == "Marker" } ||
                    measure.children("voice").flatMap { it.children("Spanner") }.any { it.getAttribute("type") == "Volta" }
        }
    }

    fun removeHairpins(staff: Element) = events(staff)
        .filter { it.element.tagName == "Spanner" && it.element.getAttribute("type") == "HairPin" }
        .forEach { remove(it.element) }

    fun remove(e: Element) {
        e.parentNode?.removeChild(e)
    }

    fun dynamic(level: Level): Element = edit.doc.element("Dynamic", edit.doc.element("subtype", text = level.mark))

    /** A copy of [e] without MuseScore's element ids, which must stay unique. */
    fun copyOf(e: Element): Element = (edit.doc.importNode(e, true) as Element).also { c ->
        c.removeDescendants { it.tagName == "eid" }
    }

    /** Puts [element] in the first voice of [staff] at [tick]. */
    fun insert(staff: Element, tick: Frac, element: Element) {
        val (m, offset) = locate(tick)
        val measure = staff.children("Measure").getOrNull(m) ?: return
        val voice = measure.children("voice").firstOrNull() ?: edit.doc.element("voice").also { measure.appendChild(it) }
        val events = voiceEvents(voice, m).filter { it.isChordRest }
        val at = events.firstOrNull { it.offset == offset }
        if (at != null) {
            voice.insertBefore(element, at.element)
            return
        }
        val inside = events.firstOrNull { it.offset < offset && offset < it.offset + it.duration }
        if (inside != null) {
            val back = inside.offset + inside.duration - offset
            val after = inside.element.nextSibling
            voice.insertBefore(location(-back, timeTick = true), after)
            voice.insertBefore(element, after)
            voice.insertBefore(location(back), after)
            return
        }
        val end = events.lastOrNull()?.let { it.offset + it.duration } ?: Frac.ZERO
        if (offset > end) voice.appendChild(location(offset - end))
        voice.appendChild(element)
    }

    /** Where the notes and rests in [voice] end, in its measure. */
    fun endOf(voice: Element): Frac = voiceEvents(voice, 0).lastOrNull()?.let { it.offset + it.duration } ?: Frac.ZERO

    /** A move of the place in a voice where the next element comes. */
    fun location(fraction: Frac, timeTick: Boolean = false): Element = edit.doc.element(
        "location",
        edit.doc.element("fractions", text = fraction.toString()),
        *listOfNotNull(if (timeTick) edit.doc.element("timeTick", text = "1") else null).toTypedArray()
    )

    /** The level in force at [tick], given the markings of a staff. */
    fun levelAt(marks: List<Pair<Frac, Level>>, tick: Frac): Level = marks.lastOrNull { it.first <= tick }?.second ?: Level.DEFAULT

    companion object {
        private val GRACE = setOf("acciaccatura", "appoggiatura", "grace4", "grace16", "grace32", "grace8after", "grace16after", "grace32after")

        /** Whether [e] is a chord of grace notes; it comes before the chord it belongs to. */
        fun isGrace(e: Element): Boolean = e.tagName == "Chord" && e.children().any { it.tagName in GRACE }

        val DURATIONS = mapOf(
            "long" to Frac.of(4, 1), "breve" to Frac.of(2, 1), "whole" to Frac.of(1, 1), "half" to Frac.of(1, 2),
            "quarter" to Frac.of(1, 4), "eighth" to Frac.of(1, 8), "16th" to Frac.of(1, 16), "32nd" to Frac.of(1, 32),
            "64th" to Frac.of(1, 64), "128th" to Frac.of(1, 128), "256th" to Frac.of(1, 256),
        )
    }
}
