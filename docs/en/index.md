# repetitor

`repetitor` makes practice files for choir singers. You give it a score from
[MuseScore Studio 4]({{ musescore_url }}){:target=_blank}, and get an MP3 for every voice in which that voice clearly stands out
and the other voices sound more softly. This way you learn your own part while hearing how it fits into the whole.
`repetitor` also makes a tutti file, with all voices in balance.

To help you practice, `repetitor` can also:

- make files at a lower (or higher) speed, at the same pitch;
- make separate files of hard passages, or of the songs in a medley;
- add a ticking beat, and extra measures at the start to help you come in;
- have a piano double your own voice;
- adjust the balance, the sound and the dynamics of the voices.

The score itself is not changed. You write down the settings once, for all pieces or per piece. When the score changes,
a single command makes all the files again.

`repetitor` is a command-line program for Linux, Windows and macOS. MuseScore produces the sound, so it has to be
installed. Start with [Installation](installation.md) and the [Tutorial](tutorial.md); [Usage](usage.md) lists the commands.

## How it works

A `.mscz` is a zip that contains `audiosettings.json`: MuseScore's mixer. For each practice file, `repetitor` makes a
temporary copy of the score with an adjusted mixer: your own part loud, the other voices softer and, if you want, panned
left/right. MuseScore then exports all copies to MP3 in one go (`-j job.json`).
The levels are **relative** to the mixer in the score, so balance the voices in MuseScore first.
Solo settings in the score are ignored.

Voices are recognized by their instrument (everything that is a `voice.*` instrument in MuseScore). Other parts (piano,
wood blocks) count as accompaniment.

!!! note "About this documentation"
    This documentation was largely generated with AI. If something is wrong or unclear, please report it
    on [GitHub]({{ issues_url }}){:target=_blank}.
