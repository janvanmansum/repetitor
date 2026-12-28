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
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element

/** When a pickup and a short last measure are filled up: where measures are added, or always. */
enum class FillMeasures { AUTO, ALWAYS }

/**
 * Adds measures before and after a score: to get ready for the start, also when the file is played on repeat. They are
 * empty, except that the beat track (see [BeatTrack]) goes on in them. Before the score they have its first time
 * signature and tempo, after it the last ones.
 *
 * A pickup is first filled up to a full measure, so that the beats count on into it; the same goes for a short last
 * measure. Those fills come on top of the measures asked for; see [FillMeasures] for when they are added. Each is a measure of its own, not a longer pickup, so that
 * a repeat or D.C. goes back to the pickup itself.
 */
object LeadMeasures {
    /** Labels of the markers that jumps are redirected to. */
    private const val START = "repetitorStart"
    private const val LEAD_OUT = "repetitorLeadOut"

    /**
     * A copy of [score] with [leadIn] measures before it and [leadOut] after it; [score] itself when there is nothing to add.
     *
     * @param beatGroups the groups of the beats, as for [BeatTrack.addTo]
     * @param fill whether a pickup and a short last measure are also filled up where no measures are added
     * @param position where in a full measure the score starts and ends, for a fragment (see [Cut]); null to work it out
     */
    fun addTo(
        score: Score,
        leadIn: Int,
        leadOut: Int,
        beatGroups: Map<String, String> = emptyMap(),
        fill: FillMeasures = FillMeasures.AUTO,
        position: Pair<Frac, Frac>? = null,
    ): Score {
        val always = fill == FillMeasures.ALWAYS
        if (leadIn == 0 && leadOut == 0 && !always) return score
        val edit = ScoreEdit(score)
        val measures = BeatTrack.measures(edit.scoreElement)
        if (measures.isEmpty()) return score
        val whole = 4 * edit.division
        val starts = BeatTrack.starts(measures, whole)
        val beatStaves = score.parts.filter { it.isGeneratedBeat }.flatMap { edit.stavesOf(it.id) }
        val staves = edit.scoreElement.children("Staff")

        /** An empty measure, or with the beats in the staff of the beat track. */
        fun measure(staff: Element, new: New): Element {
            val voice = edit.doc.element("voice")
            val events = if (staff in beatStaves) BeatTrack.events(new.info, new.start, edit.division, beatGroups)
            else listOf(BeatTrack.Rest("measure", new.info.len ?: new.info.meter.toString()))
            events.forEach { voice.appendChild(it.toXml(edit.doc)) }
            // Irregular measures are not counted, so the measure numbers stay those of the score.
            return edit.doc.element("Measure", edit.doc.element("irregular", text = "1"), voice)
                .also { m -> new.info.len?.let { m.setAttribute("len", it) } }
        }

        val firstStaff = staves.first().children("Measure")
        val first = measures.first()
        val before = if (leadIn == 0 && !always) emptyList() else List(leadIn) { New.full(first.meter) } +
                listOfNotNull(New.between(first.meter, Frac.ZERO, position?.first ?: Frac.of(starts.first().toLong(), whole.toLong()), whole))
        val after = if (leadOut == 0 && !always) emptyList() else {
            // With a Fine, the score ends in that measure. The time signature there is only used if it is also the last one.
            val lastIndex = fineMeasure(firstStaff)?.takeIf { measures[it].meter == measures.last().meter } ?: measures.lastIndex
            val last = measures[lastIndex]
            val length = last.len?.let { Frac.parse(it) } ?: last.meter.length
            val end = position?.second?.takeIf { lastIndex == measures.lastIndex } ?: Frac.of(starts[lastIndex].toLong(), whole.toLong()) + length
            listOfNotNull(New.between(last.meter, end, last.meter.length, whole)) + List(leadOut) { New.full(last.meter) }
        }
        if (before.isEmpty() && after.isEmpty()) return score

        if (after.isNotEmpty()) {
            for (staff in staves) {
                val lastMeasure = staff.children("Measure").lastOrNull() ?: continue
                // A section break here would put a pause before the measures.
                lastMeasure.children("LayoutBreak").filter { it.childText("subtype") == "section" }.forEach { lastMeasure.removeChild(it) }
                val next = lastMeasure.nextSibling
                after.forEach { staff.insertBefore(measure(staff, it), next) }
            }
            playAfterFine(edit, staves.first().children("Measure"), after.size)
        }
        if (before.isNotEmpty()) {
            repeatFromStart(edit, firstStaff)
            val events = DynamicsEdit(edit)
            for (staff in staves) {
                val firstMeasure = staff.children("Measure").firstOrNull() ?: continue
                val tempos = events.events(staff).filter { it.element.tagName == "Tempo" && it.measure == 0 && it.offset == Frac.ZERO }
                val added = before.map { measure(staff, it) }
                added.forEach { staff.insertBefore(it, firstMeasure) }
                val voice = added.first().children("voice").first()
                val firstEvent = voice.firstChild
                firstMeasure.children("voice").firstOrNull()?.children()?.filter { it.tagName in AT_START }?.distinctBy { it.tagName }
                    ?.forEach { voice.insertBefore(events.copyOf(it), firstEvent) }
                tempos.forEach { voice.insertBefore(it.element, firstEvent) } // moved, not copied: it holds from here on
            }
        }
        return edit.result()
    }

