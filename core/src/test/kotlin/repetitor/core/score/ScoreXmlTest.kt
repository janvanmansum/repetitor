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
package repetitor.core.score

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import repetitor.core.RepetitorException

class ScoreXmlTest {
    private fun scoreXml(xml: String) = ScoreXml(compactXml(xml).toByteArray())

    private val scoreXml = scoreXml(
        """
        <museScore version="4.60">
          <Score>
            <Part id="1">
              <trackName>Soprano</trackName>
              <Instrument><longName>S.</longName><instrumentId>voice.soprano</instrumentId></Instrument>
            </Part>
            <Part id="2">
              <Instrument><longName>Organ</longName></Instrument>
            </Part>
            <Part id="3"/>
          </Score>
        </museScore>
    """
    )

    @Test
    fun `parts without a name get the one of the instrument, or a number`() {
        scoreXml.parts shouldBe listOf(Part("1", "Soprano", "voice.soprano"), Part("2", "Organ", ""), Part("3", "Part 3", ""))
    }

    @Test
    fun `changing a document does not change the score`() {
        val document = scoreXml.document()
        document.scoreElement().let { it.removeChild(it.children("Part").first()) }
        scoreXml.scoreElement().children("Part").size shouldBe 3
        ScoreXml.of(document).parts.map { it.id } shouldBe listOf("2", "3")
    }

    @Test
    fun `a file without a score is refused`() {
        shouldThrow<RepetitorException> { scoreXml("<museScore/>") }.message shouldBe "No <Score> element in the .mscx file"
    }
}
