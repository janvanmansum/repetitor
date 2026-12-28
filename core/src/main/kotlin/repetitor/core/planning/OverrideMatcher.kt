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
import repetitor.core.config.Config
import repetitor.core.config.FragmentConfig
import repetitor.core.config.FragmentOverride
import repetitor.core.edit.Fragment
import repetitor.core.edit.PlayAlongPianoTrack
import repetitor.core.score.Part
import repetitor.core.score.Role
import repetitor.core.score.Score

/** Finds the parts of [score] that the overrides of [fragment] are for. */
internal class OverrideMatcher(config: Config, private val settings: PartSettings, private val score: Score, private val fragment: FragmentConfig) {
    private val voices = settings.voices(score)
    private val parts = score.parts.filter { !it.isGeneratedBeat && PlayAlongPianoTrack.voiceOf(it) == null }
    private val sections = config.sections.orEmpty().mapValues { (_, s) -> voices.filter { it.name in s.voices } }.filterValues { it.isNotEmpty() }

    /**
     * The overrides by the id of the part they are for. A name in [FragmentOverride.voices] is the label
     * of a voice, the name of a part, or else the name of a section. A play-along piano has the override of its voice.
     * Voices in a [FragmentOverride.togetherAs] whose notes are not used are skipped.
     */
    fun overrides(): Map<String, FragmentOverride> {
        if (fragment.overrides.isNullOrEmpty()) return emptyMap()
        val ofNamed = overridesOfNamedParts()
        if (voices.isNotEmpty() && voices.all { ofNamed[it.id]?.skip == true }) fail("every voice is skipped")
        return ofNamed + overridesOfOtherParts(ofNamed)
    }

    /** The overrides of the parts that are named in them. */
    private fun overridesOfNamedParts(): Map<String, FragmentOverride> {
        val result = mutableMapOf<String, FragmentOverride>()
        for (override in fragment.overrides.orEmpty()) {
            val found = override.voices.flatMap(::find).distinct()
            val sounding = sounding(override, found)
            for (part in found) {
                val own = if (part in sounding) override else override.copy(skip = true)
                if (result.put(part.id, own) != null) fail("${part.name} is in more than one of them")
            }
        }
        return result
    }

    /** The parts whose notes are used, of the parts [found] for [override]: all, unless [FragmentOverride.togetherAs] says otherwise. */
    private fun sounding(override: FragmentOverride, found: List<Part>): List<Part> {
        val together = override.togetherAs ?: return found
        val sounding = together.notesFrom?.flatMap(::find) ?: found
        found.firstOrNull { it !in voices }?.let { fail("togetherAs ${together.label}: ${it.name} is not a voice") }
        (sounding - found.toSet()).firstOrNull()?.let {
            fail("togetherAs ${together.label}: notesFrom has ${it.name}, which is not in its voices (${override.voices.joinToString()})")
        }
        return sounding
    }

    /** The overrides that follow from those [ofNamed] parts, and from the role of a part. */
    private fun overridesOfOtherParts(ofNamed: Map<String, FragmentOverride>): Map<String, FragmentOverride> {
        val result = mutableMapOf<String, FragmentOverride>()
        for (part in score.parts) when (settings.role(part)) {
            Role.PIANO -> voices.firstOrNull { it.name == PlayAlongPianoTrack.voiceOf(part) }?.let { ofNamed[it.id] }?.let { result[part.id] = it }
            // Does not sound in any file, so the fragment need not be long enough for it.
            Role.SKIPPED -> result[part.id] = FragmentOverride(skip = true)
            else -> Unit
        }
        return result
    }

    private fun find(wanted: String): List<Part> =
        parts.filter { it.name.equals(wanted, true) || it in voices && settings.label(it).equals(wanted, true) }
            .ifEmpty { sections.filterKeys { it.equals(wanted, true) }.values.flatten() }
            .ifEmpty {
                val known = voices.map(settings::label) + (parts - voices.toSet()).map { it.name } + sections.keys
                fail("unknown voice: $wanted. Known: ${known.joinToString()}")
            }

    private fun fail(why: String): Nothing = throw FragmentException("Fragment '${fragment.name}': overrides: $why")
}
