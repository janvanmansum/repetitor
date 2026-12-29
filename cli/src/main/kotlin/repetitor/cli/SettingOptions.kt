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

import com.github.ajalt.clikt.core.ParameterHolder
import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.switch
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.double
import com.github.ajalt.clikt.parameters.types.int
import repetitor.core.RepetitorException
import repetitor.core.config.Config
import repetitor.core.config.DynamicsConfig
import repetitor.core.config.HighNotesConfig
import repetitor.core.config.Instruments
import repetitor.core.config.MixConfig
import repetitor.core.config.PartFileConfig
import repetitor.core.config.SoundConfig
import repetitor.core.config.Speed
import repetitor.core.config.TuttiFileConfig
import repetitor.core.musescore.SoundFonts

/** The options of [RenderCommand] that go before the settings of a score. */
class SettingOptions : OptionGroup() {
    private val speeds by speedOption("--speed", "Speed of all files, e.g. 75% or 0.75; repeat for several speeds")
    private val partSpeeds by speedOption("--part-speed", "Speed of the part files, instead of --speed; can be repeated")
    private val tuttiSpeeds by speedOption("--tutti-speed", "Speed of the tutti file, instead of --speed; can be repeated")
    private val partLeadIn by option("--part-lead-in-measures", help = "Measures added before the score in the part files").int()
    private val partLeadOut by option("--part-lead-out-measures", help = "Measures added after the score in the part files").int()
    private val tuttiLeadIn by option("--tutti-lead-in-measures", help = "Measures added before the score in the tutti file").int()
    private val tuttiLeadOut by option("--tutti-lead-out-measures", help = "Measures added after the score in the tutti file").int()
    private val partFill by option(
        "--part-fill-incomplete-measures", help = "Fill up a pickup and a short last measure in the part files: " +
                "only where measures are added (auto), or always"
    ).choice("auto", "always")
    private val tuttiFill by option(
        "--tutti-fill-incomplete-measures", help = "Fill up a pickup and a short last measure in the tutti file: " +
                "only where measures are added (auto), or always"
    ).choice("auto", "always")
    private val pan by option("--pan", help = "0..1: put the voice left and the other voices right").double()
    private val focusDb by option("--focus-db", help = "Gain of the practiced voice in dB").double()
    private val othersDb by option("--others-db", help = "Gain of the other voices in dB").double()
    private val accompanimentDb by option("--accompaniment-db", help = "Gain of piano, wood blocks etc. in dB").double()
    private val beat by option(help = "Add a beat track (wood blocks on every beat) to the part files, or not").switch(
        "--beat" to true,
        "--no-beat" to false
    )
    private val beatDb by option("--beat-db", help = "Gain of the beat track in dB").double()
    private val piano by option(help = "Add a piano that plays along with the practiced voice, or not").switch(
        "--piano" to true,
        "--no-piano" to false
    )
    private val pianoDb by option("--piano-db", help = "Gain of the play-along piano in dB").double()
    private val dynamicsRange by option("--dynamics-range", help = "Part files: move softer and louder dynamics to these levels, e.g. p-f")
    private val others by option(
        "--others", help = "Dynamics of the other voices in the file of a voice: as written, " +
                "following that voice, or capped at its level"
    ).choice("written", "follow", "cap")
    private val capLevels by option("--cap-levels", help = "With --others cap: how many levels the others may be louder").int()
    private val highNotesFrom by option(
        "--high-notes-from", help = "Part files: the other voices softer in measures where they sing this note or higher, " +
                "e.g. B4, and at least as loud as the voice; none: off"
    )
    private val highNotesLowerBy by option("--high-notes-lower-by", help = "With --high-notes-from: how many levels softer").int()
    private val highNotesNotBelow by option("--high-notes-not-below", help = "With --high-notes-from: not softer than this level, e.g. mp")
    private val pianoDynamics by option(help = "Play-along piano always mf, or with the dynamics of the voice")
        .switch("--piano-steady" to "steady", "--piano-written" to "written")
    private val scoreSounds by option("--score-sounds", help = "Use the sounds chosen in the score; ignore 'instruments' in the settings").flag()
    private val soundFont by option(
        "--sound-font", help = """SoundFont of all files: "${SoundFonts.BASIC}", or the file name without .sf2 or .sf3 """ +
                "of one in MuseScore's SoundFonts directory"
    )
    private val bitrate by option("-b", "--bitrate", help = "MP3 bitrate in kbps").int()

    /** The settings given on the command line; what is not given is null. */
    fun toConfig(): Config = Config(
        bitrate = bitrate,
        sound = SoundConfig(font = soundFont, instruments = if (scoreSounds) Instruments.FROM_SCORE else null),
        part = PartFileConfig(
            speeds = partSpeeds.ifEmpty { speeds }.ifEmpty { null },
            leadInMeasures = partLeadIn,
            leadOutMeasures = partLeadOut,
            fillIncompleteMeasures = partFill,
            mix = MixConfig(
                focusDb = focusDb,
                otherVoicesDb = othersDb,
                accompanimentDb = accompanimentDb,
                pan = pan,
                beatDb = beatDb,
                pianoDb = pianoDb
            ),
            dynamics = DynamicsConfig(
                range = dynamicsRange,
                others = others,
                capLevels = capLevels,
                highNotes = HighNotesConfig(highNotesFrom, highNotesLowerBy, highNotesNotBelow).takeIf { it != HighNotesConfig() },
                piano = pianoDynamics
            ),
            piano = piano,
            beat = beat,
        ),
        tutti = TuttiFileConfig(
            speeds = tuttiSpeeds.ifEmpty { speeds }.ifEmpty { null },
            leadInMeasures = tuttiLeadIn,
            leadOutMeasures = tuttiLeadOut,
            fillIncompleteMeasures = tuttiFill,
        ),
    )
}

/** An option for a speed that can be given more than once. */
private fun ParameterHolder.speedOption(name: String, help: String) = option(name, help = help, metavar = "SPEED").convert {
    try {
        Speed.parse(it)
    } catch (e: RepetitorException) {
        fail(e.message!!)
    }
}.multiple()
