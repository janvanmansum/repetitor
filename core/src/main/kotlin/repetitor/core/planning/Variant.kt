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
package repetitor.core.planning

import repetitor.core.config.Speed
import repetitor.core.score.Mix
import repetitor.core.score.Part
import repetitor.core.score.Score

/**
 * One practice file to make: [label] ends up in the file name, e.g. "Stuk-S1.mp3".
 *
 * @param score the score to use for this file when it differs from the others (e.g. changed dynamics); null for the common one
 * @param voices the voices the file is for: one, or those heard as one in a fragment; empty for the tutti file
 * @param speed the speed of the file; [score] already has it, and the measures before and after it
 */
data class Variant(
    val label: String,
    val description: String,
    val mix: Mix,
    val score: Score? = null,
    val voices: List<Part> = emptyList(),
    val speed: Speed = Speed.NORMAL,
    /** The name of the fragment the file is of, as used in the file name; null for the whole score. */
    val fragment: String? = null,
    /** What does not sound in the fragment as it does in the whole score. */
    val warnings: List<String> = emptyList(),
) {
    /** What comes after the name of the score in the file name: "S1", "S1_75pc" at another speed, "Name-S1" for a fragment. */
    val fileLabel: String get() = listOfNotNull(fragment, label).joinToString("-") + speed.suffix
}

