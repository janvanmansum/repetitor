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
import repetitor.core.config.DynamicsSettings
import repetitor.core.config.HighNotes
import repetitor.core.config.OthersDynamics
import repetitor.core.config.PianoDynamics
import repetitor.core.score.Frac
import repetitor.core.score.Level
import repetitor.core.score.Part
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit
import repetitor.core.score.children
import repetitor.core.score.element

/** Applies [DynamicsSettings] to a score. */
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
                score.parts.filter { roles(it) == Role.PIANO }.flatMap(staffOf).forEach { steady(d, it) }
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

    /** The same level from start to end. */
    private fun steady(d: DynamicsEdit, staff: Element) {
        d.removeDynamics(staff)
        d.removeHairpins(staff)
        d.insert(staff, Frac.ZERO, d.dynamic(Level.MF))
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
}
