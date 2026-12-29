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

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.test.Test
import org.junit.jupiter.api.io.TempDir
import repetitor.core.RepetitorException

class SoundFontsTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `SoundFonts are found in subdirectories too, by their file name`() {
        dir.resolve("FluidR3_GM.sf2").createFile()
        dir.resolve("readme.txt").createFile()
        dir.resolve("choir").createDirectories().resolve("My Choir.SF3").createFile()
        SoundFonts.installed(listOf(dir, dir.resolve("missing"))) shouldBe listOf("FluidR3_GM", "My Choir")
        shouldNotThrowAny { SoundFonts.check("My Choir", listOf(dir)) }
    }

    @Test
    fun `a SoundFont that is not there is an error that names the others`() {
        dir.resolve("FluidR3_GM.sf2").createFile()
        val message = shouldThrow<RepetitorException> { SoundFonts.check("FluidR3", listOf(dir)) }.message!!
        message shouldContain """SoundFont "FluidR3" not found in $dir"""
        message shouldContain "Known: MS Basic, FluidR3_GM."
    }

    @Test
    fun `the SoundFont of MuseScore itself is always there`() {
        SoundFonts.installed(listOf(dir)).shouldBeEmpty()
        shouldNotThrowAny { SoundFonts.check("MS Basic", listOf(dir)) }
    }
}
