repetitor (Kotlin-prototype)
============================

Maakt oefenbestanden (MP3) voor elke koorpartij, rechtstreeks vanuit een MuseScore 4-partituur (`.mscz`).
Er is geen MIDI, Fluidsynth of FFmpeg meer nodig: alleen MuseScore Studio 4 en Java 21.

## Hoe het werkt

Een `.mscz` is een zip met daarin `audiosettings.json`: de mixer van MuseScore. Per oefenbestand maakt
repetitor een tijdelijke kopie van de partituur met een aangepaste mixer: de eigen partij luid, de andere stemmen
zachter en eventueel links/rechts gezet. Daarna exporteert MuseScore alle kopieën in één keer naar MP3 (`-j job.json`).
De niveaus zijn **relatief** ten opzichte van de mixer in de partituur. Balanceer de stemmen dus eerst in MuseScore.
Solo-standen in de partituur worden genegeerd.

Stemmen worden herkend aan het instrument (alles wat in MuseScore een `voice.*`-instrument is). Andere partijen
(piano, wood blocks) gelden als begeleiding.

## Bouwen

```shell
./gradlew installDist        # -> cli/build/install/repetitor/bin/repetitor
./gradlew test
```

## Gebruik

```shell
repetitor config                      # waar staan de instellingen, welke MuseScore wordt gebruikt
repetitor config --init               # schrijf settings.yml en score-defaults.yml met de standaardwaarden
repetitor info Stuk.mscz              # partijen, rol, label, huidige mixer
repetitor init Stuk.mscz              # schrijf Stuk.repetitor.yml met de gevonden partijen en labels
repetitor render Stuk.mscz uit/       # per stem een MP3 + SATB
repetitor render Stuk.mscz            # naar de outputDir uit settings.yml (anders de huidige directory)
repetitor render Stuk.mscz uit/ -p S1,A --pan 0.6 --minus-one -b 192
repetitor render Stuk.mscz uit/ -p tutti  # alleen het bestand met alle stemmen (ook: -p SATB)
repetitor render -n Stuk.mscz uit/    # alleen tonen wat er gemaakt zou worden
repetitor render --beat Stuk.mscz uit/  # met een beatspoor (zie hieronder)
repetitor render --piano Stuk.mscz uit/ # met een piano die de eigen stem meespeelt
repetitor render --score-sounds Stuk.mscz uit/  # klanken uit de partituur, niet uit de instellingen
repetitor render --others cap Stuk.mscz uit/    # andere stemmen nooit harder dan de eigen stem
```

## Instellingen

In `~/.config/repetitor/` staan twee bestanden:

- `settings.yml`: instellingen van repetitor zelf: waar MuseScore staat (`musescore`), de projectdirectory met de
  partituren (`projectDir`) en de directory voor de MP3's (`outputDir`). Geef je bij `render` geen OUTPUT_DIR op,
  dan gaan de bestanden naar `outputDir`; een relatief pad daarin geldt ten opzichte van `projectDir`. `~` mag.
  Elke bestandsnaam begint met de naam van de partituur, dus één directory voor alle stukken gaat goed.
  `historyDir` is de map voor eerdere `render.yml`'s (zie hieronder); een relatief pad geldt ten opzichte van
  `projectDir`, of zonder `projectDir` ten opzichte van de map van de partituur.
- `score-defaults.yml`: de standaardwaarden voor elke partituur (mix, dynamiek, klanken, secties, ...). Heette eerder
  `config.yml`; zolang `score-defaults.yml` niet bestaat, wordt `config.yml` nog gelezen.

```yaml
# settings.yml
projectDir: ~/Koor
outputDir: mp3          # -> ~/Koor/mp3
historyDir: _history    # -> ~/Koor/_history; standaard history/ naast elke partituur
```

De instellingen voor een partituur worden gelaagd: ingebouwde standaardwaarden < `score-defaults.yml` <
`Stuk.repetitor.yml` naast de partituur < opties op de commandoregel.

## Gebruikte instellingen en history

