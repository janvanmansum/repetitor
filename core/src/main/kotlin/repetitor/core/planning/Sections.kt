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

import kotlin.math.log10
import kotlin.math.pow
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.ConfigFiles
import repetitor.core.config.SectionConfig
import repetitor.core.score.Part
import repetitor.core.score.Score

/**
 * A section as found in a score: its voices, and the gain each of them gets so that the sections relate as their
 * sizes and a split section is as loud as an unsplit one.
 */
data class Section(val name: String, val size: Double, val voices: List<Part>, val gainDb: Double)

/** Finds the sections of a score, and the gains that make them as loud as their sizes ask for. */
internal class Sections(config: Config, private val settings: PartSettings) {
    private val configured = config.sections.orEmpty()

    /**
     * The sections of [score] that have voices in it. Fails when a voice is in no section or in two, or a section
     * has no valid size.
     *
     * A section of size n with k voices gets 10*log10(n/k) dB per voice (voices add up as independent sources),
     * relative to the average size of these sections; with equal sizes that is -3 dB for each of 2 voices.
     */
    fun of(score: Score): List<Section> {
        val voices = settings.voices(score)
        val where = "'sections' in ${ConfigFiles.scoreConfigPath(score.path).fileName} or ${ConfigFiles.defaultsPath()}"
        checkSizes(where)
        checkVoices(voices, where)

        val found = configured.mapNotNull { (name, section) ->
            voices.filter { it.name in section.voices }.takeIf { it.isNotEmpty() }?.let { Triple(name, section.size!!, it) }
        }
        val average = found.map { it.second }.average()
        return found.map { (name, size, parts) ->
            Section(name, size, parts, 10 * log10(size / average) - 10 * log10(parts.size.toDouble()))
        }
    }

    /** @param where the setting that has to be fixed, for the errors */
    private fun checkSizes(where: String) = configured.forEach { (name, section) ->
        val size = section.size ?: throw RepetitorException("Section '$name' has no size; set it in $where")
        if (!(size > 0)) throw RepetitorException("Section '$name' has size $size; it must be more than 0")
    }

    /** An error when one of [voices] is in no section, or a name is in several. */
    private fun checkVoices(voices: List<Part>, where: String) {
        val inSections = configured.flatMap { (name, s) -> s.voices.map { it to name } }.groupBy({ it.first }, { it.second })
        inSections.filterValues { it.size > 1 }.entries.firstOrNull()?.let { (voice, names) ->
            throw RepetitorException("'$voice' is in several sections (${names.joinToString()}); fix $where")
        }
        val missing = voices.filter { it.name !in inSections }
        if (missing.isNotEmpty()) {
            throw RepetitorException(
                "Not in a section: ${missing.joinToString { it.name }}. Add to $where (see 'repetitor init')."
            )
        }
    }

    /**
     * The gain of each voice from its section (see [of]). Voices together in one of [files] have their gains
     * added up and shared out among those that sound, so that they are as loud as all of them.
     */
    fun voiceGains(score: Score, files: List<PartFile>): Map<Part, Double> {
        val gains = of(score).flatMap { s -> s.voices.map { it to s.gainDb } }.toMap()
        val together = files.filter { it.voices.size > 1 }.flatMap { file ->
            val total = file.voices.sumOf { 10.0.pow(gains.getValue(it) / 10) }
            file.sounding.map { it to 10 * log10(total / file.sounding.size) }
        }
        return gains + together
    }

    /**
     * For `repetitor init`: the configured sections that have voices in [score], with only those voices, plus a
     * section of its own for each voice that is in none; and whether every voice was in a section already.
     */
    fun forInit(score: Score): Pair<Map<String, SectionConfig>, Boolean> {
        val voices = settings.voices(score).map { it.name }
        val withVoices = configured
            .mapValues { (_, s) -> s.copy(voices = s.voices.filter { it in voices }) }
            .filterValues { it.voices.isNotEmpty() }
        val missing = voices.filter { v -> withVoices.values.none { v in it.voices } }
        val own = missing.associate { v -> v.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-') to SectionConfig(1.0, listOf(v)) }
        return (withVoices + own) to missing.isEmpty()
    }
}
