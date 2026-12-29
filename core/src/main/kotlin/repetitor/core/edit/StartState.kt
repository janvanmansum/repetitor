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
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element

/** Finds what holds at the start of the fragment but was written before it, such as the key, the level and the tempo. */
internal class StartState(private val context: CutContext) {
    private val edit = context.edit
    private val stream = context.stream
    private val range = context.range
    private val start = context.start
    private val end = context.end

    /** Copies of what holds at the start of the fragment in [staff] but was written before it. */
    fun of(staff: Element): List<Element> {
        val before = stream.events(staff).filter { it.measure < range.first || it.measure == range.first && it.offset <= range.from }
        val result = mutableListOf<Element>()
        fun take(select: (Element) -> Boolean) {
            val last = before.filter { select(it.element) }.maxByOrNull(context::tick) ?: return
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
    fun tempo(): Element? {
        val events = context.staves.flatMap { stream.events(it) }
        val tempos = events.filter { it.element.tagName == "Tempo" }.sortedBy(context::tick)
        // Worked out for all before any is changed.
        val values = tempos.indices.map { tempoValue(tempos, it) }
        fixPrimoTempos(tempos, values)

        val last = tempos.indexOfLast { context.tick(it) <= start }
        warnForGradualChange(events, tempos.getOrNull(last))
        if (last < 0 || isKeptAtStart(tempos[last])) return null
        return edit.doc.element(
            "Tempo",
            edit.doc.element("tempo", text = values[last] ?: return null),
            edit.doc.element("visible", text = "0"),
            edit.doc.element("text", text = "repetitor: tempo")
        )
    }

    /** The value of tempo [i]. MuseScore works out "a tempo" and "tempo primo" from the tempos before them, which may not be in the fragment. */
    private fun tempoValue(tempos: List<DynamicsEdit.Event>, i: Int): String? {
        val e = tempos[i].element
        val text = textOf(e)
        return when {
            e.childText("followText") != "1" || i == 0 -> e.childText("tempo")
            text.matches(PRIMO) -> tempoValue(tempos, 0)
            text.matches(A_TEMPO) -> tempoValue(tempos, i - 1)
            else -> e.childText("tempo")
        }
    }

    /** Gives every "tempo primo" in the fragment its value as a number, because the first tempo may not be in it. */
    private fun fixPrimoTempos(tempos: List<DynamicsEdit.Event>, values: List<String?>) = tempos.forEachIndexed { i, t ->
        if (i == 0 || context.tick(t) < start || !textOf(t.element).matches(PRIMO)) return@forEachIndexed
        val number = values[i] ?: return@forEachIndexed
        t.element.children("tempo").firstOrNull()?.textContent = number
        t.element.children("followText").forEach { t.element.removeChild(it) }
    }

    /** Warns when the tempo at the start is not that of [last], the last one written before it, but changes gradually. */
    private fun warnForGradualChange(events: List<DynamicsEdit.Event>, last: DynamicsEdit.Event?) {
        val from = last?.let(context::tick) ?: Frac.ZERO
        if (last != null && from == start) return
        val changes = events.mapNotNull(Line::inVoice).filter { it.type == "GradualTempoChange" && it.isStart }
        if (changes.any { context.tick(it.event) < start && stream.tick(it.otherMeasure, it.otherOffset) > from }) {
            context.warnings += "the tempo changes gradually before or at the start; it starts at the last tempo written before that"
        }
    }

    private fun textOf(tempo: Element): String = tempo.children("text").firstOrNull()?.textContent.orEmpty().trim().lowercase()

    private fun isKeptAtStart(e: DynamicsEdit.Event) = e.measure == range.first && e.offset == range.from

    companion object {
        private val A_TEMPO = Regex("""a tempo\.?""")
        private val PRIMO = Regex("""(tempo primo|tempo i|tempo 1|tempo 1o|tempo iº|tempo 1º)\.?""")
    }
}