Na een geslaagde `render` schrijft repetitor `Stuk.render.yml` naast de partituur: de instellingen waarmee gerenderd
is, na alle lagen en opties op de commandoregel, met alle waarden ingevuld en alleen voor de partijen van dit stuk.
Het formaat is dat van `Stuk.repetitor.yml`: hernoem het bestand om verder te gaan vanaf de laatste render. Tot dan
wordt het **niet** gelezen. Bovenaan staan als commentaar de datum, de opdrachtregel (met wat geen instelling is, zoals
`-p` en `--minus-one`), de versies, een hash van de partituur, de output directory en de gemaakte bestanden.

Stond er al een `Stuk.render.yml` met andere instellingen, dan gaat die eerst naar de history: `history/` naast de partituur,
of `historyDir` uit `settings.yml`. De naam is `Stuk-2026-12-16_213005.render.yml` (de tijd van die render). Render je opnieuw met dezelfde instellingen,
dan komt er niets bij in de history. De history bewaart instellingen, niet de MP3's: die worden overschreven.
Bij `-n` wordt niets geschreven.

## Klank per stem

Per partij kun je een klank kiezen: een General MIDI-naam ("Voice Oohs", "Choir Aahs", "Cello", ...) of een nummer
van 0 tot 127. Standaard krijgen de vrouwenstemmen "Voice Oohs" en de mannenstemmen "Choir Aahs", zoals in de oude
Python-versie. Een instelling gaat boven de klank die in de mixer van MuseScore gekozen is.

```yaml
sounds:
  Tenor: score      # de klank uit de partituur houden
  Bass: Cello
```

Met `repetitor render --score-sounds` gebruik je voor één run alle klanken uit de partituur. `repetitor info` laat per
partij zien welke klank wordt gebruikt en wat er in de partituur staat. Dit werkt alleen met het klankprofiel
"MuseScore Basic"; sporen die Muse Sounds gebruiken blijven zoals ze zijn.

## Secties

Zijn de sopranen gesplitst (Soprano en Mezzo-soprano), dan klinkt de sopraansectie samen harder dan een ongesplitste
sectie: gemeten in MuseScore +4,4 dB voor twee partijen die grotendeels unisono zingen (+5,3 dB bij volledig unisono,
theoretisch +3 dB bij verschillende noten). Daarom deelt elke stem in een sectie, en heeft elke sectie een grootte:

```yaml
sections:
  sopranos:
    size: 12          # aantal zangers of percentage; alleen de verhouding telt
    voices:
      - "Soprano"
      - "Mezzo-soprano"
  altos:
    size: 8
    voices:
      - "Alto"
```

- Een stem krijgt 10·log10(grootte / aantal stemmen in de sectie) dB, ten opzichte van de gemiddelde grootte van de
  secties in het stuk. Met gelijke groottes krijgen twee stemmen in één sectie elk −3 dB.
- De geoefende stem zelf blijft op `focusDb`; de secties bepalen de balans van de andere stemmen en van het bestand met
  alle stemmen. Ze komen bovenop het volume in de mixer van de partituur.
- Elke stem moet in precies één sectie staan, en `size` is verplicht; anders stopt `render` met een melding.
  Standaard zijn er vier secties van grootte 1 (sopranos, altos, tenors, basses) met de gebruikelijke namen.
- `sections` in `Stuk.repetitor.yml` vervangt de globale lijst helemaal. `repetitor init` zet de secties van de
  partituur in het bestand, en maakt voor een stem die nog nergens in staat een eigen sectie.
- `repetitor info` toont per stem de sectie en het volume dat daaruit volgt.

## Dynamiek

MuseScore speelt de dynamiek van de partituur (pp ... ff) gewoon mee, ook in de oefenbestanden. Gemeten met
MuseScore Basic scheelt pp tegen ff ongeveer 25 dB: pp −18, p −10, mp −5, f +4, ff +7 dB ten opzichte van mf.
Zonder dynamiekteken klinkt een stem als mp. De andere stemmen staan standaard 16 dB zachter, dus zingt de eigen stem
p terwijl een andere f zingt, dan springt hij er nauwelijks meer uit. `repetitor info` en `repetitor render -n`
laten zien waar dat gebeurt (twee niveaus of meer verschil).

