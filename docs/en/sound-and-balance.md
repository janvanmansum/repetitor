# Sound and balance

## Sound profile

With `soundProfile` you choose MuseScore's sound profile, separately for `part:` and `tutti:`. This way the tutti file
can sound richer than the part files:

```yaml
part:
  soundProfile: MuseScore Basic
tutti:
  soundProfile: MuseSounds
```

| Setting or subject | Explanation |
|---|---|
| `score` | The default: keeps the sound profile chosen in the score. |
| `MuseScore Basic` | Voices that use Muse Sounds in the score get a sound of MuseScore Basic. The [sound per voice](#sound-per-voice) applies here, too. |
| `MuseSounds` | Works only if Muse Sounds (MuseSampler) is installed. Otherwise the file sounds the same as with `MuseScore Basic`, without an error message. |
| Options of `render` | `--sound-profile` applies to all files, `--part-sound-profile` only to the part files and `--tutti-sound-profile` only to the tutti file. |

## Sound per voice

You can choose a sound for each part: a [General MIDI name]({{ general_midi_url }}){:target=_blank} ("Voice Oohs", "Choir
Aahs", "Cello", ...) or a number from 0 to 127. The list behind the link counts from 1, so subtract 1 from the numbers
there: "Cello" is 43 in the list and 42 in `repetitor`. A few names are spelled differently there; if `repetitor` does not
know a name, use the number.

By default the women's voices get "Voice Oohs" and the men's voices "Choir Aahs". A setting overrides the sound chosen in
MuseScore's mixer.

```yaml
sounds:
  Tenor: score      # keep the sound from the score
  Bass: Cello       # or 42: the numbers start at 0, so subtract 1 if your list starts at 1
```

With `scoreSounds: yes` you use all the sounds from the score, and `sounds` is ignored. Put it in the
[score settings file](settings.md#score-settings-file) for one piece, or in `score-defaults.yml` for all pieces. With
`repetitor render --score-sounds` you do the same for one run.

`repetitor info` shows for each part which sound is used and what the score has. Choosing sounds works only with
sounds of MuseScore Basic; tracks that use Muse Sounds stay as they are. To choose sounds for those tracks as well, set
`soundProfile: MuseScore Basic`.

## Sections

If the sopranos are divided (Soprano and Mezzo-soprano), the soprano section as a whole sounds louder than an undivided
section: measured in MuseScore, +4.4 dB for two parts that sing mostly in unison (+5.3 dB in full unison, in theory +3 dB
with different notes). That is why every voice belongs to a section, and every section has a size:

```yaml
sections:
  sopranos:
    size: 12          # number of singers or percentage; only the ratio matters
    voices:
      - "Soprano"
      - "Mezzo-soprano"
  altos:
    size: 8
    voices:
      - "Alto"
```

| Setting or subject | Explanation |
|---|---|
| Volume of a voice | A voice gets 10·log10(size / number of voices in the section) dB, relative to the average size of the sections in the piece. With equal sizes, two voices in one section each get −3 dB. |
| The voice being practiced | It stays at `focusDb`; the sections determine the balance of the other voices and of the file with all voices. |
| Mixer of the score | The volume from the sections comes on top of the volume in the mixer. |
| `voices`, `size` | Every voice must be in exactly one section, and `size` is required; otherwise `render` stops with a message. |
| Default | Four sections of size 1 (sopranos, altos, tenors, basses) with the usual names. |
| `sections` in `Piece.repetitor.yml` | Completely replaces the global list. |
| `repetitor init` | Puts the sections of the score in the file, and makes a separate section for a voice that is not in any section yet. |
| `repetitor info` | Shows the section of each voice and the volume that follows from it. |

## Dynamics

MuseScore simply plays the dynamics in the score (pp ... ff), in the practice files too. Measured with MuseScore Basic,
pp and ff differ by about 25 dB: pp −18, p −10, mp −5, f +4, ff +7 dB relative to mf.
Without a dynamic marking a voice sounds like mp. The other voices are 16 dB softer by default, so if your own voice sings
p while another sings f, it hardly stands out any more. `repetitor info` and `repetitor render -n` show where this
happens (a difference of two levels or more).

MuseScore 4 uses only the marking itself; it ignores the velocity stored in a dynamic marking. `repetitor` therefore works
with the markings, in the temporary copy. Everything is off by default; you can switch it on per piece or per run:

| Setting (`part: dynamics:`) | Option of `render` | What it does |
|---|---|---|
| `range: p-f` | `--dynamics-range p-f` | softer markings become p, louder ones f (all parts) |
| `others: follow` | `--others follow` | the other voices get the dynamics of your own voice |
| `others: cap` | `--others cap` | the other voices keep their own dynamics, but never louder than your own voice |
| `capLevels: 1` | `--cap-levels 1` | with `cap`: this many levels louder is allowed |
| `highNotes: from: B4` | `--high-notes-from B4` | the other voices get softer where they sing high (see [High notes](#high-notes)) |
| `highNotes: lowerBy: 2` | `--high-notes-lower-by 2` | with `highNotes`: how many levels softer |
| `highNotes: notBelow: mp` | `--high-notes-not-below mp` | with `highNotes`: but not softer than this |
| `piano: steady` | `--piano-steady` | the doubling piano always plays mf |

The tutti file has only `tutti: dynamics: range:`, independent of the part files; by default it sounds as written.
With `cap`, a crescendo of another voice that would go over the limit is dropped. The warnings look at the markings in
the order of the score, without taking rests and repeats into account.

### High notes

A voice that sings high can cover your own voice even when both have the same dynamics, such as sopranos above altos in a
loud passage. `cap` does not help there. `highNotes` makes the other voices softer in those measures:

```yaml
part:
  dynamics:
    highNotes:
      from: B4        # a measure counts as high from this note up
      lowerBy: 2      # this many levels softer, so ff becomes mf
      notBelow: mp    # but not softer than this
```

| Setting or subject | Explanation |
|---|---|
| `from` | A note with its octave: `B4`, `C#5` or `Bb4`; C4 is middle C. `none`, the default, switches it off, for example for one fragment. |
| `lowerBy` | How many levels softer; 2 by default. |
| `notBelow` | The softest level it can lead to; `mp` by default. So f and mf become mp, and a voice that sings mp or softer stays as it is. |
| Where | In every whole measure where another voice sings this note or a higher one, as long as it is at least as loud as your own voice. After that it returns to its own level. |
| With `range`, `follow` or `cap` | Those come first; `lowerBy` counts from the level they leave. |
| Crescendo or diminuendo | It is dropped if only part of it is in such measures. |
