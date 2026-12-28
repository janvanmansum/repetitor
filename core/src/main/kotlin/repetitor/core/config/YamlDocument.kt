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
package repetitor.core.config

import java.io.StringReader
import java.io.StringWriter
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.DumperOptions.FlowStyle
import org.yaml.snakeyaml.DumperOptions.ScalarStyle
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.comments.CommentLine
import org.yaml.snakeyaml.nodes.MappingNode
import org.yaml.snakeyaml.nodes.Node
import org.yaml.snakeyaml.nodes.NodeTuple
import org.yaml.snakeyaml.nodes.ScalarNode
import org.yaml.snakeyaml.nodes.SequenceNode
import org.yaml.snakeyaml.nodes.Tag

/**
 * A YAML file with comments, built from SnakeYAML nodes: top-level entries with an empty line between them. An entry
 * can be commented out, which YAML itself has no notion of. Comments after a value are lined up.
 */
internal class YamlDocument {
    private val blocks = mutableListOf<String>()

    /** A comment of its own, not above an entry. */
    fun comment(text: String) {
        blocks += asComment(text)
    }

    fun entry(key: String, value: Node, comment: String? = null, commentedOut: Boolean = false) =
        entry(NodeTuple(plain(key), value), comment, commentedOut)

    fun entry(entry: NodeTuple, comment: String? = null, commentedOut: Boolean = false) {
        val yaml = write(mapping(listOf(entry)))
        blocks += listOfNotNull(comment?.let(::asComment), if (commentedOut) asComment(yaml) else yaml).joinToString("\n")
    }

    override fun toString(): String = blocks.joinToString("\n\n", postfix = "\n")

    companion object {
        /** The column of the comments after a value. */
        private const val COMMENT_COLUMN = 28

        /** Put in front of a comment after a value while writing, to tell it from a # in a value. */
        private const val MARK = "\uE000"

        private fun asComment(text: String) = text.lines().joinToString("\n") { "# $it".trimEnd() }

        /** A value written without quotes, unless it needs them. */
        fun plain(value: String, tag: Tag = Tag.STR) = ScalarNode(tag, value, null, null, ScalarStyle.PLAIN)

        fun quoted(value: String) = ScalarNode(Tag.STR, value, null, null, ScalarStyle.DOUBLE_QUOTED)

        fun sequence(items: List<Node>) = SequenceNode(Tag.SEQ, items, FlowStyle.BLOCK)

        fun mapping(entries: List<NodeTuple>) = MappingNode(Tag.MAP, entries, FlowStyle.BLOCK)

        /** A mapping with keys and values in quotes. */
        fun quoted(map: Map<String, String>) = mapping(map.map { (key, value) -> NodeTuple(quoted(key), quoted(value)) })

        /** The tree of [text], with its comments. */
        fun read(text: String): MappingNode =
            Yaml(LoaderOptions().apply { isProcessComments = true }).compose(StringReader(text)) as MappingNode

        /** The tree of [text], in which every node knows its line; null for an empty text. */
        fun compose(text: String): Node? = Yaml(LoaderOptions()).compose(StringReader(text))

        private fun write(node: Node): String {
            markComments(node)
            val options = DumperOptions().apply {
                isProcessComments = true
                indent = 2
                indicatorIndent = 2
                indentWithIndicator = true
                splitLines = false
            }
            val text = StringWriter().also { Yaml(options).serialize(node, it) }.toString()
            return text.trimEnd().lines().joinToString("\n") { line ->
                val at = line.indexOf("#$MARK")
                if (at < 0) line else line.take(at).trimEnd().padEnd(COMMENT_COLUMN - 1) + " #" + line.drop(at + 1 + MARK.length)
            }
        }

        private fun markComments(node: Node) {
            node.inLineComments = node.inLineComments?.map { CommentLine(null, null, MARK + it.value, it.commentType) }
            when (node) {
                is MappingNode -> node.value.forEach { markComments(it.keyNode); markComments(it.valueNode) }
                is SequenceNode -> node.value.forEach(::markComments)
            }
        }
    }
}
