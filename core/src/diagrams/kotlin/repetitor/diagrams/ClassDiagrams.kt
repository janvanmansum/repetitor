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
package repetitor.diagrams

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.reflect.KClass
import kotlin.reflect.KProperty1
import kotlin.reflect.KType
import kotlin.reflect.KVisibility
import kotlin.reflect.full.declaredMemberProperties
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.full.superclasses

/**
 * Writes the text Dokka puts on the page of each package: a class diagram in Mermaid, made from the compiled classes.
 *
 * Arguments: the directory with the compiled classes, and the file to write.
 */
fun main(args: Array<String>) {
    val (classesDir, target) = args.map(::Path)
    val packages = classesIn(classesDir).groupBy { it.java.packageName }.toSortedMap()
    val text = packages.map { (name, classes) -> "# Package $name\n\n```mermaid\n${ClassDiagram(classes).text()}```\n" }
    Files.createDirectories(target.parent)
    Files.writeString(target, text.joinToString("\n"))
}

/** The classes in [dir] that are not private, without the ones the compiler makes. */
private fun classesIn(dir: Path): List<KClass<*>> = Files.walk(dir).use { files ->
    files.filter { it.extension == "class" }.map { dir.relativize(it).invariantSeparatorsPathString.removeSuffix(".class") }.toList()
}.sorted()
    .map { Class.forName(it.replace('/', '.'), false, Thread.currentThread().contextClassLoader) }
    .filter { it.isAnnotationPresent(Metadata::class.java) && it.getAnnotation(Metadata::class.java).kind == 1 } // not a file or a lambda
    .filter { !it.isAnonymousClass && !it.isLocalClass && !it.isSynthetic }
    .map { it.kotlin }
    .filter { !it.isCompanion && generateSequence(it.java) { c -> c.enclosingClass }.all { c -> isVisible(c.kotlin.visibility) } }

private fun isVisible(visibility: KVisibility?) = visibility == KVisibility.PUBLIC || visibility == KVisibility.INTERNAL

/** The diagram of the [classes] of one package. Classes of other packages are only in it where these extend them or have them as a property. */
private class ClassDiagram(private val classes: List<KClass<*>>) {
    fun text(): String = buildString {
        appendLine("classDiagram")
        appendLine("  direction LR")
        for (c in classes) appendLine(describe(c))
        for (line in classes.flatMap { inheritance(it) + references(it) }.distinct()) appendLine("  $line")
    }

    private fun describe(c: KClass<*>): String {
        val kind = when {
            c.java.isEnum -> "enumeration"
            isObject(c) -> "object"
            c.java.isInterface -> "interface"
            c.isData -> "data"
            else -> null
        }
        val constants = if (c.java.isEnum) c.java.enumConstants.map { (it as Enum<*>).name } else emptyList()
        val members = constants + properties(c).map { "${it.name}: ${typeText(it.returnType)}" }
        val lines = listOfNotNull(kind?.let { "<<$it>>" }) + members
        val declaration = """  class ${id(c)}["${name(c)}"]"""
        return if (lines.isEmpty()) declaration else lines.joinToString("\n", "$declaration {\n", "\n  }") { "    $it" }
    }

    private fun isObject(c: KClass<*>) = c.java.declaredFields.any { it.name == "INSTANCE" && it.type == c.java }

    /** Those of the constructor first, in its order; the others by name. */
    private fun properties(c: KClass<*>): List<KProperty1<out Any, *>> {
        val order = c.primaryConstructor?.parameters.orEmpty().mapIndexed { i, p -> p.name to i }.toMap()
        return c.declaredMemberProperties.filter { isVisible(it.visibility) }
            .sortedWith(compareBy({ order[it.name] ?: Int.MAX_VALUE }, { it.name }))
    }

    private fun inheritance(c: KClass<*>): List<String> =
        c.superclasses.filter(::isOurs).map { "${id(it)} <|-- ${id(c)}" }

    private fun references(c: KClass<*>): List<String> =
        properties(c).flatMap { classesOf(it.returnType) }.filter { isOurs(it) && it != c }.map { "${id(c)} --> ${id(it)}" }

    private fun isOurs(c: KClass<*>) = c.java.packageName.startsWith("repetitor.")

    private fun classesOf(type: KType): List<KClass<*>> =
        listOfNotNull(type.classifier as? KClass<*>) + type.arguments.mapNotNull { it.type }.flatMap(::classesOf)

    /** "Map~String, Section~": Mermaid has ~ for the brackets of a type parameter. */
    private fun typeText(type: KType): String {
        val name = (type.classifier as? KClass<*>)?.let(::name) ?: "$type"
        val arguments = type.arguments.joinToString(", ") { it.type?.let(::typeText) ?: "*" }
        return name + (if (arguments.isEmpty()) "" else "~$arguments~") + (if (type.isMarkedNullable) "?" else "")
    }

    /** "MuseScore.Os" for a class in another class. */
    private fun name(c: KClass<*>): String =
        if (isOurs(c)) c.java.name.substringAfterLast('.').replace("\$Companion", "").replace('$', '.') else c.simpleName.orEmpty()

    private fun id(c: KClass<*>) = name(c).replace('.', '_')
}
