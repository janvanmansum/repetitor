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
import java.math.RoundingMode
import org.w3c.dom.Element
import repetitor.core.config.Speed
import repetitor.core.score.Frac
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit
import repetitor.core.score.childText
import repetitor.core.score.children
import repetitor.core.score.element

/**
 * Changes the tempo of a score. MuseScore then plays it slower or faster at the same pitch. Gradual changes and
 * fermatas are relative to the tempo in MuseScore, so they follow by themselves.
 */
object Tempo {
    /** MuseScore's tempo for a score without a tempo marking, in quarter notes per second. */
    private const val DEFAULT_TEMPO = 2.0

    /** MuseScore's pause after a section break in seconds, when neither the break nor the style has one. */
    private const val DEFAULT_SECTION_PAUSE = 3.0

    /** A copy of [score] at [speed]; [score] itself when that is 100%. */
    fun apply(score: Score, speed: Speed): Score {
        if (speed.isNormal) return score
        val edit = ScoreEdit(score)
        val staves = edit.scoreElement.children("Staff")

        // followText stays: without it MuseScore plays "a tempo" and "tempo primo" at the number in the file.
        staves.flatMap { it.descendants("Tempo") }.flatMap { it.children("tempo") }.forEach { scale(it, speed.factor) }

        // Pauses are in seconds, whatever the tempo.
        val breaks = staves.flatMap { it.descendants("LayoutBreak") }
        breaks.filter { it.childText("subtype") == "section" && it.children("pause").isEmpty() }.forEach {
            val pause = score.styleValue("sectionPause")?.toDoubleOrNull() ?: DEFAULT_SECTION_PAUSE
            it.appendChild(edit.doc.element("pause", text = number(pause)))
        }
        (breaks + staves.flatMap { it.descendants("Breath") }).flatMap { it.children("pause") }.forEach { scale(it, 1 / speed.factor) }

        val stream = DynamicsEdit(edit)
        val tempoAtStart = staves.any { staff ->
            stream.events(staff).any { it.element.tagName == "Tempo" && it.measure == 0 && it.offset == Frac.ZERO }
        }
        if (!tempoAtStart) {
            stream.insert(
                staves.first(), Frac.ZERO, edit.doc.element(
                    "Tempo",
                    edit.doc.element("tempo", text = number(DEFAULT_TEMPO * speed.factor)),
                    edit.doc.element("visible", text = "0"),
                    edit.doc.element("text", text = "repetitor: $speed")
                )
            )
        }
        return edit.result()
    }

    private fun scale(e: Element, factor: Double) {
        e.textContent = number((e.textContent.trim().toDoubleOrNull() ?: return) * factor)
    }

    private fun number(value: Double): String =
        BigDecimal(value).setScale(9, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private fun Element.descendants(name: String): List<Element> =
        getElementsByTagName(name).let { nodes -> (0 until nodes.length).map { nodes.item(it) as Element } }
}
