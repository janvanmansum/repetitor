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

import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.writeText
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ExportProgressTest {
    @TempDir
    lateinit var dir: Path

    private val events = mutableListOf<String>()
    private val listener = object : ExportListener {
        override fun started(output: Path) {
            events += "start ${output.name}"
        }

        override fun finished(output: Path, success: Boolean) {
            events += "${if (success) "done" else "failed"} ${output.name}"
        }
    }

    private fun progress() = ExportProgress(listOf("S", "A", "T").map(dir::resolve), listener)

    private fun make(name: String, content: String = "mp3") = dir.resolve(name).writeText(content)

    @Test
    fun `a file is finished when the next one appears`() {
        val progress = progress()
        events shouldBe listOf("start S")
        make("S")
        progress.update()
        events shouldBe listOf("start S")
        make("A", "")
        progress.update()
        progress.update()
        events shouldBe listOf("start S", "done S", "start A")
    }

    @Test
    fun `the last file is finished when the process ends`() {
        val progress = progress()
        listOf("S", "A", "T").forEach { make(it) }
        progress.finish(true)
        events shouldBe listOf("start S", "done S", "start A", "done A", "start T", "done T")
    }

    @Test
    fun `the file being made has failed when the process fails`() {
        val progress = progress()
        make("S")
        make("A")
        progress.finish(false)
        events shouldBe listOf("start S", "done S", "start A", "failed A")
    }

    @Test
    fun `a file that is missing or empty has failed`() {
        val progress = progress()
        make("A", "")
        make("T")
        progress.finish(true)
        events shouldBe listOf("start S", "failed S", "start A", "failed A", "start T", "done T")
    }
}
