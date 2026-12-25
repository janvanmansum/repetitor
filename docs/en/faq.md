# Frequently asked questions

## General

### What does "repetitor" mean?

A repetitor, or *répétiteur*, is someone who rehearses the music with singers, often at the piano, until they know their
parts. The word comes from the Latin *repetere*, to repeat. The program helps you with the same thing: practicing your
own part. Read more on [Wikipedia]({{ repetitor_wikipedia_url }}){:target=_blank}.

### Is `repetitor` free?

Yes, `repetitor` is free and open source. The [source code]({{ source_url }}){:target=_blank} is on GitHub, under the
[Apache License 2.0]({{ license_url }}){:target=_blank}.

### Was `repetitor` written with AI?

Yes. The idea and the specifications come from the author, who decided what the program should do and how it should work.
The code and this documentation were largely written by AI, following those specifications.

## Getting started

### Does `repetitor` change my score?

No. `repetitor` works on temporary copies. It only writes MP3s and settings files; the `.mscz` stays as it is.

### Which MuseScore do I need?

MuseScore Studio 4. `repetitor config` shows which one is used. With `musescore: auto` that is the newest version found;
to use another one, put its path after `musescore` in [`settings.yml`](settings.md).

### Windows or macOS warns about the program. What now?

The program is not signed. How to start it anyway is under
[Unpacking and starting](installation.md#unpacking-and-starting).

## Voices and files

### Why does a voice not get a file of its own?

`repetitor` recognizes voices by their instrument in MuseScore. A choir part that uses a piano sound, for example, counts
as accompaniment. `repetitor info Piece.mscz` shows the role of every part. List the voices yourself with
[`voices`](voices-and-file-names.md#voices).

### What does "Not in a section" mean?

Every voice has to be in one of the [`sections`](sound-and-balance.md#sections), because these determine the balance.
`repetitor init Piece.mscz` writes a settings file in which every voice has a section. If the file already exists, add
the voice to `sections` there.

### How do I make only the file for my own voice?

Use `-p` with the label or the name of the part:

```bash
repetitor render -p A Piece.mscz
```

### Two voices share a staff. Can they get separate files?

Not as long as they are one part in the score. Make them separate parts in MuseScore first, each on its own staff.

### How do I get files of one passage, or of each song in a medley?

With [`fragments`](fragments.md). If one voice is still singing while the others start the next song, use
[`overrides`](fragments.md#voices-that-start-or-end-elsewhere).

### In one song, all sopranos sing the same. Can they get one file?

Yes, with [`togetherAs`](fragments.md#voices-that-sing-the-same) in the fragment of that song.

## Sound

### My own voice does not stand out enough. What can I do?

Make the other voices softer. They are at −16 dB by default:

```yaml
part:
  mix:
    otherVoicesDb: -22.0
```

If it happens only in some places, the [dynamics](sound-and-balance.md#dynamics) are probably the cause: your voice sings
p while another sings f. `others: cap` prevents that. If the other voice
sings high there, [`highNotes`](sound-and-balance.md#high-notes) makes it softer. A [doubling piano](piano-and-beat.md#doubling-piano) can help too.

### `repetitor` warns that a voice "may be drowned out". Is that a problem?

Often not. `repetitor` only compares the dynamic markings: it gives this warning when another voice is marked at least two
levels louder, such as f against p. It does not notice rests, so one of the two voices may not even be singing there.
Listen to the file and trust your ears. If your voice really is too soft, see the previous question.

### Why do the voices sound different from what I hear in MuseScore?

`repetitor` chooses a sound for the usual choir voices itself. With `scoreSounds: yes` you get the sounds from the score;
see [Sound per voice](sound-and-balance.md#sound-per-voice).

### Why do I not hear Muse Sounds?

Muse Sounds has to be installed, and chosen in the score or with
[`soundProfile`](sound-and-balance.md#sound-profile). If it is not installed, you hear MuseScore Basic, without an error
message.

### Why do I hear a metronome I did not ask for?

On Windows and macOS, MuseScore's own metronome can be heard in the files. Switch it off in MuseScore and export again.
On Linux, `repetitor` does this for you. For a ticking beat that you can control, use the
[beat track](piano-and-beat.md#beat-track).

## Tempo and beats

### Does the pitch change at a lower speed?

No, only the tempo does. See [Tempo](tempo-and-extra-measures.md#tempo).

### Why does `repetitor` say that a measure has no beat 4?

Beats follow the time signature. In 2/2 a measure has two beats, so the fourth quarter note is beat `2.5`. See
[Fragments](fragments.md).

## Settings

### I changed a setting, but nothing happens. Why?

Another setting may override it. Options on the command line come first, then `Piece.repetitor.yml`, and then
`score-defaults.yml`. Also check that the setting is in the right place: settings under `part:` do not apply to the
tutti file, which has its own under `tutti:`. `repetitor render -n Piece.mscz` shows the main settings without exporting.

### How do I find out which settings I used for a file?

After each successful `render`, `repetitor` keeps them in the `renderSettingsDir`. See
[Settings used](settings.md#settings-used).

## My question is not here

Ask it on [GitHub]({{ issues_url }}){:target=_blank}.
