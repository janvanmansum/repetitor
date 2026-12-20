# Bouwen en structuur

## Bouwen

```shell
./gradlew installDist        # -> cli/build/install/repetitor/bin/repetitor
./gradlew test
./gradlew packageBundle      # -> cli/build/packages/: repetitor met een eigen Java, voor dit besturingssysteem
```

### Licentiekoppen

Elk bronbestand begint met een licentiekop. `./gradlew build` controleert dat, en stopt als er een ontbreekt. Zo voeg je
ze toe of werk je ze bij:

```shell
./gradlew spotlessApply
```

De tekst staat in `gradle/license-header.txt`.

## Structuur

- `core`: partituur lezen (`Score`), bepalen welke bestanden met welke mix (`PracticePlanner`), instellingen
  (`Config`), beatspoor en meespelende piano maken (`BeatTrack`, `PianoTrack`, met `ScoreEdit`), fragmenten (`Fragment`), dynamiek (`Dynamics`), MuseScore zoeken en aanroepen (`MuseScore`, `Renderer`). Hierop kan later een GUI worden gebouwd.
- `cli`: de commando's (Clikt).

## Documentatie

Deze documentatie staat in `docs/nl` (Nederlands) en `docs/en` (Engels) en wordt gemaakt met
[MkDocs](https://www.mkdocs.org/). Een pagina heeft in beide talen dezelfde bestandsnaam; daaraan herkent MkDocs de
vertaling voor de link met de vlag. Pas bij een wijziging dus beide talen aan. Zo bekijk je de documentatie lokaal,
op <http://127.0.0.1:8000>:

```shell
python3 -m venv .venv
.venv/bin/pip install -r .github/workflows/mkdocs/requirements.txt
.venv/bin/mkdocs serve
```

GitHub Actions (`.github/workflows/docs.yml`) controleert bij elke push of de documentatie zonder waarschuwingen
gebouwd kan worden, dus ook of de links tussen de pagina's kloppen.
