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
import repetitor.core.planning.PracticePlanner
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element

/** What happens to notes that began before the start of a fragment and still sound there. */
enum class HeldNotes { OMIT, PLAY }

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
     * @param overrides by the id of a part, what is different for it; see [PracticePlanner.overrides]
     */
    fun cut(score: Score, fragment: FragmentConfig, overrides: Map<String, FragmentOverride> = emptyMap()): Cut {
        val edit = ScoreEdit(score)
        val where = "Fragment '${fragment.name}'"
        val common = Audible(Range.of(edit, fragment, where), fragment.heldNotes)
        val audible = score.parts.filter { !it.isGeneratedBeat }.associateWith { part ->
            val override = overrides[part.id] ?: return@associateWith common
            if (override.skip == true) return@associateWith Audible(null, HeldNotes.OMIT)
            val own = fragment.forVoices(override)
            Audible(Range.of(edit, own, "$where: override for ${part.name}"), own.heldNotes)
        }
        val ranges = audible.values.mapNotNull { it.range }
        if (ranges.isEmpty()) throw FragmentException("$where: every part is skipped in it")
        val range = Range.around(ranges)
        val cutter = Cutter(edit, range, where)
        val heldNotes = mutableMapOf<Element, HeldNotes>()
        for ((part, own) in audible) for (staff in edit.stavesOf(part.id)) {
            heldNotes[staff] = own.heldNotes
            cutter.silenceOutside(staff, own.range, own.heldNotes)
        }
        cutter.run { staff -> heldNotes[staff] ?: HeldNotes.OMIT } // omit for the beat track
        return Cut(edit.result(), range.startPosition, range.endPosition, cutter.warnings.distinct())
    }

    /**
     * The number of each measure, as MuseScore shows it. A measure that is not counted ("irregular") has the number of
     * the next one, except when it completes the measure before it.
     */
    internal fun measureNumbers(scoreElement: Element, whole: Int): List<Int> {
        val staff = scoreElement.children("Staff").firstOrNull() ?: return emptyList()
        val starts = BeatTrack.starts(BeatTrack.measures(scoreElement), whole)
        val numbers = mutableListOf<Int?>()
        var count = 0
        fun fillOpen(number: Int) = numbers.indices.forEach { if (numbers[it] == null) numbers[it] = number }
        for (e in staff.children()) {
            if (e.tagName == "Measure") {
                val i = numbers.size
                count += e.childText("noOffset")?.toIntOrNull() ?: 0
                when {
                    e.children("irregular").isEmpty() -> {
                        numbers += ++count; fillOpen(count)
                    }

                    i > 0 && starts[i] > 0 -> numbers += numbers.last()
                    else -> numbers += null
                }
            }
            val restarts = e.children("LayoutBreak").any { it.childText("subtype") == "section" && it.childText("startWithMeasureOne") != "0" }
            if (restarts) {
                fillOpen(maxOf(count, 1))
                count = 0
            }
        }
        fillOpen(maxOf(count, 1))
        return numbers.map { it!! }
    }
}

