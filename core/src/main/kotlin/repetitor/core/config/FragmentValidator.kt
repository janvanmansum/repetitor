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

import java.math.BigDecimal
import repetitor.core.FragmentException

/** Checks the settings of a [fragment], as far as that is possible without the score. A mistake is a [FragmentException]. */
internal class FragmentValidator private constructor(private val fragment: FragmentConfig) {

    private fun validate() {
        checkBeats(fragment.startMeasure, fragment.startBeat, fragment.endMeasure, fragment.endBeforeBeat)
        if (fragment.onlyFor?.isEmpty() == true) fail("onlyFor is empty; leave it out to make all files")
        checkHeldNotes(fragment)
        checkOverrides(fragment.overrides.orEmpty())
    }

    /** @param where what the measures and beats are of, for the errors; empty for the fragment itself */
    private fun checkBeats(startMeasure: Int?, startBeat: BigDecimal?, endMeasure: Int?, endBeforeBeat: BigDecimal?, where: String = "") {
        if (startBeat != null && startMeasure == null) fail("${where}startBeat needs startMeasure")
        if (endBeforeBeat != null && endMeasure == null) fail("${where}endBeforeBeat needs endMeasure")
        if (listOfNotNull(startBeat, endBeforeBeat).any { it < BigDecimal.ONE }) fail("${where}beats are counted from 1")
    }

    /** Reading the setting fails when it has another value than those of [HeldNotes]. */
    private fun checkHeldNotes(fragment: FragmentConfig) {
        fragment.heldNotes
    }

    private fun checkOverrides(overrides: List<FragmentOverride>) {
        val togetherLabels = mutableSetOf<String>()
        for ((i, override) in overrides.withIndex()) {
            if (override.voices.isEmpty()) fail("override ${i + 1} has no voices")
            val where = "override for ${override.voices.joinToString()}: "
            checkBeats(override.startMeasure, override.startBeat, override.endMeasure, override.endBeforeBeat, where)
            checkHeldNotes(fragment.forVoices(override))
            val together = override.togetherAs ?: continue
            if (override.skip == true) fail("${where}use either skip or togetherAs, not both")
            checkTogether(together, where)
            if (!togetherLabels.add(together.label.lowercase())) fail("several overrides have togetherAs with the label ${together.label}")
        }
    }

    private fun checkTogether(together: TogetherConfig, where: String) {
        if (together.label.isBlank()) fail("${where}togetherAs has no label")
        if (together.label.equals(TuttiFileConfig.LABEL, true)) fail("${where}${together.label} is the label of the tutti file")
        if (together.notesFrom?.isEmpty() == true) fail("${where}notesFrom is empty; leave it out to hear all the voices")
    }

    private fun fail(why: String): Nothing = throw FragmentException("Fragment '${fragment.name}': $why")

    companion object {
        /** Checks each of the [fragments], and that their files get different names. */
        fun validate(fragments: List<FragmentConfig>) {
            val names = mutableMapOf<String, String>()
            for ((i, fragment) in fragments.withIndex()) {
                if (fragment.fileName.isEmpty()) throw FragmentException("Fragment ${i + 1} in 'fragments:' has no name")
                val validator = FragmentValidator(fragment)
                names.put(fragment.fileName.lowercase(), fragment.name!!)?.let {
                    validator.fail("its files would have the same names as those of fragment '$it'")
                }
                validator.validate()
            }
        }
    }
}
