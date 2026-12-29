# Part files and tutti file

For every voice, `render` makes a **part file** (`Piece-S1.mp3`: that voice louder than the others), and also a **tutti
file** with all voices (`Piece-TUTTI.mp3`). In the [score settings file](settings.md#score-settings-file) and in
`score-defaults.yml`, what applies only to the part files goes under `part:`, and what applies only to the tutti file
under `tutti:`. These are all the settings there, with their default values:

```yaml
part:
  speeds: [ 100% ]              # see "Tempo and extra measures"
  leadInMeasures: 0             # see "Tempo and extra measures"
  leadOutMeasures: 0            # see "Tempo and extra measures"
  fillIncompleteMeasures: always # auto | always; see "Tempo and extra measures"
  mix:
    focusDb: 6.0                # your own voice
    otherVoicesDb: -6.0         # the other voices
    accompanimentDb: -12.0      # the accompaniment in the score (piano, wood blocks, ...)
    pan: 0.0                    # 0..1: your own voice left, the others right
    beatDb: -3.0                # the beat track
    pianoDb: 6.0                # the doubling piano
  dynamics:
    range: written              # or for example p-f
    others: cap                 # written | follow | cap
    capLevels: 0                # with cap: how many levels louder the others may be
    highNotes:                  # the other voices softer where they sing high
      from: B4                  # none switches it off
      lowerBy: 2                # how many levels softer
      notBelow: mp              # but not softer than this
    piano: steady               # written | steady
  piano: yes                    # doubling piano
  beat: yes                     # beat track
tutti:
  speeds: [ 100% ]              # see part above
  leadInMeasures: 0             # see part above
  leadOutMeasures: 0            # see part above
  fillIncompleteMeasures: always # see part above
  mix:
    accompanimentDb: 0.0        # the accompaniment; by default as in the score
    beatDb: -12.0               # see part above
  dynamics:
    range: written              # see part above
  beat: yes                     # see part above
```

In the tutti file the voices are as in the mixer of the score, corrected only for the sections; there is no doubling
piano. The `render` options for levels, dynamics, piano and beat (`--focus-db`, `--accompaniment-db`,
`--dynamics-range`, `--piano`, `--beat`, ...) apply to the part files; the tutti file is set up under `tutti:`. Only
`--speed` and `--sound-font` apply to both.
