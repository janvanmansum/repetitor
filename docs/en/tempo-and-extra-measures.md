# Tempo and extra measures

## Tempo

With `speeds` you make every file at one or more speeds, as a percentage of the tempo in the score. The pitch stays the
same. `part:` and `tutti:` each have their own list:

```yaml
part:
  speeds: [100%, 75%]   # Piece-S1.mp3 and Piece-S1_75pc.mp3, and so on for every voice
tutti:
  speeds: [100%]        # only Piece-TUTTI.mp3; can also be left out
```

| Setting or subject | Explanation |
|---|---|
| Speed | A percentage (`75%`) or a fraction (`0.75`, `1.5`), from 10% up to and including 400%. |
| `speeds` | A list completely replaces the one from the previous layer. Without `speeds` the previous layer applies; the default is 100%. |
| Options of `render` | `--speed` replaces both lists, `--part-speed` only that of the part files and `--tutti-speed` only that of the tutti file. All three can be repeated. `--speed 75% --tutti-speed 100%` gives the parts at 75% and the tutti file at 100%. |
| What changes with the tempo | In the temporary copy, `repetitor` adjusts the tempo markings, and the pauses at breath marks and section breaks. Ritenutos and fermatas follow automatically, as do the beat track and the doubling piano. |

## Extra measures before and after the piece

With `leadInMeasures` a file starts with one or more extra measures, so you can get ready. With `leadOutMeasures`
measures are added after the piece, which is useful when your player is set to repeat. `part:` and `tutti:` each have
their own numbers; the default is 0:

```yaml
part:
  leadInMeasures: 1
  leadOutMeasures: 1
  beat: yes
```

| Setting or subject | Explanation |
|---|---|
| Beat track | With a [beat track](piano-and-beat.md#beat-track) the extra measures tick along. Without a beat track they are silent, even if the score has a wood block part of its own. |
| Time signature and tempo | The measures before the piece have those of its beginning, the measures after it those of its end. |
| Pickup measure | It is first filled up to a full measure; this does not count as an extra measure. So with `leadInMeasures: 1` and a pickup of 1 beat in 4/4 you hear 4 beats, then 3 beats, and then the pickup. |
| Incomplete last measure | It is filled up in the same way with `leadOutMeasures`. |
| `fillIncompleteMeasures: auto` | The default: a measure is filled up only on the side where extra measures are added. |
| `fillIncompleteMeasures: always` | Measures are always filled up, so also with 0 extra measures: you then hear only 3 beats and the pickup. Both the beginning and the end are filled up, so the count continues when you play the file on repeat. |
| Repeats and jumps | Repeats and D.C. go back to the real beginning, not to the extra measures. The measures at the end are also played after an *al Fine*. |
| Options of `render` | `--part-lead-in-measures`, `--part-lead-out-measures`, `--tutti-lead-in-measures`, `--tutti-lead-out-measures`, `--part-fill-incomplete-measures` and `--tutti-fill-incomplete-measures`. |
