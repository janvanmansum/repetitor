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

/** An exact fraction of a whole note: a position or a duration in the score. */
@ConsistentCopyVisibility // copy() is private too: only of() reduces a fraction
data class Frac private constructor(val num: Long, val den: Long) : Comparable<Frac> {
    operator fun plus(o: Frac) = of(num * o.den + o.num * den, den * o.den)
    operator fun minus(o: Frac) = of(num * o.den - o.num * den, den * o.den)
    operator fun times(o: Frac) = of(num * o.num, den * o.den)
    operator fun unaryMinus() = of(-num, den)
    override fun compareTo(other: Frac) = (num * other.den).compareTo(other.num * den)
    override fun toString() = "$num/$den"

    companion object {
        val ZERO = of(0, 1)

        fun of(num: Long, den: Long): Frac {
            require(den != 0L)
            val g = gcd(Math.abs(num), Math.abs(den)).coerceAtLeast(1)
            val sign = if (den < 0) -1 else 1
            return Frac(sign * num / g, sign * den / g)
        }

        fun parse(s: String?): Frac? {
            val parts = s?.trim()?.split('/') ?: return null
            val n = parts.getOrNull(0)?.trim()?.toLongOrNull() ?: return null
            val d = if (parts.size > 1) parts[1].trim().toLongOrNull() ?: return null else 1L
            return if (d == 0L) null else of(n, d)
        }

        private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    }
}
