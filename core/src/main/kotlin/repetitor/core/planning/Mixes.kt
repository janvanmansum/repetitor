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
import repetitor.core.config.Config
import repetitor.core.edit.PlayAlongPianoTrack
import repetitor.core.score.Mix
import repetitor.core.score.Part
import repetitor.core.score.Role
import repetitor.core.score.Score
import repetitor.core.score.TrackSetting

/** Makes the mix of each kind of file: how loud every part is in it. */
internal class Mixes(private val config: Config, private val settings: PartSettings) {
    private val levels = config.levels
    private val tuttiLevels = config.tuttiLevels

    /**
     * The mix of a part file.
     *
     * @param focus the voices the file is for; several are together as loud as one
     * @param sectionDb the gain of each voice; see [Sections.voiceGains]
     */
    fun ofPartFile(score: Score, focus: List<Part>, sectionDb: Map<Part, Double>): Mix {
        val shareDb = 10 * log10(focus.size.toDouble())
        val pan = levels.pan.takeIf { it != 0.0 }
        return mix(score, { part ->
            if (part in focus) TrackSetting(levels.focusDb - shareDb, pan?.let { -it })
            else TrackSetting(levels.otherVoicesDb + sectionDb.getValue(part), pan)
        }, TrackSetting(levels.accompanimentDb), beatSetting(config.beatInParts, levels.beatDb), { piano ->
            if (focus.any { it.name == PlayAlongPianoTrack.voiceOf(piano) }) TrackSetting(levels.pianoDb - shareDb, pan?.let { -it })
            else TrackSetting(mute = true)
        })
    }

    /** The mix of the tutti file; [sectionDb] is the gain of each voice. */
    fun ofTutti(score: Score, sectionDb: Map<Part, Double>): Mix =
        mix(
            score, { TrackSetting(sectionDb.getValue(it)) }, TrackSetting(tuttiLevels.accompanimentDb),
            beatSetting(config.beatInTutti, tuttiLevels.beatDb)
        )

    /** The beat track is in the score when the part files or the tutti file have it; muted in the others. */
    private fun beatSetting(on: Boolean, gainDb: Double) = if (on) TrackSetting(gainDb) else TrackSetting(mute = true)

    /**
     * @param beat the setting of the beat track
     * @param piano the setting of a play-along piano part; muted unless given
     */
    private fun mix(
        score: Score,
        voiceSetting: (Part) -> TrackSetting,
        accompaniment: TrackSetting,
        beat: TrackSetting,
        piano: (Part) -> TrackSetting = { TrackSetting(mute = true) },
    ): Mix =
        score.parts.associate { part ->
            part.id to when (settings.role(part)) {
                Role.SKIPPED -> TrackSetting(mute = true)
                Role.VOICE -> voiceSetting(part).copy(sound = settings.sound(part))
                Role.ACCOMPANIMENT -> accompaniment.copy(sound = settings.sound(part))
                Role.BEAT -> beat
                Role.PIANO -> piano(part)
            }
        }
}
