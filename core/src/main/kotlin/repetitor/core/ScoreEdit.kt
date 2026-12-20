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
package repetitor.core

import com.fasterxml.jackson.databind.node.ArrayNode
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Adds parts to a copy of a score. Each new part goes after the existing parts, its staves after the existing
 * staves, and it gets a mixer channel at 0 dB. Call [result] for the new score; the original is not changed.
 */
internal class ScoreEdit(private val score: Score) {
    val doc: Document = parseXml(score.scoreXml)
    val scoreElement: Element = doc.scoreElement()
    val division: Int = scoreElement.childText("Division")?.toIntOrNull() ?: 480
    private val audio = score.audioSettingsCopy

    init {
        if (scoreElement.children("Part").isEmpty() || scoreElement.children("Staff").isEmpty()) {
            throw RepetitorException("${score.path} has no parts")
        }
    }

    /** The <Staff id=...> elements with the music of a part, found by counting the staves of the parts before it. */
    fun stavesOf(partId: String): List<Element> {
        val staves = scoreElement.children("Staff")
        var first = 0
        for (part in scoreElement.children("Part")) {
            val count = part.children("Staff").size
            if (part.getAttribute("id") == partId) return staves.subList(first, minOf(first + count, staves.size))
            first += count
        }
        return emptyList()
    }

    /**
     * Adds [part] (a <Part> element of [doc], with one <Staff> definition per staff) and its [staves] (with the measures).
     * Sets their ids and returns the id of the new part.
     *
     * @param mixerInstrumentId the instrument id MuseScore uses in its mixer, e.g. "piano" or "wood-blocks"
     */
    fun addPart(part: Element, staves: List<Element>, mixerInstrumentId: String): String {
        val parts = scoreElement.children("Part")
        val existingStaves = scoreElement.children("Staff")
        val partId = "${(parts.mapNotNull { it.getAttribute("id").toIntOrNull() }.maxOrNull() ?: parts.size) + 1}"
        part.setAttribute("id", partId)
        scoreElement.insertBefore(part, parts.last().nextSibling)
        var after = existingStaves.last().nextSibling
        staves.forEachIndexed { i, staff ->
            staff.setAttribute("id", "${existingStaves.size + i + 1}")
            scoreElement.insertBefore(staff, after)
            after = staff.nextSibling
        }
        (audio?.get("tracks") as? ArrayNode)?.addObject()?.apply {
            put("partId", partId)
            put("instrumentId", mixerInstrumentId)
            putObject("out").put("volumeDb", 0.0).put("balance", 0.0)
            putObject("soloMuteState").put("mute", false).put("solo", false)
        }
        return partId
    }

    /** Parses [xml] and makes it an element of [doc]. */
    fun importXml(xml: String): Element = doc.importNode(parseXml(xml.toByteArray()).documentElement, true) as Element

    fun result(): Score {
        val out = ByteArrayOutputStream()
        TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }.transform(DOMSource(doc), StreamResult(out))
        return score.with(out.toByteArray(), audio)
    }
}

internal fun Document.element(name: String, vararg children: Element, text: String? = null): Element =
    createElement(name).also { e ->
        text?.let { e.textContent = it }
        children.forEach { e.appendChild(it) }
    }

/** Removes, anywhere below this element, the elements for which [remove] is true. */
internal fun Element.removeDescendants(remove: (Element) -> Boolean) {
    val nodes = childNodes
    for (node in (0 until nodes.length).map { nodes.item(it) }.filterIsInstance<Element>()) {
        if (remove(node)) removeChild(node) else node.removeDescendants(remove)
    }
}

/** XML-escapes text for use in an element or attribute. */
internal fun xmlText(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
