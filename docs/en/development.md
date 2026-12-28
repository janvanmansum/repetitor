# Building and structure

## Building

```bash
# The program, in cli/build/install/repetitor/bin/repetitor
./gradlew installDist

# Run the tests
./gradlew test

# Export tiny scores with the MuseScore on this computer
./gradlew integrationTest

# A bundle with its own Java for this operating system, in cli/build/packages/
./gradlew packageBundle
```

### Integration test

`./gradlew build` does not run `integrationTest`; it only checks that the test compiles. The test checks that MuseScore makes
every MP3, not what the files sound like. It uses the MuseScore in the environment variable `MUSESCORE`, or else the
one that `repetitor` finds by itself, and is skipped when there is none. The scores are in
`core/src/integrationTest/resources/scores`, unzipped, so that changes in them can be read.

### License headers

Every source file starts with a license header. `./gradlew build` checks this, and stops if one is missing. To add or
update them:

```shell
./gradlew spotlessApply
```

The text is in `gradle/license-header.txt`.

### Code formatting

The Kotlin code is formatted by IntelliJ IDEA, with the code style in `docs/resources/code-style.xml`, not with the
settings that are active in the IDE. To format the whole project:

```bash
./gradlew reformat
```

To format only the files that are new or changed since the last commit:

```bash
./gradlew reformatChanged
```

`./gradlew build` checks those same files, and stops if one is not formatted.

This needs IntelliJ IDEA, installed with JetBrains Toolbox or with its command `idea` on the `PATH`; otherwise, add `-Pidea=`
with the path of the program. The IDE may stay open. Without IntelliJ IDEA, skip the check with
`./gradlew build -x checkFormat`.

To change the code style, export it from IntelliJ IDEA to that file, as *IntelliJ IDEA code style XML*. To get the same
formatting in the IDE, import the file there. Both are in the settings, under *Editor* > *Code Style*.

## Structure

- `core`: everything but the commands, so that a GUI can be built on it later. Its packages, under `repetitor.core`:
  - `config`: the settings for a score (`Config`, read by `ConfigFiles`) and for the program (`Settings`).
  - `score`: reading the score (`Score`), with the music (`ScoreXml`) and the mixer settings (`AudioSettings`) in it.
  - `edit`: changing a copy of the score: the beat track and the doubling piano (`BeatTrack`, `PlayAlongPianoTrack`), extra
    measures (`LeadMeasures`), `Tempo`, `Dynamics` and `Fragment`.
  - `musescore`: finding and calling MuseScore (`MuseScoreFinder`, `MuseScore`), its settings and its SoundFonts.
  - `planning`: deciding which files get which mix (`PracticeFilePlanner`), and the settings file that `init` writes
    (`ScoreConfigFile`).
  - `render`: making the files (`Renderer`) and keeping the settings that were used (`RenderRecord`).
- `cli`: the commands (Clikt), each in a file of its own.

### Documentation of the code

[Dokka]({{ dokka_url }}){:target=_blank} makes web pages of the comments in the code:

```bash
# In build/dokka/html/index.html
./gradlew dokkaGenerate
```

`mkdocs build` and `mkdocs serve` (see [Documentation](#documentation)) copy these pages into the website, in `/api`, with a
link in the menu. If you have not made them, the website is built without them. They have a search box of their own.

The descriptions of the packages are in `core/packages.md` and `cli/packages.md`, each with a title.
`./gradlew build` stops if a package has no description, or if there is one for a package that does not exist.

## Documentation

This documentation is in `docs/nl` (Dutch) and `docs/en` (English) and is made with [MkDocs]({{ mkdocs_url }}){:target=_blank}. A
page has the same file name in both languages; that is how MkDocs finds the translation for the link with the flag. So
when you change something, change both languages. To view the documentation locally, at <{{ docs_preview_url }}>{:target=_blank}:

```shell
python3 -m venv .venv
.venv/bin/pip install -r .github/workflows/mkdocs/requirements.txt
.venv/bin/mkdocs serve
```

The addresses of other websites are variables in `mkdocs.yml`, under `extra:`. If an address differs per language, it is
listed there with the language. Such a link is followed by `{:target=_blank}`, so that it opens in a new tab.

On every push, GitHub Actions (`.github/workflows/docs.yml`) checks that the documentation can be built without warnings,
which includes the links between the pages. It also makes the documentation of the code.