/** A fragment as measures: from offset [from] in the measure with index [first] to offset [to] in the one with index [last]. */
internal class Range private constructor(
    val first: Int, val from: Frac, val last: Int, val to: Frac,
    /** Whether the first measure starts, and the last one ends, where it does in the score. */
    val wholeStart: Boolean,
    val wholeEnd: Boolean,
    val startPosition: Frac, val endPosition: Frac,
    val firstNumber: Int,
) {
    companion object {
        /** From the earliest start to the latest end of [ranges]. */
        fun around(ranges: List<Range>): Range {
            val s = ranges.minWith(compareBy({ it.first }, { it.from }))
            val e = ranges.maxWith(compareBy({ it.last }, { it.to }))
            return Range(s.first, s.from, e.last, e.to, s.wholeStart, e.wholeEnd, s.startPosition, e.endPosition, s.firstNumber)
        }

        /** @param where what the range is of, for the errors */
        fun of(edit: ScoreEdit, fragment: FragmentConfig, where: String): Range {
            fun fail(why: String): Nothing = throw FragmentException("$where: $why")
            val whole = 4 * edit.division
            val measures = BeatTrack.measures(edit.scoreElement)
            val numbers = Fragment.measureNumbers(edit.scoreElement, whole)
            val starts = BeatTrack.starts(measures, whole).map { Frac.of(it.toLong(), whole.toLong()) }
            if (measures.isEmpty()) fail("the score has no measures")
            fun length(i: Int) = measures[i].length

            /** The measures with [number]; more than one when a measure is split, or a pickup is not counted. */
            fun find(setting: String, number: Int): IntRange {
                val found = numbers.indices.filter { numbers[it] == number }
                if (found.isEmpty()) fail("$setting $number is not in the score (measures ${numbers.min()}-${numbers.max()})")
                if (found.last() - found.first() >= found.size) {
                    fail(
                        "$setting $number is ambiguous: the measure numbers start again in the score. Switch off " +
                                """"Reset measure numbers for new section" in the properties of the section breaks in MuseScore"""
                    )
                }
                return found.first()..found.last()
            }

            /** The position of [beat] in a full measure of [meter]. */
            fun position(setting: String, beat: java.math.BigDecimal, meter: Meter): Frac {
                val p = beat.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
                if (p.scale() > 6 || p.precision() > 12) fail("$setting $beat cannot be played exactly; use e.g. 4, 4.5 or 4.25")
                val den = Math.pow(10.0, p.scale().toDouble()).toLong()
                val result = Frac.of(p.unscaledValue().toLong() - den, den * meter.denominator)
                if (result.den > 64 || result.den and (result.den - 1) != 0L) fail("$setting $beat cannot be played exactly; use e.g. 4, 4.5 or 4.25")
                return result
            }

            val startMeasures = fragment.startMeasure?.let { find("startMeasure", it) } ?: 0..0
            val endMeasures = fragment.endMeasure?.let { find("endMeasure", it) } ?: measures.indices
            val (first, from) = fragment.startBeat?.let { beat ->
                val p = position("startBeat", beat, measures[startMeasures.first].meter)
                val i = startMeasures.firstOrNull { p >= starts[it] && p < starts[it] + length(it) }
                    ?: fail("measure ${numbers[startMeasures.first]} has no beat $beat (startBeat)")
                i to p - starts[i]
            } ?: (startMeasures.first to Frac.ZERO)
            val (last, to) = fragment.endBeforeBeat?.let { beat ->
                val p = position("endBeforeBeat", beat, measures[endMeasures.first].meter)
                val i = endMeasures.firstOrNull { p > starts[it] && p <= starts[it] + length(it) }
                    ?: fail(
                        "endBeforeBeat $beat leaves nothing of measure ${numbers[endMeasures.first]}, or is after its last beat; " +
                                "to end with a full measure, leave out endBeforeBeat"
                    )
                i to p - starts[i]
            } ?: (endMeasures.last to length(endMeasures.last))
            if (last < first || last == first && to <= from) fail("ends before it starts")
            return Range(first, from, last, to, from == Frac.ZERO, to == length(last), starts[first] + from, starts[last] + to, numbers[first])
        }
    }
}

internal val BeatTrack.MeasureInfo.length: Frac
    get() = Frac.parse(len) ?: Frac.of(meter.numerator.toLong(), meter.denominator.toLong())

/** Changes the score of [edit] into the fragment [range] of it. */
private class Cutter(private val edit: ScoreEdit, private val range: Range, private val where: String) {
    val warnings = mutableListOf<String>()

    // These have the measures and positions of the whole score, also while it is being cut.
    private val stream = DynamicsEdit(edit)
    private val measureInfo = BeatTrack.measures(edit.scoreElement)
    private val staves = edit.scoreElement.children("Staff")
    private val start = stream.tick(range.first, range.from)
    private val end = stream.tick(range.last, range.to)

    private class Dropped(val measures: IntRange)

    /** A line, seen from the element at one of its ends. */
    private class Line(val element: Element, val event: DynamicsEdit.Event, val otherMeasure: Int, val otherOffset: Frac, val isStart: Boolean) {
        val type: String get() = element.getAttribute("type")

        /** Attached to a note or chord, like a tie or slur; not to a moment. */
        val onNote: Boolean get() = element.parentNode !== event.voice
    }

    fun run(heldNotes: (Element) -> HeldNotes) {
        val tempo = tempoAtStart()
        val atStart = staves.map { staff -> stateAtStart(staff) }
        val dropped = repeats()
        jumps()
        for ((i, staff) in staves.withIndex()) {
            val events = stream.events(staff)
            val held = heldNotes(staff)
            val replaced = if (held == HeldNotes.OMIT) omitTied(events) else emptyMap()
            val endings = lines(events, dropped, held)
            trim(staff, events, replaced, held, endings)
            val voice = staff.children("Measure").first().let { m ->
                m.children("voice").firstOrNull() ?: edit.doc.element("voice").also { m.appendChild(it) }
            }
            val firstEvent = voice.firstChild
            (atStart[i] + listOfNotNull(tempo.takeIf { i == 0 })).forEach { voice.insertBefore(it, firstEvent) }
        }
        keepNumbers(staves.first().children("Measure").first())
    }

