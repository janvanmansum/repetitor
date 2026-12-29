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
package repetitor.cli

import repetitor.core.config.Config
import repetitor.core.config.Lead
import repetitor.core.config.sizeText
import repetitor.core.config.FillMeasures
import repetitor.core.planning.PracticeFilePlanner
import repetitor.core.planning.Section
import repetitor.core.score.Part
import repetitor.core.score.Score

/** "sopranos 12 (Soprano -0.6 dB, Mezzo-soprano -0.6 dB), altos 8 (Alto -2.0 dB)". */
internal fun describeSections(sections: List<Section>): String = sections.joinToString { s ->
    "%s %s (%s)".format(s.name, sizeText(s.size), s.voices.joinToString { "%s %+.1f dB".format(it.name, s.gainDb) })
}

/** "Soprano: measures 3-5 (p against Bass f); Alto: ..." for the voices that may be drowned out. */
internal fun describeConflicts(planner: PracticeFilePlanner, score: Score, voices: List<Part>): String =
    voices.flatMap { planner.conflicts(score, it) }.joinToString("\n                ")

/** "the part files", "the tutti file" or "the part files and the tutti file". */
internal fun beatFiles(config: Config): String =
    listOfNotNull("the part files".takeIf { config.beatInParts }, "the tutti file".takeIf { config.beatInTutti }).joinToString(" and ")

internal fun describeBeat(config: Config): String = listOfNotNull(
    "part files %+.1f dB".format(config.levels.beatDb).takeIf { config.beatInParts },
    "tutti file %+.1f dB".format(config.tuttiLevels.beatDb).takeIf { config.beatInTutti },
).joinToString(", ")

/** "2 before, 1 after the score" or "none added", and whether incomplete measures are always filled up. */
internal fun describeLead(lead: Lead): String =
    (if (lead.leadIn == 0 && lead.leadOut == 0) "none added" else "${lead.leadIn} before, ${lead.leadOut} after the score") +
            (if (lead.fill == FillMeasures.ALWAYS) ", incomplete ones filled up" else "")
