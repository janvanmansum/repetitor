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

import repetitor.core.score.Frac
import repetitor.core.score.Level
import repetitor.core.score.Part
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit

/** A stretch of measures where a voice may be drowned out by a louder voice. Measure numbers as MuseScore shows them. */
data class Conflict(val voice: String, val firstMeasure: Int, val lastMeasure: Int, val own: Level, val other: Level, val otherVoice: String) {
    override fun toString() =
        "${if (firstMeasure == lastMeasure) "measure $firstMeasure" else "measures $firstMeasure-$lastMeasure"}: " +
                "$voice $own against $otherVoice $other"
}

/** Finds where a voice may be drowned out by a louder one. */
object Conflicts {
    /**
     * Where [focus] has a level at least [minLevels] below another voice (2 levels is about 14 dB, nearly all of the
     * default 16 dB between the practiced voice and the others). Rests are not taken into account.
     */
    fun find(score: Score, focus: Part, others: List<Part>, minLevels: Int = 2): List<Conflict> =
        join(focus.name, worstPerMeasure(score, focus, others, minLevels))

    /** The levels in a measure at the moment that [other] is the most above [own]. */
    private class Worst(val measureNumber: Int, val own: Level, val other: Level, val otherVoice: String) {
        val difference: Int get() = other.ordinal - own.ordinal
    }

    /** The worst conflict in each measure that has one, by the index of the measure. */
    private fun worstPerMeasure(score: Score, focus: Part, others: List<Part>, minLevels: Int): Map<Int, Worst> {
        val edit = ScoreEdit(score)
        val d = DynamicsEdit(edit)
        val focusMarks = edit.stavesOf(focus.id).firstOrNull()?.let(d::marks) ?: return emptyMap()
        val otherMarks = others.associateWith { p -> edit.stavesOf(p.id).firstOrNull()?.let(d::marks).orEmpty() }
        val ticks = (focusMarks.map { it.first } + otherMarks.values.flatten().map { it.first } + Frac.ZERO).distinct().sorted()

        val result = sortedMapOf<Int, Worst>()
        ticks.forEachIndexed { i, tick ->
            val own = d.levelAt(focusMarks, tick)
            val (loudest, level) = otherMarks.map { (p, m) -> p to d.levelAt(m, tick) }.maxByOrNull { it.second } ?: return@forEachIndexed
            if (level.ordinal - own.ordinal < minLevels) return@forEachIndexed
            // The levels stay the same until just before the next marking.
            val from = d.locate(tick).first
            val to = ticks.getOrNull(i + 1)?.let { d.locate(it - Frac.of(1, 1024)).first } ?: (d.measureCount - 1)
            for (m in from..to) {
                val found = Worst(d.measureNumber(d.tick(m, Frac.ZERO)), own, level, loudest.name)
                val worst = result[m]
                if (worst == null || found.difference > worst.difference) result[m] = found
            }
        }
        return result
    }

    /** Joins measures that follow each other to one conflict, with the levels of the worst of them. */
    private fun join(voice: String, worstPerMeasure: Map<Int, Worst>): List<Conflict> {
        val stretches = mutableListOf<MutableList<Worst>>()
        var previous: Int? = null
        for ((measure, worst) in worstPerMeasure) {
            if (previous == null || measure != previous + 1) stretches += mutableListOf<Worst>()
            stretches.last() += worst
            previous = measure
        }
        return stretches.map { stretch ->
            val worst = stretch.maxBy { it.difference } // the first of them, when several are as bad
            Conflict(voice, stretch.first().measureNumber, stretch.last().measureNumber, worst.own, worst.other, worst.otherVoice)
        }
    }
}
