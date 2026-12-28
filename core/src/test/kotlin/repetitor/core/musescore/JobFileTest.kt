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

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.test.Test
import org.junit.jupiter.api.io.TempDir

class JobFileTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the file has an entry with absolute paths for every job, in order`() {
        val jobs = listOf(
            ExportJob(Path.of("song-alto.mscz"), Path.of("song-alto.mp3")),
            ExportJob(dir.resolve("song-bass.mscz"), dir.resolve("song-bass.mp3")),
        )
        val jobFile = JobFile(dir.resolve("job.json"))

        jobFile.write(jobs)

        jacksonObjectMapper().readValue<List<Map<String, String>>>(jobFile.path.toFile()) shouldBe jobs.map {
            mapOf("in" to it.input.absolutePathString(), "out" to it.output.absolutePathString())
        }
    }
}
