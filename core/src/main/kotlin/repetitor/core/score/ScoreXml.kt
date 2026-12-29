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
package repetitor.core.score

import org.w3c.dom.Document
import org.w3c.dom.Element
import repetitor.core.RepetitorException
import repetitor.core.edit.BeatTrack

/** A part of the score (one instrument or voice), as listed in the .mscx file. */
data class Part(val id: String, val name: String, val instrumentId: String) {
    /** MuseScore gives every vocal instrument an id that starts with "voice." (voice.soprano, voice.alto, ...). */
    val isVoice: Boolean get() = instrumentId.startsWith("voice.")

    /** The beat track that repetitor adds; see [BeatTrack]. */
    val isGeneratedBeat: Boolean get() = name == BeatTrack.PART_NAME && instrumentId == BeatTrack.INSTRUMENT_ID
}

/**
 * The score itself (the .mscx file, XML): the parts and the music. It is never changed: [ScoreEdit] works on a
 * [document] of its own and makes a new one.
 */
class ScoreXml(private val xml: ByteArray) {
    val parts: List<Part> = scoreElement().children("Part").map { part ->
        val id = part.getAttribute("id")
        val instrument = part.children("Instrument").firstOrNull()
        Part(
            id = id,
            name = part.childText("trackName") ?: instrument?.childText("longName") ?: "Part $id",
            instrumentId = instrument?.childText("instrumentId") ?: "",
        )
    }

    /** A new document at every call, so changing it does not change this score. */
    internal fun document(): Document = parseXml(xml)

    /** The top-level <Score> element of a new [document]. */
    internal fun scoreElement(): Element = document().scoreElement()

    /** The contents of the .mscx file. */
    fun toBytes(): ByteArray = xml.copyOf()

    companion object {
        internal fun of(document: Document): ScoreXml = ScoreXml(document.toBytes())
    }
}

/** The top-level <Score> element of an .mscx document. */
internal fun Document.scoreElement(): Element =
    documentElement.children("Score").firstOrNull() ?: throw RepetitorException("No <Score> element in the .mscx file")
