# Bouwen en structuur

## Bouwen

```bash
# Het programma, in cli/build/install/repetitor/bin/repetitor
./gradlew installDist

# De tests draaien
./gradlew test

# Een bundel met een eigen Java voor dit systeem, in cli/build/packages/
./gradlew packageBundle
```

### Licentiekoppen

Elk bronbestand begint met een licentiekop. `./gradlew build` controleert dat, en stopt als er een ontbreekt. Zo voeg je
ze toe of werk je ze bij:

```shell
./gradlew spotlessApply
```

De tekst staat in `gradle/license-header.txt`.

## Structuur

- `core`: partituur lezen (`Score`), met de muziek (`ScoreXml`) en de mixerinstellingen (`AudioSettings`) daarin, bepalen welke bestanden met welke mix (`PracticePlanner`), instellingen
  (`Config`), beatspoor en meespelende piano maken (`BeatTrack`, `PlayAlongPianoTrack`, met `ScoreEdit`), fragmenten (`Fragment`), dynamiek (`Dynamics`), MuseScore zoeken en aanroepen (`MuseScore`, `Renderer`). Hierop kan later een GUI worden gebouwd.
- `cli`: de commando's (Clikt).

## Documentatie

Deze documentatie staat in `docs/nl` (Nederlands) en `docs/en` (Engels) en wordt gemaakt met
[MkDocs]({{ mkdocs_url }}){:target=_blank}. Een pagina heeft in beide talen dezelfde bestandsnaam; daaraan herkent MkDocs de
vertaling voor de link met de vlag. Pas bij een wijziging dus beide talen aan. Zo bekijk je de documentatie lokaal,
op <{{ docs_preview_url }}>{:target=_blank}:

```shell
python3 -m venv .venv
.venv/bin/pip install -r .github/workflows/mkdocs/requirements.txt
.venv/bin/mkdocs serve
```

De adressen van andere websites staan als variabelen in `mkdocs.yml`, onder `extra:`. Verschilt een adres per taal, dan
staat het daar bij de taal. Zo'n link krijgt `{:target=_blank}` erachter, zodat hij in een nieuw tabblad opent.

GitHub Actions (`.github/workflows/docs.yml`) controleert bij elke push of de documentatie zonder waarschuwingen
gebouwd kan worden, dus ook of de links tussen de pagina's kloppen.
