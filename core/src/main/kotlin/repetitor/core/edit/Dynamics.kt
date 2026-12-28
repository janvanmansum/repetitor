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
import repetitor.core.RepetitorException
import repetitor.core.config.DynamicsConfig
import repetitor.core.config.TuttiDynamicsConfig
import repetitor.core.planning.Role
import repetitor.core.score.Part
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element
import repetitor.core.score.removeDescendants

/** An exact fraction of a whole note: a position or a duration in the score. */
@ConsistentCopyVisibility // copy() is private too: only of() reduces a fraction
data class Frac private constructor(val num: Long, val den: Long) : Comparable<Frac> {
    operator fun plus(o: Frac) = of(num * o.den + o.num * den, den * o.den)
    operator fun minus(o: Frac) = of(num * o.den - o.num * den, den * o.den)
    operator fun times(o: Frac) = of(num * o.num, den * o.den)
    operator fun unaryMinus() = of(-num, den)
    override fun compareTo(other: Frac) = (num * other.den).compareTo(other.num * den)
    override fun toString() = "$num/$den"

    companion object {
        val ZERO = of(0, 1)

        fun of(num: Long, den: Long): Frac {
            require(den != 0L)
            val g = gcd(Math.abs(num), Math.abs(den)).coerceAtLeast(1)
            val sign = if (den < 0) -1 else 1
            return Frac(sign * num / g, sign * den / g)
        }

        fun parse(s: String?): Frac? {
            val parts = s?.trim()?.split('/') ?: return null
            val n = parts.getOrNull(0)?.trim()?.toLongOrNull() ?: return null
            val d = if (parts.size > 1) parts[1].trim().toLongOrNull() ?: return null else 1L
            return if (d == 0L) null else of(n, d)
        }

        private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    }
}

/** The dynamic levels MuseScore 4 plays, softest first. MuseScore ignores the velocity stored in a marking. */
enum class Level(val mark: String) {
    PPPPPP("pppppp"), PPPPP("ppppp"), PPPP("pppp"), PPP("ppp"), PP("pp"), P("p"), MP("mp"),
    MF("mf"), F("f"), FF("ff"), FFF("fff"), FFFF("ffff"), FFFFF("fffff"), FFFFFF("ffffff");

    override fun toString() = mark

    fun plus(levels: Int): Level = entries[(ordinal + levels).coerceIn(0, entries.size - 1)]

    companion object {
        /** The level MuseScore plays before the first marking: measured, it sounds like mp (MuseScore 4.7, MuseScore Basic). */
        val DEFAULT = MP

        fun of(mark: String): Level? = entries.firstOrNull { it.mark == mark.trim() }

        /** The level a marking leaves behind: "p" -> p, "fp" -> p; null for accents like "sfz" that change no level. */
        fun after(subtype: String): Level? = of(subtype) ?: when (subtype.trim()) {
            "fp", "sfp" -> P
            "sfpp" -> PP
            "pf" -> F
            else -> null
        }
    }
}

enum class OthersDynamics { WRITTEN, FOLLOW, CAP }
enum class PianoDynamics { WRITTEN, STEADY }

/**
 * The other voices are [levels] softer in measures where they sing [pitch] (a MIDI number, written as [name]) or higher,
 * but not softer than [floor].
 */
data class HighNotes(val pitch: Int, val levels: Int, val name: String, val floor: Level) {
    /** The level instead of [own], which stays as it is when it is not above the floor. */
    fun lowered(own: Level): Level = if (own <= floor) own else maxOf(own.plus(-levels), floor)

    companion object {
        private val NOTE = Regex("([A-Ga-g])([#b]?)([0-9])")
        private val STEPS = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)

        /** The MIDI number of a note such as "B4", "C#5" or "Bb4"; C4 is middle C, 60. */
        fun parsePitch(s: String): Int {
            val (step, accidental, octave) = NOTE.matchEntire(s.trim())?.destructured
                ?: throw RepetitorException("""part dynamics highNotes from must be a note like B4, C#5 or Bb4, or none, not "$s"""")
            val alter = when (accidental) {
                "#" -> 1
                "b" -> -1
                else -> 0
            }
            return 12 * (octave.toInt() + 1) + STEPS.getValue(step.single().uppercaseChar()) + alter
        }
    }
}

