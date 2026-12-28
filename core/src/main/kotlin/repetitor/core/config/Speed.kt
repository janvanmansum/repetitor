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

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonValue
import com.fasterxml.jackson.databind.JsonNode
import java.math.BigDecimal
import java.math.RoundingMode
import repetitor.core.RepetitorException

/** The speed of a file as a percentage of the tempo in the score; make one with [parse]. Written as "75%". */
class Speed private constructor(private val percent: BigDecimal) {
    val isNormal: Boolean get() = this == NORMAL

    /** 0.75 for 75%. */
    val factor: Double get() = percent.movePointLeft(2).toDouble()

    /** What goes in the file name after the label: "_75pc", or nothing for 100%. */
    val suffix: String get() = if (isNormal) "" else "_${percent.toPlainString()}pc"

    @JsonValue
    override fun toString(): String = "${percent.toPlainString()}%"

    override fun equals(other: Any?): Boolean = other is Speed && percent == other.percent
    override fun hashCode(): Int = percent.hashCode()

    companion object {
        private val HUNDRED = BigDecimal(100)
        private val MIN = BigDecimal(10)
        private val MAX = BigDecimal(400)

        val NORMAL: Speed = parse("100%")

        /** Reads a percentage ("75%") or a fraction ("0.75"), from 10% to 400%. */
        fun parse(text: String): Speed {
            val trimmed = text.trim()
            val number = trimmed.removeSuffix("%").trim().toBigDecimalOrNull()
                ?: throw RepetitorException("""Speed "$text" must be a percentage like 75% or a fraction like 0.75""")
            val percent = if (trimmed.endsWith("%")) number else number * HUNDRED
            if (percent < MIN || percent > MAX) {
                val hint = if (!trimmed.endsWith("%") && number >= MIN && number <= MAX) "; did you mean $trimmed%?" else ""
                throw RepetitorException("""Speed "$text" must be from $MIN% to $MAX%$hint""")
            }
            // Without trailing zeros, so that 75%, 75.0% and 0.75 are equal.
            return Speed(percent.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros())
        }

        /** From a settings file, where 75% is a text and 0.75 a number. */
        @JvmStatic
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        fun fromJson(value: JsonNode): Speed = parse(value.asText())
    }
}
