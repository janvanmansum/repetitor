# Voices and file names

These settings go at the top level of the [score settings file](settings.md#score-settings-file) or of
`score-defaults.yml`, so not under `part:` or `tutti:`.

## Voices

`voices` lists the parts that get a file of their own. By default, these are all parts with a vocal instrument in
MuseScore. Set `voices` if that is not right, for example when a choir part uses a piano sound, or when a soloist does
not need a file. Parts not in the list count as accompaniment. Every voice must also be in a
[section](sound-and-balance.md#sections).

```yaml
voices: [Soprano, Alto]
```

## Labels

`labels` gives the short names used in the file names; you can also use them with `-p`. The built-in defaults have labels
for common voices, such as `S1` for "Soprano" and `A` for "Alto". Every voice must have a label, in `score-defaults.yml` or
in the score settings file; otherwise `repetitor` stops and says which voices have none. Two voices cannot have the same
label, and `TUTTI` is reserved for the tutti file.

```yaml
labels:
  Soprano: Sop  # -> Piece-Sop.mp3
```

## Skip

`skip` lists the parts that are silent in every file, such as a wood block part you do not want to hear. Parts under
`skip` in `score-defaults.yml` are always skipped, too: a score settings file can add parts, but not remove them.

```yaml
skip: [Wood Blocks]
```

## Bitrate

`bitrate` is the bitrate of the MP3s in kbps, for example `bitrate: 192`. The default is that of MuseScore, 128. The
`--bitrate` option overrides it.
