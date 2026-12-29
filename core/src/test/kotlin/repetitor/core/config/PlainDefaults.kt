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

/**
 * The defaults for tests of what the settings do: nothing is added to the score, the dynamics are as written, and the levels
 * are fixed. So these tests stay the same when the built-in defaults change.
 */
internal val PLAIN_DEFAULTS: Config = ConfigFiles.DEFAULTS.overriddenBy(
    Config(
        labels = mapOf("Soprano" to "S1"),
        part = PartFileConfig(
            fillIncompleteMeasures = "auto",
            mix = MixConfig(focusDb = 0.0, otherVoicesDb = -16.0, accompanimentDb = -3.0, pan = 0.0, beatDb = -3.0, pianoDb = -6.0),
            dynamics = DynamicsConfig(
                range = "written",
                others = "written",
                highNotes = HighNotesConfig(from = HighNotesConfig.NONE),
                piano = "written"
            ),
            piano = false,
            beat = false,
        ),
        tutti = TuttiFileConfig(
            fillIncompleteMeasures = "auto",
            mix = TuttiMixConfig(accompanimentDb = 0.0, beatDb = -3.0),
            dynamics = TuttiDynamicsConfig(range = "written"),
            beat = false,
        ),
    )
)
