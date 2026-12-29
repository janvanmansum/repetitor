# Tutorial

In this tutorial you make practice files for a short song, and build up its settings file step by step. You need
`repetitor` and MuseScore Studio 4, and the settings from `repetitor config --init` (see [Installation](installation.md)).
The output shown here is what you get with the default settings.

## The song

"Greensleeves" is an English melody from the 16th century, here in a setting for four voices.

[Download Greensleeves.mscz](../resources/Greensleeves.mscz), and put it in the directory with your scores: the `scoresDir` in
`settings.yml`. Open a terminal in that directory.

![The score of Greensleeves, for soprano, alto, tenor and bass](../resources/Greensleeves.png)

The notes come from the edition by Steve Dunlop at the [Mutopia Project]({{ greensleeves_url }}){:target=_blank}, which is in
the public domain. The tempo and the dynamics were added for this tutorial.

## Step 1: look at the score

```bash
repetitor info Greensleeves.mscz
```

This shows, among other things, the voices that were found and their labels, the short names for the file names: `S1`,
`A`, `T` and `B`. It also says where a voice may be hard to hear:

```text
Dynamics:       measures 1-8: Alto p against Soprano mf
                measures 1-8: Tenor p against Soprano mf
                measures 1-8: Bass p against Soprano mf
```

The sopranos have the melody there, and the other voices accompany them softly. Step 5 does something about that.

## Step 2: make the first files

```bash
repetitor render Greensleeves.mscz
```

You now have five MP3s in the `outputDir` from `settings.yml` (by default `_mp3`, in the directory with your scores): one
for each voice, and `Greensleeves-TUTTI.mp3` with all voices in balance. Listen to `Greensleeves-A.mp3`: the altos
stand out, and the others sound in the background.

## Step 3: make a settings file

```bash
repetitor init Greensleeves.mscz
```

This writes `Greensleeves.repetitor.yml` next to the score. Open it in a text editor. It has the voices and labels that
were found. The other settings are there too, but as comments, with a `#` in front.

There is only one soprano part, so `S` is a better label than `S1`. Change it under `labels`:

```yaml
labels:
  "Soprano": "S"
  "Alto": "A"
  "Tenor": "T"
  "Bass": "B"
```

To see what a change does without making any files, use `-n`:

```bash
repetitor render -n Greensleeves.mscz
```

The first file is now called `Greensleeves-S.mp3`. The old `Greensleeves-S1.mp3` is not removed; you can delete it
yourself.

## Step 4: come in on time

The song starts with a pickup, without any warning. Add this at the end of the settings file:

```yaml
part:
  leadInMeasures: 1
  beat: yes
```

The indentation matters: use spaces, not tabs. The part files now have a ticking beat, and one extra measure at the start.
The pickup is also filled up to a full measure, so you hear 6 beats, then 5 beats, and then you come in. The tutti file has
its own settings, under `tutti:`, and stays as it was.

More about this: [Tempo and extra measures](tempo-and-extra-measures.md) and [Piano and beat track](piano-and-beat.md).

## Step 5: hear yourself in soft passages

In step 1, the altos, tenors and basses turned out to sing *p* while the sopranos sing *mf*. With `others: cap`, the other
voices are never louder than your own. Extend `part:` with it:

```yaml
part:
  leadInMeasures: 1
  beat: yes
  dynamics:
    others: cap
```

Run the command with `-n` from step 3 again: the lines with "may be drowned out" are gone. More about this:
[Dynamics](sound-and-balance.md#dynamics).

## Step 6: practice one passage

Suppose the refrain, from measure 9, needs extra practice. Give it files of its own, at the normal speed and slower, with a
piano that plays your part along:

```yaml
fragments:
  - name: "Refrain"
    startMeasure: 9
    speeds: [100%, 75%]
    part:
      piano: yes
```

Without an `endMeasure` the fragment runs to the end of the song. It also has the beat and the extra measure from `part:`.
This adds ten files, such as `Greensleeves-Refrain-A.mp3` and `Greensleeves-Refrain-A_75pc.mp3`.

You do not have to make everything again each time. This makes only the fragment, only for the altos:

```bash
repetitor render --fragment "Refrain" -p A Greensleeves.mscz
```

And this tries a lower speed, without changing the settings file:

```bash
repetitor render --fragment "Refrain" -p A --speed 60% Greensleeves.mscz
```

More about this: [Fragments](fragments.md).

## Step 7: make it sound like your choir

Suppose your choir has 8 sopranos, 6 altos, 3 tenors and 4 basses. With `sections` the balance follows those numbers:

```yaml
sections:
  sopranos:
    size: 8
    voices: ["Soprano"]
  altos:
    size: 6
    voices: ["Alto"]
  tenors:
    size: 3
    voices: ["Tenor"]
  basses:
    size: 4
    voices: ["Bass"]
```

You hear this best in the tutti file. In the part files, your own voice stays as loud as it was. More about this:
[Sections](sound-and-balance.md#sections).

## The result

This is the whole settings file, without the comments:

```yaml
voices:
  - "Soprano"
  - "Alto"
  - "Tenor"
  - "Bass"

labels:
  "Soprano": "S"
  "Alto": "A"
  "Tenor": "T"
  "Bass": "B"

part:
  leadInMeasures: 1
  beat: yes
  dynamics:
    others: cap

fragments:
  - name: "Refrain"
    startMeasure: 9
    speeds: [100%, 75%]
    part:
      piano: yes

sections:
  sopranos:
    size: 8
    voices: ["Soprano"]
  altos:
    size: 6
    voices: ["Alto"]
  tenors:
    size: 3
    voices: ["Tenor"]
  basses:
    size: 4
    voices: ["Bass"]
```

Make all the files with it:

```bash
repetitor render Greensleeves.mscz
```

If you change the score in MuseScore later, the same command makes them again.

## Next

- Do the same with a score of your own.
- Put settings that you want for every piece, such as the beat and the sections, in `score-defaults.yml`: see
  [Settings](settings.md).
- See [Usage](usage.md) for the other commands and options.
