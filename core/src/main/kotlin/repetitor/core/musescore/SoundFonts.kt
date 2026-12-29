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
package repetitor.core.musescore

import java.nio.file.FileVisitOption
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.nameWithoutExtension
import repetitor.core.RepetitorException

/** The SoundFonts MuseScore can use. The name of one is its file name without the extension. */
object SoundFonts {
    /** The SoundFont that comes with MuseScore. */
    const val BASIC = "MS Basic"
    private val EXTENSIONS = setOf("sf2", "sf3")

    /** The names of the SoundFonts in [dirs] and their subdirectories, sorted. */
    fun installed(dirs: List<Path> = MuseScoreSettings.soundFontDirs()): List<String> = dirs.filter { it.isDirectory() }
        .flatMap { dir ->
            Files.walk(dir, FileVisitOption.FOLLOW_LINKS).use { paths ->
                paths.filter { it.extension.lowercase() in EXTENSIONS && it.isRegularFile() }.map { it.nameWithoutExtension }.toList()
            }
        }.distinct().sorted()

    /**
     * Fails when MuseScore does not have the SoundFont [name]. MuseScore itself does not report that: it uses [BASIC]
     * instead, and ignores the sounds chosen for the voices.
     */
    fun check(name: String, dirs: List<Path> = MuseScoreSettings.soundFontDirs()) {
        if (name == BASIC) return
        val installed = installed(dirs)
        if (name in installed) return
        throw RepetitorException(
            """SoundFont "$name" not found in ${dirs.joinToString()}. """ +
                    "Known: ${(listOf(BASIC) + installed).joinToString()}. The name is the file name without .sf2 or .sf3."
        )
    }
}
