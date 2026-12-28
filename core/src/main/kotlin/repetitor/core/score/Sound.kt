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

import repetitor.core.RepetitorException

/**
 * A sound of a SoundFont, as chosen per track in MuseScore's mixer.
 * Bank 0 holds the 128 General MIDI sounds.
 */
data class Sound(val program: Int, val bank: Int = 0) {
    val name: String get() = if (bank == 0) GENERAL_MIDI[program] else "bank $bank, program $program"

    override fun toString() = name

    companion object {
        /** Use the sound chosen in the score instead of the one in the settings. */
        const val FROM_SCORE = "fromScore"

        /** The General MIDI sound names, by program number. */
        val GENERAL_MIDI: List<String> = listOf(
            "Acoustic Grand Piano", "Bright Acoustic Piano", "Electric Grand Piano", "Honky-tonk Piano",
            "Electric Piano 1", "Electric Piano 2", "Harpsichord", "Clavi", "Celesta", "Glockenspiel", "Music Box",
            "Vibraphone", "Marimba", "Xylophone", "Tubular Bells", "Dulcimer", "Drawbar Organ", "Percussive Organ",
            "Rock Organ", "Church Organ", "Reed Organ", "Accordion", "Harmonica", "Tango Accordion",
            "Acoustic Guitar (nylon)", "Acoustic Guitar (steel)", "Electric Guitar (jazz)", "Electric Guitar (clean)",
            "Electric Guitar (muted)", "Overdriven Guitar", "Distortion Guitar", "Guitar harmonics", "Acoustic Bass",
            "Electric Bass (finger)", "Electric Bass (pick)", "Fretless Bass", "Slap Bass 1", "Slap Bass 2",
            "Synth Bass 1", "Synth Bass 2", "Violin", "Viola", "Cello", "Contrabass", "Tremolo Strings",
            "Pizzicato Strings", "Orchestral Harp", "Timpani", "String Ensemble 1", "String Ensemble 2", "SynthStrings 1",
            "SynthStrings 2", "Choir Aahs", "Voice Oohs", "Synth Voice", "Orchestra Hit", "Trumpet", "Trombone", "Tuba",
            "Muted Trumpet", "French Horn", "Brass Section", "SynthBrass 1", "SynthBrass 2", "Soprano Sax", "Alto Sax",
            "Tenor Sax", "Baritone Sax", "Oboe", "English Horn", "Bassoon", "Clarinet", "Piccolo", "Flute", "Recorder",
            "Pan Flute", "Blown Bottle", "Shakuhachi", "Whistle", "Ocarina", "Lead 1 (square)", "Lead 2 (sawtooth)",
            "Lead 3 (calliope)", "Lead 4 (chiff)", "Lead 5 (charang)", "Lead 6 (voice)", "Lead 7 (fifths)",
            "Lead 8 (bass + lead)", "Pad 1 (new age)", "Pad 2 (warm)", "Pad 3 (polysynth)", "Pad 4 (choir)",
            "Pad 5 (bowed)", "Pad 6 (metallic)", "Pad 7 (halo)", "Pad 8 (sweep)", "FX 1 (rain)", "FX 2 (soundtrack)",
            "FX 3 (crystal)", "FX 4 (atmosphere)", "FX 5 (brightness)", "FX 6 (goblins)", "FX 7 (echoes)",
            "FX 8 (sci-fi)", "Sitar", "Banjo", "Shamisen", "Koto", "Kalimba", "Bag pipe", "Fiddle", "Shanai",
            "Tinkle Bell", "Agogo", "Steel Drums", "Woodblock", "Taiko Drum", "Melodic Tom", "Synth Drum",
            "Reverse Cymbal", "Guitar Fret Noise", "Breath Noise", "Seashore", "Bird Tweet", "Telephone Ring",
            "Helicopter", "Applause", "Gunshot",
        )

        /** A General MIDI name (any case) or program number (0-127); see [GENERAL_MIDI]. */
        fun parse(s: String): Sound {
            val text = s.trim()
            text.toIntOrNull()?.let { if (it in 0..127) return Sound(it) }
            val program = GENERAL_MIDI.indexOfFirst { it.equals(text, ignoreCase = true) }
            if (program < 0) {
                val close = suggestions(text)
                throw RepetitorException(
                    """Unknown sound "$s". Use a General MIDI name or a number from 0 to 127 (one less than in a list that starts at 1)""" +
                            (if (close.isNotEmpty()) ", e.g. ${close.take(5).joinToString { """"$it"""" }}" else "") + "."
                )
            }
            return Sound(program)
        }

        /** Names that look like [text]: a few typing errors, or a word of the name. */
        private fun suggestions(text: String): List<String> {
            val t = text.lowercase()
            val typos = GENERAL_MIDI.map { it to distance(t, it.lowercase()) }
                .filter { (_, d) -> d <= maxOf(2, t.length / 4) }.sortedBy { it.second }.map { it.first }
            val words = GENERAL_MIDI.filter { name -> t.split(' ').any { it.length > 2 && name.contains(it, ignoreCase = true) } }
            return (typos + words).distinct()
        }

        /** Levenshtein distance: the number of letters to add, remove or change to turn [a] into [b]. */
        private fun distance(a: String, b: String): Int {
            var previous = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val current = IntArray(b.length + 1)
                current[0] = i
                for (j in 1..b.length) {
                    current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                }
                previous = current
            }
            return previous[b.length]
        }
    }
}
