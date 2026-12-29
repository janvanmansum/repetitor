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

/**
 * Changes the score of [CutContext.edit] into the fragment [CutContext.range] of it. First each part that starts later or ends
 * earlier is silenced there, then everything outside the fragment is cut off.
 */
internal class Cutter(private val context: CutContext) {
    private val edit = context.edit
    private val stream = context.stream
    private val range = context.range
    private val notes = NoteCutter(context)
    private val lines = LineCutter(context, notes)
    private val silencer = PartSilencer(context, notes, lines)

    /** Makes [staff] silent outside [own]; see [PartSilencer.silenceOutside]. */
    fun silenceOutside(staff: Element, own: Range?, held: HeldNotes) = silencer.silenceOutside(staff, own, held)

    /** Cuts the fragment out. @param heldNotes for a staff, what happens to the notes held at the start */
    fun run(heldNotes: (Element) -> HeldNotes) {
        val startState = StartState(context)
        val tempo = startState.tempo()
        val atStart = context.staves.map(startState::of)
        val repeats = RepeatCutter(context)
        val dropped = repeats.cutRepeats()
        repeats.cutJumps()
        for ((i, staff) in context.staves.withIndex()) {
            val events = stream.events(staff)
            val held = heldNotes(staff)
            val replaced = if (held == HeldNotes.OMIT) lines.omitTied(events) else emptyMap()
            val endings = lines.cut(events, dropped, held)
            trimMeasures(staff, events, replaced, held)
            addEndings(staff.children("Measure")[range.last], endings)
            removeOtherMeasures(staff)
            insertAtStart(staff, atStart[i] + listOfNotNull(tempo.takeIf { i == 0 }))
        }
        keepNumbers(context.staves.first().children("Measure").first())
    }

    /** Shortens the first and the last measure of the fragment, when it does not have the whole of them. */
    private fun trimMeasures(staff: Element, events: List<DynamicsEdit.Event>, replaced: Map<Element, Element>, held: HeldNotes) {
        val measures = staff.children("Measure")
        for (i in listOf(range.first, range.last).distinct()) {
            val from = if (i == range.first) range.from else Frac.ZERO
            val full = context.length(i)
            val to = if (i == range.last) range.to else full
            if (from == Frac.ZERO && to == full) continue
            measures[i].children("voice")
                .forEach { voice -> trimVoice(voice, events.filter { it.voice === voice }, from, to, full, i, replaced, held) }
            measures[i].setAttribute("len", "${to - from}")
        }
    }

    /** Puts the ends of lines at the end of [lastMeasure]; [endings] has them by the index of their voice. */
    private fun addEndings(lastMeasure: Element, endings: Map<Int, List<Element>>) {
        for ((index, elements) in endings) {
            val voice = lastMeasure.children("voice").getOrNull(index) ?: edit.doc.element("voice").also { v ->
                while (lastMeasure.children("voice").size < index) lastMeasure.appendChild(edit.doc.element("voice"))
                lastMeasure.appendChild(v)
            }
            val left = context.moved(range.last, range.to) - stream.endOf(voice)
            if (left != Frac.ZERO) voice.appendChild(stream.location(left))
            elements.forEach(voice::appendChild)
        }
    }

    private fun removeOtherMeasures(staff: Element) {
        val measures = staff.children("Measure")
        val firstMeasure = measures[range.first]
        val lastMeasure = measures[range.last]
        // A section break at the end would only add a pause.
        lastMeasure.children("LayoutBreak").filter { it.childText("subtype") == "section" }.forEach(lastMeasure::removeChild)
        var inside = false
        for (e in staff.children()) {
            if (e === firstMeasure) inside = true
            if (!inside) staff.removeChild(e)
            if (e === lastMeasure) inside = false
        }
    }

    private fun insertAtStart(staff: Element, elements: List<Element>) {
        val measure = staff.children("Measure").first()
        val voice = measure.children("voice").firstOrNull() ?: edit.doc.element("voice").also { measure.appendChild(it) }
        val firstEvent = voice.firstChild
        elements.forEach { voice.insertBefore(it, firstEvent) }
    }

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
                    val end = notes.tupletEnd(events, i)?.offset ?: full
                    notes.checkTuplet(offset, end, from, to, measure)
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
                    val kept = trimChordRest(element, offset, duration, from, to, held)
                    if (kept.isNotEmpty() && offset >= from) items += graceNotes
                    items += kept
                    graceNotes.clear()
                }

                "Breath" -> if (offset > from && offset < to) items += Item(element, offset)
                else -> if (offset >= from && (offset < to || offset == to && to == full)) items += Item(element, offset)
            }
        }
        notes.write(voice, items, from)
    }

    /** What is from [from] to [to] of a note or rest, which can be several notes or rests; empty when it is outside. */
    private fun trimChordRest(element: Element, offset: Frac, duration: Frac, from: Frac, to: Frac, held: HeldNotes): List<Item> {
        val start = maxOf(offset, from)
        val end = minOf(offset + duration, to)
        return when {
            start >= end -> emptyList()
            start == offset && end == offset + duration -> listOf(Item(element, offset, duration))
            element.tagName == "Rest" || offset < from && held == HeldNotes.OMIT -> notes.rests(start, end, wholeMeasure = start == from && end == to)
            else -> notes.shorten(element, start, end, struckAgain = offset < from)
        }
    }

    /** Makes the [first] measure keep the number it had. */
    private fun keepNumbers(first: Element) {
        first.children("noOffset").forEach(first::removeChild)
        if (range.firstNumber == 1) return
        first.insertBefore(edit.doc.element("noOffset", text = "${range.firstNumber - 1}"), first.firstChild)
    }
}
