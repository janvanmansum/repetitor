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
import repetitor.core.score.Part
import repetitor.core.score.Score
import repetitor.core.score.ScoreEdit
import repetitor.core.score.children
import repetitor.core.score.removeDescendants
import repetitor.core.score.xmlText

/**
 * Adds, for each voice, a piano part that plays the notes of that voice ("Piano: Bass"), so that every practice file
 * can have a piano doubling the voice it is for. The notes, dynamics, ties, slurs and hairpins are copied; things that
 * belong to the whole score (tempo, repeats, jumps) or that a piano should not play (lyrics, chord symbols) are not.
 */
object PlayAlongPianoTrack {
    const val PART_PREFIX = "Piano: "
    const val INSTRUMENT_ID = "keyboard.piano"

    /** Elements that are left out of the copy. */
    private val LEFT_OUT = setOf(
        "eid", "linked", "linkedMain", "Lyrics", "Harmony", "Tempo", "Jump", "Marker", "LayoutBreak", "RehearsalMark",
        "SystemText", "StaffText", "PlayTechAnnotation", "InstrumentChange", "startRepeat", "endRepeat",
    )
    private val LEFT_OUT_SPANNERS = setOf("Volta", "GradualTempoChange")

    /** The name of the voice a generated piano part plays, or null if [part] is not one. */
    fun voiceOf(part: Part): String? =
        if (part.instrumentId == INSTRUMENT_ID && part.name.startsWith(PART_PREFIX)) part.name.removePrefix(PART_PREFIX) else null

    /** A copy of [score] with a piano part for each of [voices], after the existing parts. */
    fun addTo(score: Score, voices: List<Part>): Score {
        val edit = ScoreEdit(score)
        for (voice in voices) {
            val voicePart = edit.scoreElement.children("Part").firstOrNull { it.getAttribute("id") == voice.id }
                ?: throw RepetitorException("Part ${voice.name} not found in ${score.path}")
            val staves = edit.stavesOf(voice.id).map { copy(it) }
            val name = xmlText(PART_PREFIX + voice.name)
            val part = edit.importXml(
                """
                <Part>
                  <trackName>$name</trackName>
                  <Instrument id="piano">
                    <longName>$name</longName>
                    <shortName>Pno.</shortName>
                    <trackName>$name</trackName>
                    <instrumentId>$INSTRUMENT_ID</instrumentId>
                    <Channel><program value="0"/><synti>Fluid</synti></Channel>
                  </Instrument>
                </Part>
            """.trimIndent()
            )
            // The staff definitions (clef, staff type) of the voice, so the copy reads the same.
            voicePart.children("Staff").reversed().forEach { part.insertBefore(copy(it), part.firstChild) }
            edit.addPart(part, staves, "piano")
        }
        return edit.result()
    }

    private fun copy(staff: Element): Element = (staff.cloneNode(true) as Element).apply {
        removeAttribute("id")
        if (tagName == "Staff" && children("Measure").isNotEmpty()) {
            // Frames (title, text) only belong in the first staff.
            children("VBox").plus(children("HBox")).plus(children("TBox")).plus(children("FBox")).forEach { removeChild(it) }
        }
        removeDescendants { it.tagName in LEFT_OUT || (it.tagName == "Spanner" && it.getAttribute("type") in LEFT_OUT_SPANNERS) }
    }
}
