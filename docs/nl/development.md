# Bouwen en structuur

## Bouwen

```bash
# Het programma, in cli/build/install/repetitor/bin/repetitor
./gradlew installDist

# De tests draaien
./gradlew test

# Partituren exporteren met de MuseScore op deze computer, en het voorbeeld volgen
./gradlew integrationTest

# Een bundel met een eigen Java voor dit systeem, in cli/build/packages/
./gradlew packageBundle
```

### Integratietests

`./gradlew build` draait `integrationTest` niet, maar controleert alleen of de tests compileren. De tests controleren of
MuseScore elke MP3 maakt, niet hoe de bestanden klinken. Ze gebruiken de MuseScore in de omgevingsvariabele `MUSESCORE`, of
anders die `repetitor` zelf vindt, en worden overgeslagen als er geen is.

- De test in `core` exporteert piepkleine partituren. Die staan uitgepakt in `core/src/integrationTest/resources/scores`,
  zodat wijzigingen erin leesbaar zijn.
- De test in `cli` volgt het [voorbeeld, stap voor stap](tutorial.md): hij leest de opdrachten, de instellingen en de
  uitvoer van de pagina, en controleert of die nog kloppen. Hij controleert ook of de vertalingen dezelfde hebben. Draai na
  een wijziging in het voorbeeld alleen deze test met `./gradlew :cli:integrationTest`.

### Licentiekoppen

Elk bronbestand begint met een licentiekop. `./gradlew build` controleert dat, en stopt als er een ontbreekt. Zo voeg je
ze toe of werk je ze bij:

```shell
./gradlew spotlessApply
```

De tekst staat in `gradle/license-header.txt`.

### Codeopmaak

De Kotlin-code wordt opgemaakt door IntelliJ IDEA, met de codestijl in `docs/resources/code-style.xml`, niet met de
instellingen die in de IDE actief zijn. Zo maak je het hele project op:

```bash
./gradlew reformat
```

Alleen de bestanden opmaken die nieuw of gewijzigd zijn sinds de laatste commit:

```bash
./gradlew reformatChanged
```

`./gradlew build` controleert diezelfde bestanden, en stopt als er een niet is opgemaakt.

Hiervoor is IntelliJ IDEA nodig, geïnstalleerd met JetBrains Toolbox of met het commando `idea` op het `PATH`; geef anders
`-Pidea=` mee met het pad van het programma. De IDE mag open blijven. Zonder IntelliJ IDEA sla je de controle over met
`./gradlew build -x checkFormat`.

Wil je de codestijl wijzigen, exporteer die dan vanuit IntelliJ IDEA naar dat bestand, als *IntelliJ IDEA code style XML*.
Voor dezelfde opmaak in de IDE importeer je het bestand daar. Beide staan in de instellingen, onder *Editor* > *Code Style*.

## Structuur

- `core`: alles behalve de commando's, zodat er later een GUI op gebouwd kan worden. De packages, onder `repetitor.core`:
  - `config`: de instellingen voor een partituur (`Config`, gelezen door `ConfigFiles`) en voor het programma (`Settings`).
  - `score`: de partituur lezen (`Score`), met daarin de muziek (`ScoreXml`) en de mixerinstellingen (`AudioSettings`).
  - `edit`: een kopie van de partituur wijzigen: het beatspoor en de meespelende piano (`BeatTrack`, `PlayAlongPianoTrack`),
    extra maten (`LeadMeasures`), `Tempo`, `Dynamics` en `Fragment`.
  - `musescore`: MuseScore vinden en aanroepen (`MuseScoreFinder`, `MuseScore`), de instellingen en de SoundFonts
    ervan.
  - `planning`: bepalen welke bestanden welke mix krijgen (`PracticeFilePlanner`), en het instellingenbestand dat `init` schrijft
    (`ScoreConfigFile`).
  - `render`: de bestanden maken (`Renderer`) en de gebruikte instellingen bewaren (`RenderRecord`).
- `cli`: de commando's (Clikt), elk in een eigen bestand.

### Documentatie van de code

[Dokka]({{ dokka_url }}){:target=_blank} maakt webpagina's van het commentaar in de code:

```bash
# In build/dokka/html/index.html
./gradlew dokkaGenerate
```

`mkdocs build` en `mkdocs serve` (zie [Documentatie](#documentatie)) kopiëren deze pagina's naar de website, in `/api`, met een
link in het menu. Heb je ze niet gemaakt, dan wordt de website zonder deze pagina's gebouwd. Ze zijn in het Engels en hebben een
eigen zoekvak.

De beschrijvingen van de packages staan in `core/packages.md` en `cli/packages.md`, elk met een titel.
`./gradlew build` stopt als er bij een package een beschrijving ontbreekt, of als er een is voor een package die niet bestaat.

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

Afbeeldingen en andere bestanden die in beide talen hetzelfde zijn, staan in `docs/resources`; op een pagina is de link
`../resources/Naam.png`. `docs-theme/hooks.py` zorgt dat dat ook in de vertalingen werkt.

GitHub Actions (`.github/workflows/docs.yml`) controleert bij elke pull request of de documentatie zonder waarschuwingen
gebouwd kan worden, dus ook of de links tussen de pagina's kloppen. Ook de documentatie van de code wordt dan gemaakt. Na elke
push naar `master` wordt de website gepubliceerd op <{{ site_url }}>{:target=_blank}.
