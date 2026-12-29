# Piano and beat track

## Doubling piano

With `part: piano: yes` in the settings, which is the default, a piano doubles your own voice in every practice file: in the bass
file the piano plays the bass. To do this, `repetitor` copies the notes of each voice to a piano part of its own
("Piano: Bass") in the temporary copy, with dynamics, slurs and ties, but without lyrics, chord symbols, tempo and
repeats (those are already in the score). With `--pan` the piano is on the same side as the voice.
There is no piano in the tutti file. `part: piano: no` or `--no-piano` switches it off. Set the volume with `--piano-db` or `part: mix: pianoDb:` (default +6 dB).

## Beat track

With `part: beat: yes` and/or `tutti: beat: yes` in the settings, which are both the default, `repetitor` adds a wood
block part to the temporary copy of the score that ticks every beat: high with an accent on 1, low with an accent on the
other main beats (the 3 in 4/4, the 4 in 6/8) and low on the rest. Measures and time signatures come from the score;
MuseScore simply plays repeats and tempo changes along. A pickup measure ticks the last beats; two short measures that
together form one measure (for example 5/8 + 1/8 around a repeat sign) continue the count. `repetitor info` shows the
pattern for each time signature. `no` switches it off; for the part files `--no-beat` does that too.

If the score already has a wood block part of its own, no beat track is added. Put that part under `skip:` to use the
generated beat track anyway. The grouping can be set per time signature:

```yaml
part:
  beat: yes
  mix:
    beatDb: -3.0
tutti:
  beat: no
beat:
  groups:
    "7/8": "3+2+2"
    "12/8": "6+6"
```

MuseScore's metronome is not suitable for this: it accents only the 1. If it is on in MuseScore, it would be heard in
every export (it is a setting of the program, not of the score). On Linux, `repetitor` therefore starts MuseScore with a
temporary copy of the MuseScore settings in which the metronome is off; your own settings stay unchanged. On Windows and
macOS `repetitor` only gives a warning.
