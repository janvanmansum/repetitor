# Settings

There are two files in `~/.config/repetitor/`:

- `settings.yml`: settings of `repetitor` itself. This file is required, with every setting in it: make it with
  `repetitor config --init`. It says where MuseScore is (`musescore`; `auto` finds the newest version), and sets the
  directory with the scores (`scoresDir`; `--init` fills in the folder where MuseScore saves scores by default) and the
  directory for the MP3s (`outputDir`). Without `-o`, `render` writes the files to `outputDir`; a relative path there is
  taken relative to `scoresDir`. `~` is allowed.
  Every file name starts with the name of the score, so one directory for all pieces works fine.
  `render --all` renders all `.mscz` files directly in `scoresDir` (no subfolders) to `outputDir`, or to the directory
  given with `-o`; the other options, such as `--tutti-only` or `-n`, apply to every piece. With `--tutti-only`, pieces
  with one voice are skipped: they have no tutti file. If a piece fails, `repetitor` continues with the rest and reports
  at the end which pieces failed.
  `renderSettingsDir` is the folder where `render` keeps the settings it used (see [Settings used](#settings-used)); a
  relative path is taken relative to `scoresDir`.
- `score-defaults.yml`: the defaults for every score (mix, dynamics, sounds, sections, ...). It used to be called
  `config.yml`; as long as `score-defaults.yml` does not exist, `config.yml` is still read.

```yaml
# settings.yml
musescore: auto
scoresDir: ~/Choir
outputDir: _mp3         # -> ~/Choir/_mp3
renderSettingsDir: _rendered  # -> ~/Choir/_rendered
```

The settings for a score are layered: built-in defaults < `score-defaults.yml` <
`Piece.repetitor.yml` next to the score < options on the command line.

## Part files and tutti file

For every voice, `render` makes a **part file** (`Piece-S1.mp3`: that voice louder than the others), and also a
**tutti file** with all voices (`Piece-TUTTI.mp3`). What applies only to the part files goes under `part:`, what applies
only to the tutti file under `tutti:`. At the top level is what applies to all files: `voices`, `labels`, `sections`,
`sounds`, `skip`, `beat: groups`, `bitrate`, `wholeScore` and `fragments`. On/off can be written as `yes`/`no` or
`true`/`false`.

```yaml
part:
  speeds: [100%]          # see "Tempo"
  leadInMeasures: 0       # see "Extra measures before and after the piece"
  leadOutMeasures: 0
  fillIncompleteMeasures: auto  # auto | always
  soundProfile: score     # see "Sound profile"
  mix:
    focusDb: 0.0          # your own voice
    otherVoicesDb: -16.0  # the other voices
    accompanimentDb: -3.0 # the accompaniment in the score (piano, wood blocks, ...)
    pan: 0.0              # 0..1: your own voice left, the others right
    beatDb: -3.0          # the beat track
    pianoDb: -6.0         # the doubling piano
  dynamics:
    range: written        # or for example p-f
    others: written       # written | follow | cap
    capLevels: 0
    piano: written        # written | steady
  piano: no               # doubling piano
  beat: no                # beat track
tutti:
  speeds: [100%]
  leadInMeasures: 0
  leadOutMeasures: 0
  fillIncompleteMeasures: auto
  soundProfile: score
  mix:
    accompanimentDb: 0.0  # the accompaniment; by default as in the score
    beatDb: -3.0
  dynamics:
    range: written
  beat: no
beat:
  groups: {}              # grouping per time signature, see "Beat track"
```

In the tutti file the voices are as in the mixer of the score, corrected only for the sections; there is no doubling
piano. The `render` options for levels, dynamics, piano and beat (`--focus-db`, `--accompaniment-db`,
`--dynamics-range`, `--piano`, `--beat`, ...) apply to the part files; the tutti file is set up under `tutti:`. Only
`--speed` and `--sound-profile` apply to both. A file in the old format (`mix:`, `dynamics:`, `piano:` or
`soundProfile:` at the top level, or `beat: enabled:`) gives an error; `repetitor config --init` and `repetitor init`
write the new format.

## Settings used

After a successful `render`, `repetitor` keeps the settings it rendered with in the `renderSettingsDir` from
`settings.yml`: after all layers and command-line options, with every value filled in and only for the parts of this
piece. The file is named after the piece and the time of the render, such as `Piece-2026-12-16_213005.render.yml`. It has
the format of `Piece.repetitor.yml`: copy it there, next to the score, to continue from that render.
The file in `renderSettingsDir` itself is **not** read. Comments at the top give the date, the command line (including
what is not a setting, such as `-p`, `--tutti-only` and `--fragment`), the versions, a hash of the score, the output
directory and the files made.

If you render again with the same settings as last time, the new file replaces the previous one. The MP3s are not kept:
every render overwrites them.
With `-n` nothing is written.
