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

import repetitor.core.RepetitorException

/** The value of the setting [name] that is written as [s], in upper or lower case; [default] when it is not set. */
internal inline fun <reified E : Enum<E>> parseEnum(name: String, s: String?, default: E): E =
    if (s == null) default else enumValues<E>().firstOrNull { it.name.equals(s.trim(), ignoreCase = true) }
        ?: throw RepetitorException("""$name must be one of ${enumValues<E>().joinToString(", ") { it.name.lowercase() }}, not "$s"""")
