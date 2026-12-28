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
import repetitor.core.score.childText
import repetitor.core.score.children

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

/** How long a measure is, which can be shorter or longer than its time signature says. */
internal val BeatTrack.MeasureInfo.length: Frac
    get() = Frac.parse(len) ?: Frac.of(meter.numerator.toLong(), meter.denominator.toLong())
