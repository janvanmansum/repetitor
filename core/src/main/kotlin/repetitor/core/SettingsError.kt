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

import com.fasterxml.jackson.annotation.JsonPropertyOrder
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException
import java.nio.file.Path

/** A readable error for [cause], which came up while reading the settings file [path]. */
internal fun settingsError(path: Path, cause: Exception): RepetitorException {
    val causes = generateSequence<Throwable>(cause) { it.cause }.toList()
    val own = causes.firstOrNull { it is RepetitorException } // e.g. from Speed
    val unknown = causes.firstNotNullOfOrNull { it as? UnrecognizedPropertyException }
    val message = when {
        own != null -> own.message
        unknown != null -> unknownSetting(unknown)
        else -> cause.message?.lineSequence()?.first() // the rest is about the Java classes
    }
    return RepetitorException("Error in $path: $message", cause)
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
