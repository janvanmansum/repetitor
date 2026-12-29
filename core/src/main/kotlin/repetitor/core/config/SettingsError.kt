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

import com.fasterxml.jackson.annotation.JsonPropertyOrder
import com.fasterxml.jackson.databind.JsonMappingException
import com.fasterxml.jackson.databind.exc.InvalidNullException
import com.fasterxml.jackson.databind.exc.MismatchedInputException
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import org.yaml.snakeyaml.error.Mark
import org.yaml.snakeyaml.error.MarkedYAMLException
import org.yaml.snakeyaml.nodes.MappingNode
import org.yaml.snakeyaml.nodes.Node
import org.yaml.snakeyaml.nodes.ScalarNode
import org.yaml.snakeyaml.nodes.SequenceNode
import repetitor.core.FragmentException
import repetitor.core.RepetitorException

/** What is wrong in the settings file [path], for the user: with the line it is about when that is known, instead of Java classes. */
internal fun settingsError(path: Path, cause: Exception): RepetitorException {
    val text = Files.readAllBytes(path).toString(Charsets.UTF_8).removePrefix("\uFEFF")
    // The settings are read by way of a tree without line numbers, so the place is looked up in the text.
    val root = try {
        YamlDocument.compose(text)
    } catch (e: MarkedYAMLException) {
        return RepetitorException(describe(path, text, e.problemMark ?: e.contextMark, syntaxProblem(e)), cause)
    } catch (_: Exception) {
        null
    }
    val causes = generateSequence<Throwable>(cause) { it.cause }.toList()
    val own = causes.firstOrNull { it is RepetitorException } // e.g. from Speed
    val mapping = causes.firstNotNullOfOrNull { it as? JsonMappingException }
    val place = root?.let { find(it, mapping?.path.orEmpty()) }
    val message = when {
        own != null -> own.message
        mapping is UnrecognizedPropertyException -> unknownSetting(mapping)
        mapping is InvalidNullException -> "${settingName(mapping)} is missing or empty"
        mapping is MismatchedInputException -> wrongValue(mapping, place?.value)
        else -> cause.message?.lineSequence()?.first() // the rest is about the Java classes
    }
    val mark = if (mapping is UnrecognizedPropertyException) place?.key?.startMark else place?.value?.startMark
    return RepetitorException(describe(path, text, mark, message.orEmpty()), cause)
}

/** Runs [block], and adds to an error in a fragment of [score] which file the fragment is in. */
fun <T> namingFragmentsFile(score: Path, block: () -> T): T = try {
    block()
} catch (e: FragmentException) {
    throw RepetitorException("Error in ${ConfigFiles.fragmentsPath(score)}:\n  ${e.message}", e)
}

private fun describe(path: Path, text: String, mark: Mark?, message: String): String {
    val line = mark?.let { text.lines().getOrNull(it.line) } ?: return "Error in $path:\n  $message"
    val number = "${mark.line + 1}"
    // A tab stays a tab, so that the ^ is below the right character.
    val indent = line.take(mark.column).map { if (it == '\t') '\t' else ' ' }.joinToString("")
    return """
        |Error in $path, line $number:
        |  $message
        |
        |  $number | $line
        |  ${" ".repeat(number.length)} | $indent^
    """.trimMargin()
}

private fun syntaxProblem(e: MarkedYAMLException): String {
    val problem = e.problem.orEmpty()
    val message = when {
        problem.startsWith("expected <block end>") -> "the indentation is wrong here or in a line above, or something is missing before this"
        "(TAB)" in problem -> "a tab cannot be used here; use spaces for the indentation"
        else -> problem
    }
    // E.g. a list without its ] is only noticed later.
    val start = e.contextMark?.line?.takeIf { it != e.problemMark?.line } ?: return message
    return "$message (in the part that starts at line ${start + 1})"
}

/** A setting in the file; [key] is null for an item of a list and for the whole file. */
private class Place(val key: Node?, val value: Node)

/** The setting at [path], or the nearest one around it that is in the file. */
private fun find(root: Node, path: List<JsonMappingException.Reference>): Place {
    var place = Place(null, root)
    for (step in path) {
        val node = place.value
        place = when {
            node is MappingNode && step.fieldName != null ->
                node.value.lastOrNull { (it.keyNode as? ScalarNode)?.value == step.fieldName }?.let { Place(it.keyNode, it.valueNode) }

            node is SequenceNode -> node.value.getOrNull(step.index)?.let { Place(null, it) }
            else -> null
        } ?: return place
    }
    return place
}

/** The name of the setting, such as startMeasure, or "number 2 of voices" for an item of a list. */
private fun settingName(e: JsonMappingException): String {
    val name = e.path.lastOrNull { it.fieldName != null }?.fieldName ?: return "the file"
    val item = e.path.last().takeIf { it.fieldName == null } ?: return name
    return "number ${item.index + 1} of $name"
}

private fun wrongValue(e: MismatchedInputException, value: Node?): String {
    val type = e.targetType
    val expected = when {
        type == null -> "something else"
        type == Int::class.java || type == Int::class.javaObjectType -> "a whole number"
        type == Double::class.java || type == Double::class.javaObjectType || type == BigDecimal::class.java -> "a number"
        type == Boolean::class.java || type == Boolean::class.javaObjectType -> "yes or no"
        type == String::class.java -> "a text"
        Collection::class.java.isAssignableFrom(type) -> "a list"
        else -> "a group of settings"
    }
    val found = when (value) {
        is ScalarNode -> if (value.value.isEmpty()) "empty" else "\"${value.value}\""
        is SequenceNode -> "a list"
        is MappingNode -> "a group of settings"
        else -> null
    }
    return "${settingName(e)} must be $expected${found?.let { ", not $it" }.orEmpty()}"
}

private fun unknownSetting(e: UnrecognizedPropertyException): String {
    // The path to the setting, such as fragments, [1], part, mix, otherVoiceDb.
    val place = e.path.dropLast(1).joinToString(": ") { it.fieldName ?: "number ${it.index + 1}" }
    // List the settings in the order in which they are written to a file.
    val order = e.referringClass.getAnnotation(JsonPropertyOrder::class.java)?.value?.toList()
        ?: e.referringClass.declaredFields.map { it.name }
    val possible = e.knownPropertyIds.map { it.toString() }.sortedBy { order.indexOf(it) }
    return """unknown setting "${e.propertyName}"""" + (if (place.isEmpty()) "" else """ in "$place"""") +
            ". Possible here: ${possible.joinToString()}"
}