MuseScore 4 gebruikt alleen het teken zelf; de velocity die in een dynamiekteken staat, negeert het. repetitor werkt
daarom met de tekens, in de tijdelijke kopie. Alles staat standaard uit; per stuk of per run aan te zetten:

| Instelling (`dynamics:`) | Optie bij `render` | Wat het doet |
|---|---|---|
| `range: p-f` | `--dynamics-range p-f` | zachtere tekens worden p, hardere f (alle partijen) |
| `others: follow` | `--others follow` | de andere stemmen krijgen de dynamiek van de eigen stem |
| `others: cap` | `--others cap` | de andere stemmen houden hun eigen dynamiek, maar nooit harder dan de eigen stem |
| `capLevels: 1` | `--cap-levels 1` | bij `cap`: zoveel niveaus harder mag wel |
| `piano: steady` | `--piano-steady` | de meespelende piano speelt altijd mf |
| `tutti: same` | `--tutti-dynamics same` | `range` ook in het bestand met alle stemmen en de minus-one-bestanden |

`follow` en `cap` gelden alleen in de bestanden per stem; het bestand met alle stemmen klinkt zoals geschreven.
Bij `cap` vervalt een crescendo van een andere stem dat boven de grens zou uitkomen. De waarschuwingen kijken naar de
tekens in volgorde van de partituur, zonder rusten en herhalingen mee te tellen.

## Meespelende piano

Met `--piano` (of `piano: enabled: true` in de instellingen) speelt in elk oefenbestand een piano de eigen stem mee:
in het basbestand speelt de piano de bas. repetitor kopieert daarvoor in de tijdelijke kopie de noten van elke stem
naar een eigen pianopartij ("Piano: Bass"), met dynamiek, bogen en overbindingen, maar zonder tekst, akkoordsymbolen,
tempo en herhalingen (die staan al in de partituur). De piano staat aan dezelfde kant als de stem bij `--pan`.
In het bestand met alle stemmen en in de `--minus-one`-bestanden speelt geen piano. Het volume stel je in met
`--piano-db` of `mix: pianoDb:` (standaard −6 dB).

## Beatspoor

Met `--beat` (of `beat: enabled: true` in de instellingen) voegt repetitor aan de tijdelijke kopie van de partituur
een wood-blockpartij toe die elke tel tikt: hoog met accent op de 1, laag met accent op de andere hoofdtellen
(de 3 in 4/4, de 4 in 6/8) en laag op de rest. Maten en maatsoorten komen uit de partituur; MuseScore speelt
herhalingen en tempowisselingen gewoon mee. Een opmaat tikt de laatste tellen; twee korte maten die samen één maat
vormen (bijvoorbeeld 5/8 + 1/8 rond een herhaalteken) tellen door. `repetitor info` laat het patroon per maatsoort zien.

Heeft de partituur al een eigen wood-blockpartij, dan wordt er geen beatspoor toegevoegd. Zet die partij onder `skip:`
om toch het gegenereerde beatspoor te gebruiken. De groepering is per maatsoort in te stellen:

```yaml
beat:
  enabled: true
  groups:
    "7/8": "3+2+2"
    "12/8": "6+6"
mix:
  beatDb: -3.0
```

De metronoom van MuseScore is hiervoor niet geschikt: die accentueert alleen de 1. Staat hij aan in MuseScore, dan
zou hij in elke export meeklinken (het is een instelling van het programma, niet van de partituur). Op Linux start
repetitor MuseScore daarom met een tijdelijke kopie van de MuseScore-instellingen waarin de metronoom uit staat; je
eigen instellingen blijven ongewijzigd. Op Windows en macOS waarschuwt repetitor alleen.

## Structuur

- `core`: partituur lezen (`Score`), bepalen welke bestanden met welke mix (`PracticePlanner`), instellingen
  (`Config`), beatspoor en meespelende piano maken (`BeatTrack`, `PianoTrack`, met `ScoreEdit`), dynamiek (`Dynamics`), MuseScore zoeken en aanroepen (`MuseScore`, `Renderer`). Hierop kan later een GUI worden gebouwd.
- `cli`: de commando's (Clikt).
