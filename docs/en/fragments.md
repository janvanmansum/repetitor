# Fragments

With `fragments` in `Piece.repetitor.yml`, a portion of the score gets files of its own: a hard passage at a lower speed,
or the songs of a medley. Not to be confused with `sections`, the sections of the choir.

```yaml
wholeScore: yes            # also export the whole piece (default)
fragments:
  - name: "Medley_in_love" # -> Piece-Medley_in_love-S1.mp3, ...
    startMeasure: 1
    endMeasure: 16
    endBeforeBeat: 4       # beat 4 is the pickup of the next song
    leadInMeasures: 1
    leadOutMeasures: 1
  - name: "Trouble_in_Paradise"
    startMeasure: 16
    startBeat: 4
  - name: "The_hard_part"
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

| Setting or subject | Explanation |
|---|---|
| `startMeasure`, `endMeasure` | The first and last measure. Without `startMeasure` a fragment starts at the beginning of the score, without `endMeasure` it runs to the end. Fragments may overlap. |
| `startBeat`, `endBeforeBeat` | The beat on which the fragment starts, and the first beat that is no longer part of it. Beats follow the time signature (6/8 has 6 of them); `4.5` is halfway through beat 4. In a pickup measure they are counted as in a full measure: a pickup of 1 beat in 4/4 is beat 4. |
| Measure numbers | Those of MuseScore. If the numbering restarts after a section break, a number can occur twice; `repetitor` reports this. In that case, switch off the restart of the numbering at the section break in MuseScore. |
| `part`, `tutti` | Everything that is allowed under `part:` and `tutti:` at the top level. What is not there comes from the settings of the piece. Options of `render` override everything. |
| `speeds`, `leadInMeasures`, `leadOutMeasures`, `fillIncompleteMeasures` | Can also be placed directly in the fragment, for both `part:` and `tutti:`; what is under `part:` and `tutti:` takes precedence. |
| `onlyFor` | The only files the fragment gets: labels or names of parts, and `TUTTI` for the tutti file (so `[A, TUTTI]`, or `[TUTTI]` for just that one). Without `onlyFor` it gets all of them. The other voices can still be heard. |
| `-p`, `--parts-only`, `--tutti-only` | These options limit the files further: `-p S1` skips fragments that are not for S1. If you name the fragment yourself, as in `--fragment "The_hard_part" -p S1`, then `-p` and `--tutti-only` override `onlyFor`. |
| `heldNotesAtStart` | What happens to notes that began before the start and are still sounding: `omit` (the default) leaves them out, `play` strikes them again at the start. A note that continues past the end is cut off. |
| Start or end in the middle of a measure | The fragment gets a shorter measure there, just like a pickup. With extra measures it is filled up (see [Extra measures](tempo-and-extra-measures.md#extra-measures-before-and-after-the-piece)). |
| Key, time signature, tempo and dynamics | Those from before the start stay in effect. A crescendo or ritenuto that is only partly in the fragment is dropped. |
| Repeats and jumps (D.C., D.S.) | Kept only if they are entirely in the fragment. |
| Warnings | If a dropped crescendo, ritenuto, repeat or jump can make the fragment sound different from the whole piece, `repetitor` gives a warning. |
| Triplets and other tuplets | A fragment cannot start or end in the middle of one. |

## Voices that start or end elsewhere

In a medley, one voice sometimes holds its last note while the others have already started the next song. With
`overrides`, some voices get a start or end of their own:

```yaml
fragments:
  - name: "Song_1"
    startMeasure: 1
    endMeasure: 16
    endBeforeBeat: 4
    overrides:
      - voices: [basses]   # a section, a label or the name of a part
        endMeasure: 17
        endBeforeBeat: 3
  - name: "Song_2"
    startMeasure: 16
    startBeat: 4
    overrides:
      - voices: [basses]
        startMeasure: 17
        startBeat: 3
      - voices: [A2]
        skip: yes          # not in this song
```

| Setting or subject | Explanation |
|---|---|
| Length of the fragment | It runs from the earliest start to the latest end of any part that is not skipped, in all its files. Outside its own range a part is silent. Parts without an override, the accompaniment too, follow the fragment. |
| `voices` | Labels, names of parts (also of accompaniment, such as `"Piano"`) or names of `sections`. If a name is both, the label or part is meant. A part can be in only one override of a fragment. |
| `startMeasure`, `startBeat`, `endMeasure`, `endBeforeBeat` | `startMeasure` and `startBeat` belong together, and so do `endMeasure` and `endBeforeBeat`. An override with only `endMeasure: 17` runs to the end of measure 17, also if the fragment has an `endBeforeBeat`. Without `startMeasure` or `endMeasure`, the start or end of the fragment applies. |
| `heldNotesAtStart` | As for a fragment, but at the start of those voices. |
| `skip: yes` | The voice is silent in the whole fragment and gets no part file for it. |
| Doubling piano, beat track, tempo, extra measures | A doubling piano follows its voice. The beat track, the tempo and extra measures follow the whole fragment. |
| Voices on the same staff | If they are one part in the score, they cannot have different starts or ends. |

## Voices that sing the same

Sometimes a divided section is not divided in one song: all sopranos sing the same line. With `togetherAs`, those voices
get one file in that fragment, with a label of its own:

```yaml
fragments:
  - name: "Song_2"
    startMeasure: 58
    endMeasure: 75
    overrides:
      - voices: [S1, S2]
        togetherAs:
          label: S          # -> Piece-Song_2-S.mp3, instead of S1 and S2
          notesFrom: [S1]   # S2 has the same notes
    part:
      dynamics:
        others: cap         # other voices never louder than the practiced one
```

| Setting or subject | Explanation |
|---|---|
| `label` | Only for the file name; it must differ from the labels of the other files of the fragment. |
| `notesFrom` | The voices whose notes are played, for all the `voices` of the override; it can only contain voices from that list. Without `notesFrom` the notes of all of them are played. Use that if they sing together most of the time but split now and then. |
| Several voices that sound | They are played together. In their own file each is a little softer, so that together they are about as loud as one voice. A doubling piano plays the notes of each of them. |
| Balance in the other files | The voices together are as loud as they would be separately: if all sopranos sing the line of `S1`, it gets the level of the whole section. |
| A voice that does not sing | If a voice does not sing at all in the fragment, for example during a solo of `S1`, use `skip: yes` for it instead. The file is then still called `S1`, and the voices that remain do not get louder. |
| `-p`, `onlyFor` | They find the file by its label and by the voices: `-p S`, `-p S1` and `-p S2` all make it. `-p S` makes nothing where there is no `S`, such as in the whole piece. |
| Other settings of the override | It can also have a start or end of its own, but not `skip`. |
| `others` | Optional, and not only for voices together: how the dynamics of the other voices relate to the practiced voice (see [Dynamics](sound-and-balance.md#dynamics)). If several voices sound together, the others follow the first of them in the order of the score with `follow`, and are limited by the softest of them with `cap`. |