/** How repetitor changes the dynamics of a score; see [DynamicsConfig] and [TuttiDynamicsConfig]. The defaults change nothing. */
data class DynamicsSettings(
    /** Levels outside this range are moved to its edge; null keeps all levels. */
    val range: ClosedRange<Level>? = null,
    val others: OthersDynamics = OthersDynamics.WRITTEN,
    val capLevels: Int = 0,
    val piano: PianoDynamics = PianoDynamics.WRITTEN,
    /** Null when high notes of the other voices make no difference. */
    val highNotes: HighNotes? = null,
) {
    val changesScore: Boolean
        get() = range != null || others != OthersDynamics.WRITTEN || highNotes != null || piano != PianoDynamics.WRITTEN

    fun describe(): String = listOfNotNull(
        range?.let { "range ${it.start}-${it.endInclusive}" },
        when (others) {
            OthersDynamics.WRITTEN -> null
            OthersDynamics.FOLLOW -> "other voices follow the voice"
            OthersDynamics.CAP -> "other voices at most ${if (capLevels == 0) "as loud as" else "$capLevels level(s) louder than"} the voice"
        },
        highNotes?.let { "other voices ${it.levels} level(s) softer, but not below ${it.floor}, where they sing ${it.name} or higher" },
        "steady piano".takeIf { piano == PianoDynamics.STEADY },
    ).joinToString(", ").ifEmpty { "as written" }

    companion object {
        fun parseRange(s: String?): ClosedRange<Level>? {
            if (s == null || s.isBlank() || s.trim() == "written") return null
            val (low, high) = s.split('-').map { Level.of(it) }.takeIf { it.size == 2 && it.all { l -> l != null } }
                ?.map { it!! }
                ?: throw RepetitorException("""Dynamics range "$s" must be two levels like "p-f" (${Level.entries.joinToString(" ")})""")
            if (low > high) throw RepetitorException("""Dynamics range "$s": the first level must be the softer one""")
            return low..high
        }

        inline fun <reified E : Enum<E>> parseEnum(name: String, s: String?, default: E): E =
            if (s == null) default else enumValues<E>().firstOrNull { it.name.equals(s.trim(), ignoreCase = true) }
                ?: throw RepetitorException("""$name must be one of ${enumValues<E>().joinToString(", ") { it.name.lowercase() }}, not "$s"""")
    }
}

/** A stretch of measures where a voice may be drowned out by a louder voice. Measure numbers as MuseScore shows them. */
data class Conflict(val voice: String, val firstMeasure: Int, val lastMeasure: Int, val own: Level, val other: Level, val otherVoice: String) {
    override fun toString() =
        "${if (firstMeasure == lastMeasure) "measure $firstMeasure" else "measures $firstMeasure-$lastMeasure"}: " +
                "$voice $own against $otherVoice $other"
}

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

/** Applies [DynamicsSettings] to a score, and finds where a voice may be drowned out. */
object Dynamics {
    /**
     * A copy of [score] with the dynamics changed for the part file of the voices in [focus], or for the tutti file if
     * there are none (then only the range is applied). With several voices, the other voices follow the first one, and are
     * capped at the softest.
     *
     * @param roles the role of every part, as the planner decides it
     */
    fun apply(score: Score, settings: DynamicsSettings, focus: List<Part>, roles: (Part) -> Role): Score {
        val edit = ScoreEdit(score)
        val d = DynamicsEdit(edit)
        val staffOf = { part: Part -> edit.stavesOf(part.id) }
        val range = settings.range

        if (range != null) {
            for (part in score.parts.filter { roles(it) in setOf(Role.VOICE, Role.ACCOMPANIMENT, Role.PIANO) }) {
                for (staff in staffOf(part)) clampRange(d, staff, range)
            }
        }
        if (focus.isNotEmpty()) {
            val focusStaves = focus.mapNotNull { staffOf(it).firstOrNull() }
            val others = score.parts.filter { it !in focus && roles(it) == Role.VOICE }.flatMap(staffOf)
            if (focusStaves.isNotEmpty()) when (settings.others) {
                OthersDynamics.WRITTEN -> Unit
                OthersDynamics.FOLLOW -> others.forEach { follow(d, focusStaves.first(), it) }
                OthersDynamics.CAP -> for (focusStaff in focusStaves) others.forEach { cap(d, focusStaff, it, settings.capLevels) }
            }
            val highNotes = settings.highNotes
            if (highNotes != null && focusStaves.isNotEmpty()) others.forEach { lowerHighNotes(d, focusStaves, it, highNotes) }
            if (settings.piano == PianoDynamics.STEADY) {
                for (piano in score.parts.filter { roles(it) == Role.PIANO }.flatMap(staffOf)) {
                    d.removeDynamics(piano)
                    d.removeHairpins(piano)
                    d.insert(piano, Frac.ZERO, d.dynamic(Level.MF))
                }
            }
        }
        return edit.result()
    }

    private fun clampRange(d: DynamicsEdit, staff: Element, range: ClosedRange<Level>) {
        for (e in d.events(staff).filter { it.element.tagName == "Dynamic" }) {
            val subtype = e.element.children("subtype").firstOrNull() ?: continue
            val level = Level.of(subtype.textContent) ?: continue
            subtype.textContent = level.coerceIn(range).mark
            e.element.children("velocity").forEach { e.element.removeChild(it) }
        }
    }

    /** The other voice gets exactly the markings and hairpins of the focus voice. */
    private fun follow(d: DynamicsEdit, focus: Element, other: Element) {
        d.removeDynamics(other)
        d.removeHairpins(other)
        for (e in d.events(focus).filter { it.element.tagName == "Dynamic" }) {
            d.insert(other, d.tick(e.measure, e.offset), d.copyOf(e.element))
        }
        for (h in d.hairpins(focus)) {
            d.insert(other, h.startTick, d.copyOf(h.start.element))
            h.end?.let { d.insert(other, h.endTick, d.copyOf(it.element)) }
        }
    }

    /**
     * The other voice keeps its own levels, but never more than [levels] above the focus voice. A crescendo of the
     * other voice that would end above that limit is left out.
     */
    private fun cap(d: DynamicsEdit, focus: Element, other: Element, levels: Int) {
        val f = d.marks(focus)
        val o = d.marks(other)
        val limit = { tick: Frac -> d.levelAt(f, tick).plus(levels) }

        for (h in d.hairpins(other).filter { it.crescendo }) {
            // Where the crescendo goes: the next marking of the voice before its end, or else one level up.
            val ownEnd = o.firstOrNull { it.first > h.startTick && it.first <= h.endTick }?.second
                ?: d.levelAt(o, h.startTick).plus(1)
            if (ownEnd > limit(h.endTick)) {
                d.remove(h.start.element)
                h.end?.let { d.remove(it.element) }
            }
        }

        // A marking at every moment where either voice has one, also when the level stays the same: after a repeat
        // or jump, playback can arrive at a marking from another place in the score, with another level in force.
        d.removeDynamics(other, onlyLevels = true)
        for (tick in (f.map { it.first } + o.map { it.first } + Frac.ZERO).distinct().sorted()) {
            d.insert(other, tick, d.dynamic(minOf(d.levelAt(o, tick), limit(tick))))
        }
    }

    /**
     * The other voice is softer in the measures where it sings high, as long as it is at least as loud as the softest
     * of the [focusStaves] and above the floor; after them it has its own level again. A hairpin that is only partly in such measures is
     * left out.
     */
    private fun lowerHighNotes(d: DynamicsEdit, focusStaves: List<Element>, other: Element, highNotes: HighNotes) {
        val high = d.highMeasures(other, highNotes.pitch)
        val focusMarks = focusStaves.map(d::marks)
        val o = d.marks(other)
        val isLowered = { tick: Frac ->
            val own = d.levelAt(o, tick)
            own > highNotes.floor && own >= focusMarks.minOf { d.levelAt(it, tick) }
        }

        // In a high measure: a marking at the start and wherever either voice has one.
        val marksIn = (focusMarks.flatten() + o).map { it.first }.groupBy { d.locate(it).first }
        val ticks = high.associateWith { m -> (marksIn[m].orEmpty() + d.tick(m, Frac.ZERO)).distinct().sorted() }
            .filterValues { it.any(isLowered) }
        if (ticks.isEmpty()) return

        for (h in d.hairpins(other)) {
            val first = d.locate(h.startTick).first
            val measures = first until d.measureCount
            val inside = measures.takeWhile { it == first || d.tick(it, Frac.ZERO) < h.endTick }.map { it in ticks }
            if (inside.distinct().size > 1) {
                d.remove(h.start.element)
                h.end?.let { d.remove(it.element) }
            }
        }

        d.removeLevels(other, ticks.keys)
        for (tick in ticks.values.flatten()) {
            val own = d.levelAt(o, tick)
            d.insert(other, tick, d.dynamic(if (isLowered(tick)) highNotes.lowered(own) else own))
        }
        // The own level again after a high measure, and where playback can arrive from one by a repeat or jump.
        val back = ticks.keys.map { it + 1 } + d.arrivals()
        val marked = o.map { it.first }.toSet()
        for (m in back.distinct().filter { it < d.measureCount && it !in ticks }) {
            val tick = d.tick(m, Frac.ZERO)
            if (tick !in marked) d.insert(other, tick, d.dynamic(d.levelAt(o, tick)))
        }
    }

    /**
     * Where [focus] has a level at least [minLevels] below another voice (2 levels is about 14 dB, nearly all of the
     * default 16 dB between the practiced voice and the others). Rests are not taken into account.
     */
    fun conflicts(score: Score, focus: Part, others: List<Part>, minLevels: Int = 2): List<Conflict> {
        val edit = ScoreEdit(score)
        val d = DynamicsEdit(edit)
        val focusMarks = edit.stavesOf(focus.id).firstOrNull()?.let(d::marks) ?: return emptyList()
        val otherMarks = others.associateWith { p -> edit.stavesOf(p.id).firstOrNull()?.let(d::marks).orEmpty() }
        val ticks = (focusMarks.map { it.first } + otherMarks.values.flatten().map { it.first } + Frac.ZERO).distinct().sorted()

        data class Worst(val number: Int, val own: Level, val other: Level, val otherVoice: String)

        val perMeasure = sortedMapOf<Int, Worst>()
        ticks.forEachIndexed { i, tick ->
            val own = d.levelAt(focusMarks, tick)
            val (loudest, level) = otherMarks.map { (p, m) -> p to d.levelAt(m, tick) }.maxByOrNull { it.second } ?: return@forEachIndexed
            if (level.ordinal - own.ordinal < minLevels) return@forEachIndexed
            val from = d.locate(tick).first
            val to = ticks.getOrNull(i + 1)?.let { d.locate(it - Frac.of(1, 1024)).first } ?: (d.measureCount - 1)
            for (m in from..to) {
                val number = d.measureNumber(d.tick(m, Frac.ZERO))
                val worst = perMeasure[m]
                if (worst == null || level.ordinal - own.ordinal > worst.other.ordinal - worst.own.ordinal) {
                    perMeasure[m] = Worst(number, own, level, loudest.name)
                }
            }
        }

        val result = mutableListOf<Conflict>()
        var previous = -2
        for ((m, w) in perMeasure) {
            val last = result.lastOrNull()
            if (last != null && m == previous + 1) {
                val bigger = w.other.ordinal - w.own.ordinal > last.other.ordinal - last.own.ordinal
                result[result.size - 1] = if (bigger) last.copy(lastMeasure = w.number, own = w.own, other = w.other, otherVoice = w.otherVoice)
                else last.copy(lastMeasure = w.number)
            } else {
                result += Conflict(focus.name, w.number, w.number, w.own, w.other, w.otherVoice)
            }
            previous = m
        }
        return result
    }
}
