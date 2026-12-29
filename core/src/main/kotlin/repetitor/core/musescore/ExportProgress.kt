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

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile

/** Is told how an export proceeds. Every file that is started is also finished, before the next one is started. */
interface ExportListener {
    fun started(output: Path)

    fun finished(output: Path, success: Boolean)

    companion object {
        val NONE = object : ExportListener {
            override fun started(output: Path) = Unit
            override fun finished(output: Path, success: Boolean) = Unit
        }
    }
}

/**
 * Follows a MuseScore process that makes [outputs]. MuseScore does not report its progress, but it makes the files one by
 * one, in order, and creates each when it starts on it: so a file is finished when a later one exists.
 */
internal class ExportProgress(private val outputs: List<Path>, private val listener: ExportListener) {
    private var current = 0

    init {
        outputs.firstOrNull()?.let(listener::started)
    }

    /** Looks which files there are now, and reports what changed. */
    fun update() = advanceTo(outputs.indexOfLast { it.exists() })

    /** Reports the rest, after the process has ended. With [success] false, the file it was working on has failed. */
    fun finish(success: Boolean) {
        update()
        if (success) advanceTo(outputs.lastIndex)
        outputs.getOrNull(current)?.let { listener.finished(it, success && isMade(it)) }
    }

    private fun advanceTo(index: Int) {
        while (current < index) {
            listener.finished(outputs[current], isMade(outputs[current]))
            listener.started(outputs[++current])
        }
    }

    private fun isMade(output: Path) = output.isRegularFile() && Files.size(output) > 0
}