    // ---- Voices that start later or end earlier than the fragment

    /** Makes [staff] silent outside [own], or everywhere when that is null. Everything but the notes stays, such as dynamics and tempos. */
    fun silenceOutside(staff: Element, own: Range?, held: HeldNotes) {
        // Nothing is from 0 until 0.
        val from = own?.let { stream.tick(it.first, it.from) } ?: Frac.ZERO
        val to = own?.let { stream.tick(it.last, it.to) } ?: Frac.ZERO
        if (from == start && to == end) return
        if (own != null && held == HeldNotes.OMIT) omitTied(stream.events(staff), from, to)

        for (l in stream.events(staff).flatMap(::linesOf).filter { it.onNote }) {
            val here = tick(l.event)
            val there = stream.tick(l.otherMeasure, l.otherOffset)
            val (lineStart, lineEnd) = if (l.isStart) here to there else there to here
            if (lineStart >= from && lineEnd < to) continue
            if (l.type != "Tie" || held != HeldNotes.PLAY || lineStart >= from || lineEnd <= from || lineEnd >= to) {
                stream.remove(l.element)
                continue
            }
            // A note that is struck again keeps its tie to the next one, from the last of the notes it is written as.
            val moved = lineEnd - durations(lineEnd - from).last().length - lineStart
            setLocation(
                l.element, l.isStart, l.otherMeasure - l.event.measure,
                l.otherOffset - l.event.offset + if (l.isStart) -moved else moved
            )
        }
        for ((voice, events) in stream.events(staff).groupBy { it.voice }) {
            val measure = events.first().measure
            val measureStart = stream.tick(measure, Frac.ZERO)
            val full = measureInfo[measure].length
            if (measureStart >= from && measureStart + full <= to) continue
            silenceVoice(voice, events, from - measureStart, to - measureStart, full, measure, held)
        }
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
                    val last = tupletEnd(events, i)
                    val end = last?.offset ?: full
                    checkTuplet(offset, end, from, to, measure)
                    if (silent) {
                        // Without the tuplet, the fragment can start or end in the middle of it for the other voices.
                        items += rests(offset, end, wholeMeasure = false)
                        silentTupletEnd = last ?: events.last()
                    } else items += Item(element, offset)
                }

