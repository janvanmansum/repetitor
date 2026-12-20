# repetitor

Makes practice files (MP3) for every choir part, straight from a MuseScore 4 score (`.mscz`).
MIDI, Fluidsynth and FFmpeg are no longer needed: only MuseScore Studio 4. See [Installation](installation.md) and
[Usage](usage.md) to get started.

## How it works

A `.mscz` is a zip that contains `audiosettings.json`: MuseScore's mixer. For each practice file, repetitor makes a
temporary copy of the score with an adjusted mixer: your own part loud, the other voices softer and, if you want, panned
left/right. MuseScore then exports all copies to MP3 in one go (`-j job.json`).
The levels are **relative** to the mixer in the score, so balance the voices in MuseScore first.
Solo settings in the score are ignored.

Voices are recognised by their instrument (everything that is a `voice.*` instrument in MuseScore). Other parts
(piano, wood blocks) count as accompaniment.
