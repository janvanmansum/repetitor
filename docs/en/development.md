# Building and structure

## Building

```bash
# The program, in cli/build/install/repetitor/bin/repetitor
./gradlew installDist

# Run the tests
./gradlew test

# A bundle with its own Java for this operating system, in cli/build/packages/
./gradlew packageBundle
```

### License headers

Every source file starts with a license header. `./gradlew build` checks this, and stops if one is missing. To add or
update them:

```shell
./gradlew spotlessApply
```

The text is in `gradle/license-header.txt`.

## Structure

- `core`: reading the score (`Score`), with the music (`ScoreXml`) and the mixer settings (`AudioSettings`) in it, deciding
  which files get which mix (`PracticePlanner`), settings (`Config`), making the beat track and the doubling piano
  (`BeatTrack`, `PlayAlongPianoTrack`, with `ScoreEdit`), fragments (`Fragment`), dynamics (`Dynamics`), finding and
  calling MuseScore (`MuseScore`, `Renderer`). A GUI can be built on this later.
- `cli`: the commands (Clikt).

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
which includes the links between the pages.
