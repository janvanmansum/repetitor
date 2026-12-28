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

/** The dynamic levels MuseScore 4 plays, softest first. MuseScore ignores the velocity stored in a marking. */
enum class Level(val mark: String) {
    PPPPPP("pppppp"), PPPPP("ppppp"), PPPP("pppp"), PPP("ppp"), PP("pp"), P("p"), MP("mp"),
    MF("mf"), F("f"), FF("ff"), FFF("fff"), FFFF("ffff"), FFFFF("fffff"), FFFFFF("ffffff");

    override fun toString() = mark

    fun plus(levels: Int): Level = entries[(ordinal + levels).coerceIn(0, entries.size - 1)]

    companion object {
        /** The level MuseScore plays before the first marking: measured, it sounds like mp (MuseScore 4.7, MuseScore Basic). */
        val DEFAULT = MP

        fun of(mark: String): Level? = entries.firstOrNull { it.mark == mark.trim() }

        /** The level a marking leaves behind: "p" -> p, "fp" -> p; null for accents like "sfz" that change no level. */
        fun after(subtype: String): Level? = of(subtype) ?: when (subtype.trim()) {
            "fp", "sfp" -> P
            "sfpp" -> PP
            "pf" -> F
            else -> null
        }
    }
}
