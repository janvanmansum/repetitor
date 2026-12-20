# Usage

```shell
repetitor config                      # where the settings are, which MuseScore is used
repetitor config --init               # needed first: write settings.yml and score-defaults.yml
repetitor info Piece.mscz             # parts, role, label, current mixer
repetitor init Piece.mscz             # write Piece.repetitor.yml with the parts and labels found
repetitor init -f Piece.mscz          # start again: overwrite Piece.repetitor.yml, without keeping anything
repetitor render Piece.mscz           # an MP3 per voice + Piece-TUTTI.mp3, to the outputDir from settings.yml
repetitor render Piece.mscz -o out/   # to another directory than outputDir
repetitor render --all                # all scores in the scoresDir from settings.yml
repetitor render --all --tutti-only   # only the tutti file of every piece
repetitor render --all -o ~/tmp/mp3   # all scores, to another directory than outputDir
repetitor render Piece.mscz -p S1,A --pan 0.6 -b 192
repetitor render Piece.mscz -p S1,A   # only these parts, without a tutti file
repetitor render Piece.mscz --parts-only  # all parts, without a tutti file
repetitor render Piece.mscz --tutti-only  # only the tutti file
repetitor render -n Piece.mscz        # only show what would be made
repetitor render --fragment "Hard part" Piece.mscz  # only this fragment (see "Fragments")
repetitor render --fragments-only Piece.mscz  # only the fragments, not the whole piece
repetitor render --whole-only Piece.mscz  # only the whole piece, without the fragments
repetitor render --speed 100% --speed 75% Piece.mscz  # every file at two speeds
repetitor render --beat Piece.mscz    # with a beat track (see "Beat track")
repetitor render --piano Piece.mscz   # with a piano that doubles your own voice
repetitor render --score-sounds Piece.mscz  # sounds from the score, not from the settings
repetitor render --others cap Piece.mscz    # other voices never louder than your own voice
```

More about the options: [Settings](settings.md), [Tempo and extra measures](tempo-and-extra-measures.md),
[Fragments](fragments.md), [Sound and balance](sound-and-balance.md) and [Piano and beat track](piano-and-beat.md).