                "Rest" -> items += Item(element, offset, if (event.duration == Frac.ZERO) full else event.duration)
                "Chord" -> {
                    val end = offset + event.duration
                    val soundFrom = maxOf(offset, from)
                    val soundTo = minOf(end, to)
                    when {
                        DynamicsEdit.isGrace(element) -> if (!silent) items += Item(element, offset)
                        soundFrom >= soundTo || offset < from && held == HeldNotes.OMIT -> items += Item(restFor(element), offset, event.duration)
                        soundFrom == offset && soundTo == end -> items += Item(element, offset, event.duration)
                        else -> {
                            items += rests(offset, soundFrom, wholeMeasure = false)
                            items += shorten(element, soundFrom, soundTo, struckAgain = offset < from)
                            items += rests(soundTo, end, wholeMeasure = false)
                        }
                    }
                }
                // Chord symbols sound too, and so does a sign that repeats the measure before it.
                "Harmony", "FretDiagram" -> if (!silent) items += Item(element, offset)
                "MeasureRepeat" -> items += if (silent) rests(Frac.ZERO, full, wholeMeasure = true) else listOf(Item(element, offset))
                else -> items += Item(element, offset)
            }
        }
        write(voice, items, Frac.ZERO)
    }

    /** A rest as long as [chord], which loses its note value to it. */
    private fun restFor(chord: Element): Element = edit.doc.element("Rest").also { rest ->
        (chord.children("dots") + chord.children("durationType")).forEach(rest::appendChild)
    }

    private fun isKeptAtStart(e: DynamicsEdit.Event) = e.measure == range.first && e.offset == range.from
    private fun tick(e: DynamicsEdit.Event) = stream.tick(e.measure, e.offset)

    /** Copies of what holds at the start of the fragment in [staff] but was written before it. */
    private fun stateAtStart(staff: Element): List<Element> {
        val before = stream.events(staff).filter { it.measure < range.first || it.measure == range.first && it.offset <= range.from }
        val result = mutableListOf<Element>()
        fun take(select: (Element) -> Boolean) {
            val last = before.filter { select(it.element) }.maxByOrNull(::tick) ?: return
            if (!isKeptAtStart(last)) result += stream.copyOf(last.element)
        }
        take { it.tagName == "KeySig" }
        take { it.tagName == "TimeSig" }
        take { it.tagName == "InstrumentChange" }
        take { (it.tagName == "StaffText" || it.tagName == "SystemText") && it.children("swing").isNotEmpty() }

        val (ownMark, level) = levelAtStart(staff)
        if (level != null && !ownMark) result += stream.dynamic(level)
        return result
    }

    /**
     * Whether [staff] has a dynamic marking at the start of the fragment, and the level there; null when it is the one a
     * score starts with. A hairpin that is going on there is left out, so the level is that of its nearest end; when it
     * has no marking at its end, it gets one.
     */
    private fun levelAtStart(staff: Element): Pair<Boolean, Level?> {
        val marks = stream.marks(staff)
        val hairpins = stream.hairpins(staff).sortedBy { it.startTick }

        /** A hairpin without a marking at its end goes one level up or down. */
        fun levelAt(tick: Frac): Level? {
            val mark = marks.lastOrNull { it.first <= tick }
            val hairpin = hairpins.lastOrNull { it.endTick <= tick && (mark == null || it.endTick > mark.first) } ?: return mark?.second
            return (mark?.second ?: Level.DEFAULT).plus(if (hairpin.crescendo) 1 else -1)
        }

        if (marks.any { it.first == start }) return true to null
        val across = hairpins.lastOrNull { it.startTick < start && it.endTick > start } ?: return false to levelAt(start)
        val after = levelAt(across.endTick)
        if (after != null && across.endTick < end && marks.none { it.first == across.endTick }) {
            stream.insert(staff, across.endTick, stream.dynamic(after))
        }
        return false to if (start - across.startTick >= across.endTick - start) after else levelAt(start)
    }

    /** A marking with the tempo at the start of the fragment, or null when the fragment has one there or the score has none before it. */
    private fun tempoAtStart(): Element? {
        val events = staves.flatMap { stream.events(it) }
        val tempos = events.filter { it.element.tagName == "Tempo" }.sortedBy(::tick)

        /** MuseScore works out "a tempo" and "tempo primo" from the tempos before them, which may not be in the fragment. */
        fun value(i: Int): String? {
            val e = tempos[i].element
            val text = e.children("text").firstOrNull()?.textContent.orEmpty().trim().lowercase()
            return when {
                e.childText("followText") != "1" || i == 0 -> e.childText("tempo")
                text.matches(PRIMO) -> value(0)
                text.matches(A_TEMPO) -> value(i - 1)
                else -> e.childText("tempo")
            }
        }
        // Worked out for all before any is changed.
        val values = tempos.indices.map(::value)
        tempos.forEachIndexed { i, t ->
            val text = t.element.children("text").firstOrNull()?.textContent.orEmpty().trim().lowercase()
            if (i > 0 && tick(t) >= start && text.matches(PRIMO)) {
                val number = values[i] ?: return@forEachIndexed
                t.element.children("tempo").firstOrNull()?.textContent = number
                t.element.children("followText").forEach { t.element.removeChild(it) }
            }
        }

        val last = tempos.indexOfLast { tick(it) <= start }
        val from = if (last < 0) Frac.ZERO else tick(tempos[last])
        val atStart = last >= 0 && from == start
        val changes = events.mapNotNull(::voiceLine).filter { it.type == "GradualTempoChange" && it.isStart }
        if (!atStart && changes.any { tick(it.event) < start && stream.tick(it.otherMeasure, it.otherOffset) > from }) {
            warnings += "the tempo changes gradually before or at the start; it starts at the last tempo written before that"
        }
        if (last < 0 || isKeptAtStart(tempos[last])) return null
        return edit.doc.element(
            "Tempo",
            edit.doc.element("tempo", text = values[last] ?: return null),
            edit.doc.element("visible", text = "0"),
            edit.doc.element("text", text = "repetitor: tempo")
        )
    }

    // ---- Repeats and jumps

    private fun isSectionEnd(measure: Element) = measure.children("LayoutBreak").any { it.childText("subtype") == "section" }

    /** Whether the whole measures [measures] are in the fragment. */
    private fun contains(measures: IntRange) = measures.first >= range.first && measures.last <= range.last &&
            (measures.first > range.first || range.wholeStart) && (measures.last < range.last || range.wholeEnd)

    /** Removes the repeats that are not completely in the fragment, and returns where they were. */
    private fun repeats(): List<Dropped> {
        val measures = staves.first().children("Measure")
        val endings = stream.events(staves.first()).mapNotNull(::voiceLine).filter { it.type == "Volta" && it.isStart }.map { v ->
            val lastMeasure = if (v.otherOffset > Frac.ZERO) v.otherMeasure else v.otherMeasure - 1
            v.event.measure..maxOf(v.event.measure, lastMeasure)
        }
        val dropped = mutableListOf<Dropped>()
        var from = 0
        for ((i, measure) in measures.withIndex()) {
            if (i > 0 && isSectionEnd(measures[i - 1])) from = i
            if (measure.children("startRepeat").isNotEmpty()) from = i
            if (measure.children("endRepeat").isEmpty()) continue
            var to = i
            var next: IntRange? = endings.firstOrNull { i in it }
            val hasLaterEnding = next != null && endings.any { it.first == next!!.last + 1 }
            while (next != null) {
                to = maxOf(to, next.last)
                next = endings.firstOrNull { it.first == to + 1 }
            }
            val region = from..to
            if (contains(region)) {
                if (measures[from].children("startRepeat").isEmpty()) {
                    measures[from].insertBefore(edit.doc.element("startRepeat"), measures[from].firstChild)
                }
            } else if (from in range.first..range.last || i in range.first..range.last) {
                dropped += Dropped(region)
                for (staff in staves) {
                    val own = staff.children("Measure")
                    own.getOrNull(from)?.let { m -> m.children("startRepeat").forEach(m::removeChild) }
                    own.getOrNull(i)?.let { m -> m.children("endRepeat").forEach(m::removeChild) }
                }
                warnings += "a repeat is only partly in it and is played once"
                if (endings.count { it.first in region && contains(it) } > 1) warnings += "its first and second endings are played one after the other"
            }
            if (!hasLaterEnding) from = i + 1
        }
        return dropped
    }

    /** Removes the jumps (D.C., D.S.) from or to something outside the fragment. */
    private fun jumps() {
        val measures = staves.first().children("Measure")
        val labels = measures.flatMapIndexed { i, m -> m.children("Marker").mapNotNull { it.childText("label")?.let { l -> l to i } } }
            .groupBy({ it.first }, { it.second })

        fun inside(label: String) = labels[label].orEmpty().any { contains(it..it) }
        for ((i, measure) in measures.withIndex()) {
            if (i !in range.first..range.last) continue
            val sectionStart = measures.take(i).indexOfLast(::isSectionEnd) + 1
            val sectionEnd = (i until measures.size).firstOrNull { isSectionEnd(measures[it]) } ?: (measures.size - 1)
            for (jump in measure.children("Jump")) {
                val to = jump.childText("jumpTo")
                val until = jump.childText("playUntil")
                val next = jump.childText("continueAt")
                val complete = contains(i..i) &&
                        (if (to == null || to == "start") contains(sectionStart..sectionStart) else inside(to)) &&
                        (if (until == null || until == "end") contains(sectionEnd..sectionEnd) else inside(until)) &&
                        (next == null || inside(next))
                if (complete) continue
                measure.removeChild(jump)
                warnings += "a jump (${
                    jump.children("text").firstOrNull()?.textContent?.trim()?.ifEmpty { null } ?: "D.C. or D.S."
                }) goes outside it and is not played"
            }
        }
    }

    // ---- Ties, slurs, hairpins and other lines

    private fun line(element: Element, event: DynamicsEdit.Event): Line? {
        val isStart = element.children("next").isNotEmpty()
        val side = element.children(if (isStart) "next" else "prev").firstOrNull() ?: return null
        val location = side.children("location").firstOrNull()
        return Line(
            element, event, event.measure + (location?.childText("measures")?.toIntOrNull() ?: 0),
            event.offset + (Frac.parse(location?.childText("fractions")) ?: Frac.ZERO), isStart
        )
    }

    private fun voiceLine(e: DynamicsEdit.Event): Line? = if (e.element.tagName == "Spanner") line(e.element, e) else null

    private fun linesOf(e: DynamicsEdit.Event): List<Line> = when {
        e.element.tagName == "Spanner" -> listOfNotNull(line(e.element, e))
        e.element.tagName == "Chord" -> (e.element.children("Spanner") + e.element.children("Note").flatMap { it.children("Spanner") })
            .mapNotNull { line(it, e) }

        else -> emptyList()
    }

    /**
     * Removes the notes from [start] to [end] that are tied to a note from before [start]. A chord without notes becomes a rest.
     *
     * @return the rests, by the chord they replace
     */
    private fun omitTied(events: List<DynamicsEdit.Event>, start: Frac = this.start, end: Frac = this.end): Map<Element, Element> {
        val replaced = mutableMapOf<Element, Element>()
        val omitted = mutableSetOf<Pair<Frac, String?>>()
        for (e in events.filter { it.element.tagName == "Chord" && tick(it) >= start && tick(it) < end }.sortedBy(::tick)) {
            val notes = e.element.children("Note")
            val tied = notes.filter { note ->
                note.children("Spanner").filter { it.getAttribute("type") == "Tie" }.mapNotNull { line(it, e) }.any { tie ->
                    val origin = stream.tick(tie.otherMeasure, tie.otherOffset)
                    !tie.isStart && (origin < start || (origin to note.childText("pitch")) in omitted)
                }
            }
            tied.forEach { omitted += tick(e) to it.childText("pitch"); e.element.removeChild(it) }
            if (tied.isEmpty() || tied.size < notes.size) continue
            val rest = restFor(e.element)
            generateSequence(e.element.previousSibling) { it.previousSibling }.filterIsInstance<Element>()
                .takeWhile(DynamicsEdit::isGrace).toList().forEach { it.parentNode.removeChild(it) }
            e.voice.replaceChild(rest, e.element)
            replaced[e.element] = rest
        }
        return replaced
    }

    /** Where in its measure something comes after cutting the start off. */
    private fun moved(measure: Int, offset: Frac): Frac = if (measure == range.first) maxOf(offset, range.from) - range.from else offset

    /**
     * Removes the lines that are not completely in the fragment, and corrects the others.
     *
     * @return by the index of a voice, the ends of lines that end where the fragment does; these are in the measure after it
     */
    private fun lines(events: List<DynamicsEdit.Event>, dropped: List<Dropped>, held: HeldNotes): Map<Int, List<Element>> {
        val endings = mutableMapOf<Int, MutableList<Element>>()
        for (l in events.flatMap(::linesOf)) {
            if (l.element.parentNode == null) continue
            val here = tick(l.event)
            val there = stream.tick(l.otherMeasure, l.otherOffset)
            val (from, to) = if (l.isStart) here to there else there to here
            val startMeasure = if (l.isStart) l.event.measure else l.otherMeasure
            // A note that is struck again at the start keeps its tie to the next one.
            val heldTie = l.type == "Tie" && held == HeldNotes.PLAY && from < start && to > start && to < end
            val inside = heldTie || from >= start && (if (l.onNote) to < end else to > start && to <= end)
            if (!inside || l.type == "Volta" && dropped.any { startMeasure in it.measures }) {
                stream.remove(l.element)
                continue
            }
            // The last of the notes it is written as, when one is not enough.
            val tieFrom = if (heldTie) durations(to - start).let { to - start - it.last().length } else null
            val ownOffset = if (l.isStart && tieFrom != null) tieFrom else moved(l.event.measure, l.event.offset)
            val relocated = l.isStart && !l.onNote && to == end && l.otherMeasure > range.last
            val otherMeasure = if (relocated) range.last else l.otherMeasure
            val otherOffset = when {
                relocated -> moved(range.last, range.to)
                !l.isStart && tieFrom != null -> tieFrom
                else -> moved(l.otherMeasure, l.otherOffset)
            }
            val measures = otherMeasure - l.event.measure
            setLocation(l.element, l.isStart, measures, otherOffset - ownOffset)
            if (relocated) {
                val ending =
                    edit.doc.element("Spanner", edit.doc.element("prev", edit.doc.element("location"))).also { it.setAttribute("type", l.type) }
                setLocation(ending, false, -measures, ownOffset - otherOffset)
                val voice = (l.event.voice.parentNode as Element).children("voice").indexOf(l.event.voice)
                endings.getOrPut(voice) { mutableListOf() } += ending
            }
        }
        return endings
    }

    private fun setLocation(line: Element, isStart: Boolean, measures: Int, fractions: Frac) {
        val side = line.children(if (isStart) "next" else "prev").first()
        val location = side.children("location").firstOrNull() ?: edit.doc.element("location").also { side.appendChild(it) }
        (location.children("measures") + location.children("fractions")).forEach { location.removeChild(it) }
        if (fractions != Frac.ZERO) location.insertBefore(edit.doc.element("fractions", text = "$fractions"), location.firstChild)
        if (measures != 0) location.insertBefore(edit.doc.element("measures", text = "$measures"), location.firstChild)
    }

    // ---- Measures

    private fun trim(
        staff: Element,
        events: List<DynamicsEdit.Event>,
        replaced: Map<Element, Element>,
        held: HeldNotes,
        endings: Map<Int, List<Element>>
    ) {
        val measures = staff.children("Measure")
        val firstMeasure = measures[range.first]
        val lastMeasure = measures[range.last]
        for ((i, measure) in listOf(range.first to firstMeasure, range.last to lastMeasure).distinct()) {
            val from = if (i == range.first) range.from else Frac.ZERO
            val full = measureInfo[i].length
            val to = if (i == range.last) range.to else full
            if (from == Frac.ZERO && to == full) continue
            measure.children("voice").forEach { voice -> trimVoice(voice, events.filter { it.voice === voice }, from, to, full, i, replaced, held) }
            measure.setAttribute("len", "${to - from}")
        }
        for ((index, elements) in endings) {
            val voice = lastMeasure.children("voice").getOrNull(index) ?: edit.doc.element("voice").also { v ->
                while (lastMeasure.children("voice").size < index) lastMeasure.appendChild(edit.doc.element("voice"))
                lastMeasure.appendChild(v)
            }
            val left = moved(range.last, range.to) - stream.endOf(voice)
            if (left != Frac.ZERO) voice.appendChild(stream.location(left))
            elements.forEach(voice::appendChild)
        }
        // A section break at the end would only add a pause.
        lastMeasure.children("LayoutBreak").filter { it.childText("subtype") == "section" }.forEach(lastMeasure::removeChild)
        var inside = false
        for (e in staff.children()) {
            if (e === firstMeasure) inside = true
            if (!inside) staff.removeChild(e)
            if (e === lastMeasure) inside = false
        }
    }

    private class Item(val element: Element, val offset: Frac, val duration: Frac = Frac.ZERO)

    /** Keeps what is from [from] to [to] in a [voice] of a measure with length [full]. */
    private fun trimVoice(
        voice: Element, events: List<DynamicsEdit.Event>, from: Frac, to: Frac, full: Frac, measure: Int,
        replaced: Map<Element, Element>, held: HeldNotes,
    ) {
        val items = mutableListOf<Item>()
        val graceNotes = mutableListOf<Item>()
        val tuplets = ArrayDeque<Boolean>() // whether each tuplet that is going on is kept
        events.forEachIndexed { i, event ->
            val element = replaced[event.element] ?: event.element
            if (element.parentNode !== voice) return@forEachIndexed // removed
            val offset = event.offset
            when (element.tagName) {
                "location" -> Unit
                "Tuplet" -> {
                    val end = tupletEnd(events, i)?.offset ?: full
                    checkTuplet(offset, end, from, to, measure)
                    val keep = offset >= from && end <= to
                    tuplets.addLast(keep)
                    if (keep) items += Item(element, offset)
                }

                "endTuplet" -> if (tuplets.removeLastOrNull() != false) items += Item(element, offset)
                "Spanner" -> items += Item(element, offset) // the others are already removed
                "Chord", "Rest" -> {
                    if (DynamicsEdit.isGrace(element)) {
                        graceNotes += Item(element, offset)
                        return@forEachIndexed
                    }
                    val duration = if (event.duration == Frac.ZERO) full else event.duration // a rest of a measure without its length
                    val start = maxOf(offset, from)
                    val end = minOf(offset + duration, to)
                    if (start < end) {
                        if (offset >= from) items += graceNotes
                        when {
                            start == offset && end == offset + duration -> items += Item(element, offset, duration)
                            element.tagName == "Rest" || offset < from && held == HeldNotes.OMIT -> items += rests(
                                start,
                                end,
                                start == from && end == to
                            )

                            else -> items += shorten(element, start, end, struckAgain = offset < from)
                        }
                    }
                    graceNotes.clear()
                }

                "Breath" -> if (offset > from && offset < to) items += Item(element, offset)
                else -> if (offset >= from && (offset < to || offset == to && to == full)) items += Item(element, offset)
            }
        }
        write(voice, items, from)
    }

    /** The end of the tuplet that starts at index [start] of [events]. */
    private fun tupletEnd(events: List<DynamicsEdit.Event>, start: Int): DynamicsEdit.Event? {
        var depth = 0
        return events.drop(start).firstOrNull { e ->
            if (e.element.tagName == "Tuplet") depth++
            if (e.element.tagName == "endTuplet") depth--
            depth == 0
        }
    }

    /** Fails when [from] or [to] is in the middle of the tuplet from [start] to [end]. */
    private fun checkTuplet(start: Frac, end: Frac, from: Frac, to: Frac, measure: Int) {
        for (edge in listOf(from, to)) if (start < edge && edge < end) {
            throw FragmentException(
                "$where ${if (edge == from) "starts" else "ends"} in the middle of a tuplet in measure " +
                        "${stream.measureNumber(stream.tick(measure, Frac.ZERO))}; choose another beat"
            )
        }
    }

    /** Makes [items] the contents of [voice], which starts at [from]. */
    private fun write(voice: Element, items: List<Item>, from: Frac) {
        while (voice.firstChild != null) voice.removeChild(voice.firstChild)
        var cursor = from
        for (item in items) {
            if (item.offset != cursor) voice.appendChild(stream.location(item.offset - cursor, timeTick = item.offset < cursor))
            voice.appendChild(item.element)
            cursor = item.offset + item.duration
        }
    }

    private fun rests(from: Frac, to: Frac, wholeMeasure: Boolean): List<Item> {
        if (wholeMeasure) return listOf(Item(BeatTrack.Rest("measure", "${to - from}").toXml(edit.doc), from, to - from))
        var at = from
        return durations(to - from).map { d -> Item(edit.doc.element("Rest").also { d.applyTo(it, edit) }, at, d.length).also { at += d.length } }
    }

    /** [chord] from [from] to [to], as several tied chords if needed. */
    private fun shorten(chord: Element, from: Frac, to: Frac, struckAgain: Boolean): List<Item> {
        val durations = durations(to - from)
        if (struckAgain) (chord.children("Lyrics") + chord.children("Arpeggio")).forEach(chord::removeChild)
        val chords = durations.mapIndexed { i, _ ->
            if (i == 0) chord else edit.doc.element("Chord", *chord.children("Note").map { note ->
                stream.copyOf(note).also { n -> (n.children("Spanner") + n.children("Accidental")).forEach(n::removeChild) }
            }.toTypedArray())
        }

        fun tie(note: Element, isStart: Boolean, distance: Frac): Element {
            val tie = edit.doc.element(
                "Spanner", *listOfNotNull(
                    if (isStart) edit.doc.element("Tie") else null,
                    edit.doc.element(
                        if (isStart) "next" else "prev",
                        edit.doc.element("location", edit.doc.element("fractions", text = "$distance"))
                    ),
                ).toTypedArray()
            ).also { it.setAttribute("type", "Tie") }
            note.insertBefore(tie, note.firstChild)
            return tie
        }
        if (chords.size > 1) {
            chords.first().children("Note").forEachIndexed { i, note ->
                note.children("Spanner").filter { it.getAttribute("type") == "Tie" && it.children("next").isNotEmpty() }
                    .forEach { tie -> chords.last().children("Note")[i].let { it.insertBefore(tie, it.firstChild) } }
            }
        }
        var at = from
        return chords.mapIndexed { i, c ->
            val d = durations[i]
            d.applyTo(c, edit)
            if (i < chords.size - 1) c.children("Note").forEach { tie(it, true, d.length) }
            if (i > 0) c.children("Note").forEach { tie(it, false, -durations[i - 1].length) }
            Item(c, at, d.length).also { at += d.length }
        }
    }

    /** Makes the [first] measure keep the number it had. */
    private fun keepNumbers(first: Element) {
        first.children("noOffset").forEach(first::removeChild)
        if (range.firstNumber == 1) return
        first.insertBefore(edit.doc.element("noOffset", text = "${range.firstNumber - 1}"), first.firstChild)
    }

    /** A note value. */
    private class Duration(val type: String, val dots: Int, val length: Frac) {
        fun applyTo(chordRest: Element, edit: ScoreEdit) {
            (chordRest.children("dots") + chordRest.children("durationType") + chordRest.children("duration")).forEach { chordRest.removeChild(it) }
            chordRest.insertBefore(edit.doc.element("durationType", text = type), chordRest.firstChild)
            if (dots > 0) chordRest.insertBefore(edit.doc.element("dots", text = "$dots"), chordRest.firstChild)
        }
    }

    /** Splits [length] into note values, longest first. */
    private fun durations(length: Frac): List<Duration> {
        val result = mutableListOf<Duration>()
        var left = length
        while (left > Frac.ZERO) {
            val next = NOTE_VALUES.firstOrNull { it.length <= left }
                ?: throw FragmentException("$where cannot start or end here: a note cannot be cut there")
            result += next
            left -= next.length
        }
        return result
    }

    companion object {
        private val A_TEMPO = Regex("""a tempo\.?""")
        private val PRIMO = Regex("""(tempo primo|tempo i|tempo 1|tempo 1o|tempo iº|tempo 1º)\.?""")

        private val NOTE_VALUES: List<Duration> = DynamicsEdit.DURATIONS.filterValues { it <= Frac.of(1, 1) }.flatMap { (type, length) ->
            (0..1).map { dots -> Duration(type, dots, if (dots == 0) length else length * Frac.of(3, 2)) }
        }.sortedByDescending { it.length }
    }
}
