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

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.isExecutable
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import repetitor.core.RepetitorException
import repetitor.core.config.Settings
import repetitor.core.musescore.MuseScore.Companion.Os

/** Searches the MuseScore executable. The parameters are there for the tests: by default it searches this computer. */
internal class MuseScoreFinder(
    private val os: Os = MuseScore.os,
    private val home: String = System.getProperty("user.home"),
    private val root: String = "/",
    private val env: (String) -> String? = { System.getenv(it) },
) {
    /** Uses [configured] if given, else the MUSESCORE environment variable, else the first of the [candidates]. */
    fun locate(configured: String? = null): Path {
        val explicit = configured ?: env("MUSESCORE")
        if (explicit != null) {
            val path = Path(explicit.replaceFirst(Regex("^~"), Regex.escapeReplacement(home)))
            if (!path.isRegularFile()) throw RepetitorException("MuseScore not found at $path")
            return path
        }
        return candidates().firstOrNull() ?: throw RepetitorException(
            "MuseScore Studio 4 not found. Set 'musescore:' in ${Settings.path()}, " +
                    "set the MUSESCORE environment variable, or use --musescore."
        )
    }

    /** All MuseScore executables found, best first: the ones on the PATH, then the newest installed version. */
    fun candidates(): List<Path> = (onPath() + installed()).filter { it.isRegularFile() && it.isExecutable() }.distinct()

    private fun onPath(): List<Path> {
        val names = when (os) {
            Os.WINDOWS -> listOf("MuseScore4.exe")
            Os.MAC -> listOf("mscore")
            Os.LINUX -> listOf("mscore4portable", "musescore4", "mscore", "musescore")
        }
        val dirs = env("PATH").orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }
        return dirs.flatMap { dir -> names.map { Path(dir, it) } }
    }

    private fun installed(): List<Path> = when (os) {
        Os.WINDOWS -> listOfNotNull(env("ProgramFiles"), env("ProgramFiles(x86)")).flatMap { dir ->
            listOf("MuseScore Studio 4", "MuseScore 4").map { Path(dir, it, "bin", "MuseScore4.exe") }
        }

        Os.MAC -> listOf(Path(root, "Applications"), Path(home, "Applications")).flatMap { dir ->
            listOf("MuseScore Studio 4.app", "MuseScore 4.app").map { dir.resolve(it).resolve("Contents").resolve("MacOS").resolve("mscore") }
        }

        Os.LINUX -> (listOf(Path(root, "opt", "musescore"), Path(root, "opt")) +
                listOf("Applications", "bin", ".local/bin", "Downloads").map { Path(home, it) })
            .filter { Files.isDirectory(it) }
            .flatMap { dir -> dir.listDirectoryEntries().filter { isMuseScoreAppImage(it.name) } }
            .sortedWith { a, b -> versionComparator.compare(versionOf(b.name), versionOf(a.name)) } // newest first
    }

    private fun isMuseScoreAppImage(name: String) =
        name.startsWith("MuseScore", ignoreCase = true) && name.endsWith(".AppImage", ignoreCase = true)

    companion object {
        /** "MuseScore-Studio-4.7.6.261022093-x86_64.AppImage" -> [4, 7, 6, 261022093] */
        fun versionOf(name: String): List<Long> =
            Regex("""\d+(\.\d+)+""").find(name)?.value?.split('.')?.map { it.toLong() } ?: emptyList()

        val versionComparator = Comparator<List<Long>> { a, b ->
            a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: a.size.compareTo(b.size)
        }
    }
}
