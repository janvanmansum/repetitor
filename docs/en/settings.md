# Settings

`repetitor` keeps its settings in two files. The directory they are in depends on your operating system (see
[Installation](installation.md#first-time)); `repetitor config` shows where it is. The files are:

- `settings.yml`: settings of `repetitor` itself. This file is required and must have every setting; make it with
  `repetitor config --init`. It sets the MuseScore program to use (`musescore`; `auto` finds the newest version), the
  directory with your scores (`scoresDir`), the directory for the MP3s when you do not use `-o` (`outputDir`), and the
  one for the [settings used](#settings-used) (`renderSettingsDir`). `~` is allowed; relative paths in the last two are
  relative to `scoresDir`.

    ```yaml
    # settings.yml
    musescore: auto
    scoresDir: ~/Choir
    outputDir: _mp3         # -> ~/Choir/_mp3
    renderSettingsDir: _rendered  # -> ~/Choir/_rendered
    ```

- `score-defaults.yml`: the defaults for the [**score settings files**](#score-settings-file). It is also created with
  `repetitor config --init`, along with `settings.yml`. Anything not in `score-defaults.yml` is taken from the built-in
  defaults.

Options on the command line override the settings in these files.

## Score settings file

A score can have its own settings file next to it, e.g., `Piece.repetitor.yml` for `Piece.mscz`. Make it with
`repetitor init <piece>`. What is not in it comes from `score-defaults.yml`, and what is not there either has a built-in
value.

The file can have these settings. All of them are optional:

| Setting | What it is for | Explained in |
|---|---|---|
| `part` | the part files: speed, levels, dynamics, piano, beat, ... | [Part files and tutti file](part-and-tutti.md) |
| `tutti` | the same for the tutti file | [Part files and tutti file](part-and-tutti.md) |
| `beat` | how the beats are grouped in each time signature | [Piano and beat track](piano-and-beat.md#beat-track) |
| `sounds` | the sound of each part | [Sound and balance](sound-and-balance.md#sound-per-voice) |
| `scoreSounds` | whether to use the sounds from the score instead of `sounds` | [Sound and balance](sound-and-balance.md#sound-per-voice) |
| `sections` | the sections of the choir and their sizes | [Sound and balance](sound-and-balance.md#sections) |
| `fragments` | separate files for portions of the score | [Fragments](fragments.md) |
| `wholeScore` | whether to export the whole piece, too | [Fragments](fragments.md) |
| `voices` | the parts that get a file of their own | [Voices and file names](voices-and-file-names.md#voices) |
| `labels` | the short names of the parts in the file names | [Voices and file names](voices-and-file-names.md#labels) |
| `skip` | the parts that are silent in every file | [Voices and file names](voices-and-file-names.md#skip) |
| `bitrate` | the bitrate of the MP3s in kbps | [Voices and file names](voices-and-file-names.md#bitrate) |

On/off can be written as `yes`/`no` or `true`/`false`.

## Settings used

After a successful `render`, `repetitor` keeps the settings it rendered with in the `renderSettingsDir` from
`settings.yml`: after all layers and command-line options, with every value filled in and only for the parts of this
piece. The file is named after the piece and the time of the render, such as `Piece-2026-12-16_213005.render.yml`. It
has
the format of `Piece.repetitor.yml`: copy it there, next to the score, to continue from that render.
The file in `renderSettingsDir` itself is **not** read. Comments at the top give the date, the command line (including
what is not a setting, such as `-p`, `--tutti-only` and `--fragment`), the versions, a hash of the score, the output
directory and the files made.

If you render again with the same settings as last time, the new file replaces the previous one. The MP3s are not kept:
every render overwrites them.
With `-n` nothing is written.
