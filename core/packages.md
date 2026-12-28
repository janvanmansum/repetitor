# Module core

Everything `repetitor` does, apart from the commands: reading a score, deciding which files to make, changing copies of the
score for them, and having MuseScore export those. The score of the user is never changed.

# Package repetitor.core

## Shared basics

What the other packages share: the exceptions for errors that are shown to the user without a stack trace, and which operating
system this is.

# Package repetitor.core.config

## Configuration file support

The settings, and reading them from YAML files.

[Config][repetitor.core.config.Config] has the settings for a score, and [ConfigFiles][repetitor.core.config.ConfigFiles] reads
them. They come in layers that override each other: the built-in defaults, the user's defaults for every score, the file next
to the score, and the options on the command line. In a layer, null means "not set here".
[PartFileConfig][repetitor.core.config.PartFileConfig] is for the files of one voice,
[TuttiFileConfig][repetitor.core.config.TuttiFileConfig] for the file with all voices, and
[FragmentConfig][repetitor.core.config.FragmentConfig] for a part of the score that gets files of its own.

[Settings][repetitor.core.config.Settings] has the settings of the program itself, such as the directories. Errors in the files
are reported with the place where they are.

# Package repetitor.core.score

## Score reading and copying

A MuseScore score as it is in the file: reading it, and making a changed copy.

[Score][repetitor.core.score.Score] is the whole file, with the parts and the music in
[ScoreXml][repetitor.core.score.ScoreXml] and the mixer in [AudioSettings][repetitor.core.score.AudioSettings]. None of these
ever change: [ScoreEdit][repetitor.core.score.ScoreEdit] works on a copy of the XML, and makes a new score of it.

# Package repetitor.core.edit

## Changes to the music

The changes to the music that a practice file can need. Each takes a score and returns a new one.

Two of them add a part: [BeatTrack][repetitor.core.edit.BeatTrack] and
[PlayAlongPianoTrack][repetitor.core.edit.PlayAlongPianoTrack]. The others change what is there:
[Dynamics][repetitor.core.edit.Dynamics], [Fragment][repetitor.core.edit.Fragment],
[LeadMeasures][repetitor.core.edit.LeadMeasures] and [Tempo][repetitor.core.edit.Tempo]. The order matters: parts are added
and dynamics changed before a fragment is cut out, and extra measures and the tempo come after that.

Cutting out a fragment is the most work. `Range` finds the measures and beats, `StartState` what holds at the start, and `Cutter`
does the cutting, with a class each for the notes, the lines, the repeats, and the voices that start later or end earlier.

[Conflicts][repetitor.core.edit.Conflicts] changes nothing: it finds where the dynamics let a voice be drowned out.

# Package repetitor.core.musescore

## MuseScore support

Everything that has to do with the MuseScore program on this computer.

[MuseScoreFinder][repetitor.core.musescore.MuseScoreFinder] searches it, and [MuseScore][repetitor.core.musescore.MuseScore]
runs it, with a [JobFile][repetitor.core.musescore.JobFile] that lists what to export.
[MuseScoreSettings][repetitor.core.musescore.MuseScoreSettings] reads the settings of MuseScore itself, and
[SoundFonts][repetitor.core.musescore.SoundFonts] finds the SoundFonts it can use.

# Package repetitor.core.planning

## Practice file planning

Deciding which files to make for a score, and what goes into each of them.

[PracticeFilePlanner][repetitor.core.planning.PracticeFilePlanner] makes a [Variant][repetitor.core.planning.Variant] for each
file: its label, its mix, and its own version of the score. The sections of the choir and the voices that a fragment treats
differently are worked out by classes of their own.

[ScoreConfigFile][repetitor.core.planning.ScoreConfigFile] writes the settings file that `repetitor init` puts next to a score.

# Package repetitor.core.render

## Practice file rendering

Making the files, and keeping a record of it.

[Renderer][repetitor.core.render.Renderer] writes a temporary score for every [Variant][repetitor.core.planning.Variant], and
lets [MuseScore][repetitor.core.musescore.MuseScore] export them. [RenderRecord][repetitor.core.render.RenderRecord] writes a
file with all the settings that were used, and in its comments the command and the files that were made, so that the same files
can be made again.
