# Fragments

With `fragments` in `Piece.repetitor.yml`, a portion of the score gets files of its own: a hard passage at a lower speed,
or the songs of a medley. Not to be confused with `sections`, the sections of the choir.

```yaml
wholeScore: yes            # also export the whole piece (default)
fragments:
  - name: "Medley in love" # -> Piece-Medley in love-S1.mp3, ...
    startMeasure: 1
    endMeasure: 16
    endBeforeBeat: 4       # beat 4 is the pickup of the next song
    leadInMeasures: 1
    leadOutMeasures: 1
  - name: "Trouble in Paradise"
    startMeasure: 16
    startBeat: 4
  - name: "Hard part"
    startMeasure: 40
    endMeasure: 47
    heldNotesAtStart: play
    onlyFor: [T1, T2]      # only these files
    part:
      speeds: [100%, 75%]
      beat: yes
      mix:
        otherVoicesDb: -20.0
```

- Without `startMeasure` a fragment starts at the beginning of the score, without `endMeasure` it runs to the end.
  Fragments may overlap.
- `startBeat` is the beat on which the fragment starts, `endBeforeBeat` the first beat that is no longer part of it.
  Beats follow the time signature (6/8 has 6 of them); `4.5` is halfway through beat 4. In a pickup measure they are
  counted as in a full measure: a pickup of 1 beat in 4/4 is beat 4.
- Measure numbers are those of MuseScore. If the numbering restarts after a section break, a number can occur twice;
  `repetitor` reports this. In that case, switch off the restart of the numbering at the section break in MuseScore.
- `part:` and `tutti:` can contain everything that is allowed under `part:` and `tutti:` at the top level. What is not
  there comes from the settings of the piece. `speeds`, `leadInMeasures`, `leadOutMeasures` and `fillIncompleteMeasures`
  can also be placed directly in the fragment, for both; `part:` and `tutti:` take precedence. Options of `render`
  override everything.
- With `onlyFor` a fragment gets only the files listed: labels or names of parts, and `TUTTI` for the tutti file (so
  `[A, TUTTI]`, or `[TUTTI]` for just that one). Without `onlyFor` it gets all of them. The other voices can still be
  heard. `-p`, `--parts-only` and `--tutti-only` limit this further: `-p S1` skips fragments that are not for S1. If you
  name the fragment yourself, as in `--fragment "Hard part" -p S1`, then `-p` and `--tutti-only` override `onlyFor`.
- A fragment that starts or ends in the middle of a measure gets a shorter measure there, just like a pickup. With extra
  measures it is filled up (see [Extra measures](tempo-and-extra-measures.md#extra-measures-before-and-after-the-piece)).
- `heldNotesAtStart` is about notes that began before the start and are still sounding: `omit` (the default) leaves them
  out, `play` strikes them again at the start. A note that continues past the end is cut off.
- The key signature, time signature, tempo and dynamics from before the start stay in effect. A crescendo or ritenuto
  that is only partly in the fragment is dropped. Repeats and jumps (D.C., D.S.) are kept only if they are entirely in it.
  If this can make the fragment sound different from the whole piece, `repetitor` gives a warning.
- A fragment cannot start or end in the middle of a triplet (or other tuplet).

## Voices that start or end elsewhere

In a medley, one voice sometimes holds its last note while the others have already started the next song. With
`overrides`, some voices get a start or end of their own:

```yaml
fragments:
  - name: "Song 1"
    startMeasure: 1
    endMeasure: 16
    endBeforeBeat: 4
    overrides:
      - voices: [basses]   # a section, a label or the name of a part
        endMeasure: 17
        endBeforeBeat: 3
  - name: "Song 2"
    startMeasure: 16
    startBeat: 4
    overrides:
      - voices: [basses]
        startMeasure: 17
        startBeat: 3
      - voices: [A2]
        skip: yes          # not in this song
```

- The fragment runs from the earliest start to the latest end of any part that is not skipped, in all its files. Outside
  its own range a part is silent. Parts without an override, the accompaniment too, follow the fragment.
- `voices` contains labels, names of parts (also of accompaniment, such as `"Piano"`) or names of `sections`. If a name is
  both, the label or part is meant. A part can be in only one override of a fragment.
- `startMeasure` and `startBeat` belong together, and so do `endMeasure` and `endBeforeBeat`. An override with only
  `endMeasure: 17` runs to the end of measure 17, also if the fragment has an `endBeforeBeat`. Without `startMeasure` or
  `endMeasure`, the start or end of the fragment applies.
- `heldNotesAtStart` can be set in an override too; it applies at the start of those voices.
- With `skip: yes` a voice is silent in the whole fragment and gets no part file for it.
- A doubling piano follows its voice. The beat track, the tempo and extra measures follow the whole fragment.
- Voices that are one part in the score, on the same staff, cannot have different starts or ends.
