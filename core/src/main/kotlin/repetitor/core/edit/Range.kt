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

import java.math.BigDecimal
import repetitor.core.FragmentException
import repetitor.core.config.FragmentConfig
import repetitor.core.score.Frac
import repetitor.core.score.ScoreEdit

/** A fragment as measures: from offset [from] in the measure with index [first] to offset [to] in the one with index [last]. */
internal class Range(
    val first: Int, val from: Frac, val last: Int, val to: Frac,
    /** Whether the first measure starts, and the last one ends, where it does in the score. */
    val wholeStart: Boolean,
    val wholeEnd: Boolean,
    /** Where in a full measure the fragment starts and ends. */
    val startPosition: Frac,
    val endPosition: Frac,
    /** The number of the first measure, as MuseScore shows it. */
    val firstNumber: Int,
) {
    companion object {
        /** From the earliest start to the latest end of [ranges]. */
        fun around(ranges: List<Range>): Range {
            val s = ranges.minWith(compareBy({ it.first }, { it.from }))
            val e = ranges.maxWith(compareBy({ it.last }, { it.to }))
            return Range(s.first, s.from, e.last, e.to, s.wholeStart, e.wholeEnd, s.startPosition, e.endPosition, s.firstNumber)
        }

        /**
         * The measures and beats that [fragment] asks for, in the score of [edit].
         *
         * @param where what the range is of, for the errors
         */
        fun of(edit: ScoreEdit, fragment: FragmentConfig, where: String): Range = RangeFinder(edit, where).find(fragment)
    }
}

/** Finds measures and beats in the score of [edit]. A setting that does not fit the score is an error, which starts with [where]. */
private class RangeFinder(edit: ScoreEdit, private val where: String) {
    private val whole = 4 * edit.division
    private val measures = BeatTrack.measures(edit.scoreElement)
    private val numbers = measureNumbers(edit.scoreElement, whole)

    /** Where in a full measure each measure starts; not at 0 for the second part of a measure that is split. */
    private val starts = BeatTrack.starts(measures, whole).map { Frac.of(it.toLong(), whole.toLong()) }

    fun find(fragment: FragmentConfig): Range {
        if (measures.isEmpty()) fail("the score has no measures")
        val startMeasures = fragment.startMeasure?.let { measuresWith("startMeasure", it) } ?: 0..0
        val endMeasures = fragment.endMeasure?.let { measuresWith("endMeasure", it) } ?: measures.indices
        val (first, from) = fragment.startBeat?.let { findStart(startMeasures, it) } ?: (startMeasures.first to Frac.ZERO)
        val (last, to) = fragment.endBeforeBeat?.let { findEnd(endMeasures, it) } ?: (endMeasures.last to length(endMeasures.last))
        if (last < first || last == first && to <= from) fail("ends before it starts")
        return Range(first, from, last, to, from == Frac.ZERO, to == length(last), starts[first] + from, starts[last] + to, numbers[first])
    }

    /** The measures with [number]; more than one when a measure is split, or a pickup is not counted. */
    private fun measuresWith(setting: String, number: Int): IntRange {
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

    /** Which of [candidates] has [beat], and where in it that is. */
    private fun findStart(candidates: IntRange, beat: BigDecimal): Pair<Int, Frac> {
        val p = position("startBeat", beat, measures[candidates.first].meter)
        val i = candidates.firstOrNull { p >= starts[it] && p < starts[it] + length(it) }
            ?: fail("measure ${numbers[candidates.first]} has no beat $beat (startBeat)")
        return i to p - starts[i]
    }

    /** Which of [candidates] has something before [beat], and where in it that beat is; that can be its end. */
    private fun findEnd(candidates: IntRange, beat: BigDecimal): Pair<Int, Frac> {
        val p = position("endBeforeBeat", beat, measures[candidates.first].meter)
        val i = candidates.firstOrNull { p > starts[it] && p <= starts[it] + length(it) }
            ?: fail(
                "endBeforeBeat $beat leaves nothing of measure ${numbers[candidates.first]}, or is after its last beat; " +
                        "to end with a full measure, leave out endBeforeBeat"
            )
        return i to p - starts[i]
    }

    /** The position of [beat] in a full measure of [meter]. */
    private fun position(setting: String, beat: BigDecimal, meter: Meter): Frac {
        val p = beat.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
        if (p.scale() > 6 || p.precision() > 12) failInexact(setting, beat)
        val den = Math.pow(10.0, p.scale().toDouble()).toLong()
        val result = Frac.of(p.unscaledValue().toLong() - den, den * meter.denominator)
        val isNoteValue = result.den <= 64 && result.den and (result.den - 1) == 0L // a power of 2
        return if (isNoteValue) result else failInexact(setting, beat)
    }

    private fun length(measure: Int) = measures[measure].length

    private fun failInexact(setting: String, beat: BigDecimal): Nothing = fail("$setting $beat cannot be played exactly; use e.g. 4, 4.5 or 4.25")

    private fun fail(why: String): Nothing = throw FragmentException("$where: $why")
}
