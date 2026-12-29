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

import repetitor.core.FragmentException
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.FragmentConfig
import repetitor.core.score.Part
import repetitor.core.score.Score

/**
 * A part file to make: for one voice, or for voices that sing together in a fragment.
 *
 * @param voices the voices it is for
 * @param sounding those of [voices] whose notes sound in it
 */
internal class PartFile(val label: String, val voices: List<Part>, val sounding: List<Part>)

/** Finds the part files of a score, and the ones that are asked for by name. */
internal class PartFiles(private val config: Config, private val settings: PartSettings) {
    /** The part files of [score], or of a [fragment] of it, in the order of the score. */
    fun of(score: Score, fragment: FragmentConfig?): List<PartFile> {
        val overrides = fragment?.let { OverrideMatcher(config, settings, score, it).overrides() }.orEmpty()
        fun sounds(voice: Part) = overrides[voice.id]?.skip != true
        val files = settings.voices(score).groupBy { overrides[it.id]?.togetherAs ?: it.id }.values.mapNotNull { voices ->
            val together = overrides[voices.first().id]?.togetherAs
            val sounding = voices.filter(::sounds)
            if (sounding.isEmpty()) null else PartFile(together?.label ?: settings.labelOrName(voices.first()), voices, sounding)
        }
        for (together in fragment?.overrides.orEmpty().mapNotNull { it.togetherAs }) {
            if (files.count { it.label.equals(together.label, true) } > 1) {
                throw FragmentException("Fragment '${fragment?.name}': several files would get the label ${together.label}; change it in 'togetherAs'")
            }
        }
        return files
    }

    /** Those of [files] with one of these [names]: the label of the file, or the label or name of a voice it is for. */
    fun find(files: List<PartFile>, names: Collection<String>): List<PartFile> =
        files.filter { f -> names.any { wanted -> f.label.equals(wanted, true) || f.voices.any { settings.isCalled(it, wanted) } } }

    /** An error when one of [names] is not a voice of [score] and not a label for voices together in one of [fragments]. */
    fun checkNames(score: Score, names: Collection<String>, fragments: List<FragmentConfig>, where: String = "", alsoKnown: String = "") {
        val voices = settings.voices(score)
        val together = fragments.flatMap { it.overrides.orEmpty() }.mapNotNull { it.togetherAs?.label }
        val unknown = names.filter { wanted -> voices.none { settings.isCalled(it, wanted) } && together.none { it.equals(wanted, true) } }
        if (unknown.isNotEmpty()) {
            val known = (voices.map(settings::labelOrName) + together).distinct()
            val message = "${where}Unknown voice(s): ${unknown.joinToString()}. Known: ${known.joinToString()}$alsoKnown"
            throw if (where.isEmpty()) RepetitorException(message) else FragmentException(message) // without where: from the command line
        }
    }
}
