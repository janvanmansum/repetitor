# Usage

```bash
# Where the settings are, which MuseScore is used
repetitor config

# Needed first: write settings.yml and score-defaults.yml
repetitor config --init

# Parts, role, label, current mixer
repetitor info Piece.mscz

# Write Piece.repetitor.yml with the parts and labels found
repetitor init Piece.mscz

# Start again: overwrite Piece.repetitor.yml, without keeping anything
repetitor init -f Piece.mscz

# An MP3 per voice + Piece-TUTTI.mp3, to the outputDir from settings.yml
repetitor render Piece.mscz

# To another directory than outputDir
repetitor render Piece.mscz -o out/

# All scores in the scoresDir from settings.yml
repetitor render --all

# Only the tutti file of every piece
repetitor render --all --tutti-only

# All scores, to another directory than outputDir
repetitor render --all -o ~/tmp/mp3

# Only these parts, panned left/right, at 192 kbps
repetitor render Piece.mscz -p S1,A --pan 0.6 -b 192

# Only these parts, without a tutti file
repetitor render Piece.mscz -p S1,A

# The same, with -p repeated
repetitor render Piece.mscz -p S1 -p A

# All parts, without a tutti file
repetitor render Piece.mscz --parts-only

# Only the tutti file
repetitor render Piece.mscz --tutti-only

# Only show what would be made
repetitor render -n Piece.mscz

# Only this fragment (see "Fragments")
repetitor render --fragment "The_hard_part" Piece.mscz

# Only the fragments, not the whole piece
repetitor render --fragments-only Piece.mscz

# Only the whole piece, without the fragments
repetitor render --whole-only Piece.mscz

# Every file at two speeds
repetitor render --speed 100% --speed 75% Piece.mscz

# Without the beat track in the part files (see "Piano and beat track")
repetitor render --no-beat Piece.mscz

# Without the piano that doubles your own voice
repetitor render --no-piano Piece.mscz

# Sounds from the score, not from the settings
repetitor render --score-sounds Piece.mscz

# Other voices never louder than your own voice
repetitor render --others cap Piece.mscz
```

While it works, `repetitor` shows a line for each file. `DONE` appears when the file is finished:

```text
Rendering Piece-S.mp3 ... DONE
Rendering Piece-A.mp3 ...
```

`render --all` renders the scores directly in `scoresDir`, not those in subfolders. The other options apply to every
piece. With `--tutti-only`, pieces with one voice are skipped: they have no tutti file. If a piece fails, `repetitor`
continues with the rest and reports at the end which pieces failed.

More about the options: [Settings](settings.md), [Part files and tutti file](part-and-tutti.md),
[Voices and file names](voices-and-file-names.md), [Tempo and extra measures](tempo-and-extra-measures.md),
[Fragments](fragments.md), [Sound and balance](sound-and-balance.md) and [Piano and beat track](piano-and-beat.md).
