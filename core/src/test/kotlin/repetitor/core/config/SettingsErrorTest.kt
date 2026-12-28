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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import repetitor.core.RepetitorException

class SettingsErrorTest {
    private val dir = Files.createTempDirectory("repetitor-test")
    private val file = dir.resolve("Piece.repetitor.yml")

    @AfterTest
    fun cleanUp() {
        dir.toFile().deleteRecursively()
    }

    /** The message for a file with this [text], without the path. */
    private fun message(text: String): String {
        Files.writeString(file, text)
        return shouldThrow<RepetitorException> { ConfigFiles.load(file) }.message!!.replace(file.toString(), "FILE")
    }

    /** Only the explanation. */
    private fun problem(text: String) = message(text).lines()[1].trim()

    @Test
    fun `a wrong value is shown in its line`() {
        message(
            """
            # Songs
            fragments:
              - name: A
                startMeasure: abc
            """.trimIndent()
        ) shouldBe """
            Error in FILE, line 4:
              startMeasure must be a whole number, not "abc"

              4 |     startMeasure: abc
                |                   ^
            """.trimIndent()
    }

    @Test
    fun `an unknown setting is shown in its line`() {
        val message = message(
            """
            part:
              mix:
                otherVoiceDb: -20
            """.trimIndent()
        )
        message.lines().first() shouldBe "Error in FILE, line 3:"
        message.lines().takeLast(2) shouldBe listOf("  3 |     otherVoiceDb: -20", "    |     ^")
    }

    @Test
    fun `a syntax error has the line and the problem`() {
        val indentation = message(
            """
            fragments:
              - name: A
                endMeasure: 4
             - name: B
            """.trimIndent()
        )
        indentation.lines().first() shouldBe "Error in FILE, line 4:"
        indentation shouldContain "the indentation is wrong here"
    }

    @Test
    fun `a list that is not closed has the line where it starts`() {
        problem(
            """
            bitrate: 128
            voices: [S1, S2
            wholeScore: yes
            """.trimIndent()
        ) shouldContain "(in the part that starts at line 2)"
    }

    @Test
    fun `a tab as indentation is explained`() {
        problem("part:\n\tpiano: yes") shouldBe "a tab cannot be used here; use spaces for the indentation"
    }

    @Test
    fun `what a value must be, without Java classes`() {
        problem("part: {piano: maybe}") shouldBe """piano must be yes or no, not "maybe""""
        problem("part: {mix: {focusDb: loud}}") shouldBe """focusDb must be a number, not "loud""""
        problem("voices: S1") shouldBe """voices must be a list, not "S1""""
        problem("voices: [S1, [A]]") shouldBe "number 2 of voices must be a text, not a list"
        problem("part: 3") shouldBe """part must be a group of settings, not "3""""
        problem("just text") shouldBe """the file must be a group of settings, not "just text""""
    }

    @Test
    fun `a wrong speed is shown in its line`() {
        val message = message(
            """
            part:
              speeds:
                - 100%
                - fast
            """.trimIndent()
        )
        message shouldContain "FILE, line 4:"
        message shouldContain """Speed "fast" must be a percentage"""
    }

    @Test
    fun `an error in a fragment names the file`() {
        val score = dir.resolve("Piece.mscz")
        Files.writeString(file, "fragments: [{name: A, startBeat: 2}]")
        val e = shouldThrow<RepetitorException> { namingFragmentsFile(score) { ConfigFiles.load(file)!!.checkedFragments() } }
        e.message shouldBe "Error in $file:\n  Fragment 'A': startBeat needs startMeasure"
    }
}