    /** What a staff starts with; MuseScore takes a score without a time signature to be in 4/4. */
    private val AT_START = setOf("KeySig", "TimeSig")

    private val Meter.length: Frac get() = Frac.of(numerator.toLong(), denominator.toLong())

    /** A measure to add, that starts [start] ticks into a full one. */
    private class New(val info: BeatTrack.MeasureInfo, val start: Int) {
        companion object {
            fun full(meter: Meter) = New(BeatTrack.MeasureInfo(meter, null), 0)

            /** The part of a full measure from [from] to [to]; null when that is nothing. */
            fun between(meter: Meter, from: Frac, to: Frac, whole: Int): New? =
                if (to <= from) null
                else New(BeatTrack.MeasureInfo(meter, (to - from).toString()), (from.num * whole / from.den).toInt())
        }
    }

    private fun isSectionEnd(measure: Element) = measure.children("LayoutBreak").any { it.childText("subtype") == "section" }

    /** Makes repeats and jumps to the start of the score go to its first measure, not to the measures added before it. */
    private fun repeatFromStart(edit: ScoreEdit, measures: List<Element>) {
        // Later sections have a start of their own.
        val section = measures.take(measures.indexOfFirst(::isSectionEnd).let { if (it < 0) measures.size else it + 1 })
        val firstMeasure = section.first()
        val firstRepeat = section.firstOrNull { it.children("startRepeat").isNotEmpty() || it.children("endRepeat").isNotEmpty() }
        if (firstRepeat != null && firstRepeat.children("startRepeat").isEmpty()) {
            firstMeasure.insertBefore(edit.doc.element("startRepeat"), firstMeasure.firstChild)
        }
        val jumps = section.flatMap { it.children("Jump") }.flatMap { it.children("jumpTo") }.filter { it.textContent.trim() == "start" }
        if (jumps.isEmpty()) return
        jumps.forEach { it.textContent = START }
        mark(edit, firstMeasure, START)
    }

    /** The jumps in the last section of the score after which it ends halfway, at a Fine. */
    private fun jumpsToFine(measures: List<Element>): List<Element> {
        val lastSection = measures.drop(measures.dropLast(1).indexOfLast(::isSectionEnd) + 1)
        return lastSection.flatMap { it.children("Jump") }.filter {
            it.childText("playUntil").let { until -> until != null && until != "end" } && it.childText("continueAt") == null
        }
    }

    /** The index of the measure with the Fine where the score ends, or null if it ends at the last measure. */
    private fun fineMeasure(measures: List<Element>): Int? {
        val label = jumpsToFine(measures).lastOrNull()?.childText("playUntil") ?: return null
        return measures.indexOfLast { m -> m.children("Marker").any { it.childText("label") == label } }.takeIf { it >= 0 }
    }

    /** Makes a score that ends halfway, at a Fine, go on with the [added] measures at the end. */
    private fun playAfterFine(edit: ScoreEdit, measures: List<Element>, added: Int) {
        val jumps = jumpsToFine(measures)
        if (jumps.isEmpty()) return
        for (jump in jumps) {
            jump.children("continueAt").forEach { jump.removeChild(it) }
            jump.appendChild(edit.doc.element("continueAt", text = LEAD_OUT))
        }
        mark(edit, measures[measures.size - added], LEAD_OUT)
    }

    /** Puts a marker in [measure] that jumps can go to. */
    private fun mark(edit: ScoreEdit, measure: Element, label: String) {
        val marker = edit.doc.element(
            "Marker",
            edit.doc.element("text", text = label),
            edit.doc.element("label", text = label),
            edit.doc.element("markerType", text = "segno")
        )
        measure.insertBefore(marker, measure.children("voice").firstOrNull())
    }
}
