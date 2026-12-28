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

import java.io.ByteArrayOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Document
import org.w3c.dom.Element

internal fun parseXml(xml: ByteArray): Document {
    val factory = DocumentBuilderFactory.newInstance().apply {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }
    return factory.newDocumentBuilder().parse(xml.inputStream())
}

internal fun Document.toBytes(): ByteArray {
    val out = ByteArrayOutputStream()
    TransformerFactory.newInstance().newTransformer().apply {
        setOutputProperty(OutputKeys.ENCODING, "UTF-8")
    }.transform(DOMSource(this), StreamResult(out))
    return out.toByteArray()
}

/** All child elements. */
internal fun Element.children(): List<Element> =
    (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()

internal fun Element.children(name: String): List<Element> {
    val nodes = childNodes
    return (0 until nodes.length).map { nodes.item(it) }.filterIsInstance<Element>().filter { it.tagName == name }
}

internal fun Element.childText(name: String): String? =
    children(name).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }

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
