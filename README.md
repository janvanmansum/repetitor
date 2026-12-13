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
repetitor config                      # waar staat de globale config, welke MuseScore wordt gebruikt
repetitor config --init               # schrijf een globale config met de standaardwaarden
repetitor info Stuk.mscz              # partijen, rol, label, huidige mixer
repetitor init Stuk.mscz              # schrijf Stuk.repetitor.yml met de gevonden partijen en labels
repetitor render Stuk.mscz uit/       # per stem een MP3 + SATB
repetitor render Stuk.mscz uit/ -p S1,A --pan 0.6 --minus-one -b 192
repetitor render -n Stuk.mscz uit/    # alleen tonen wat er gemaakt zou worden
```

Instellingen worden gelaagd: ingebouwde standaardwaarden < globale config (`~/.config/repetitor/config.yml`) <
`Stuk.repetitor.yml` naast de partituur < opties op de commandoregel.

## Structuur

- `core`: partituur lezen (`Score`), bepalen welke bestanden met welke mix (`PracticePlanner`), instellingen
  (`Config`), MuseScore zoeken en aanroepen (`MuseScore`, `Renderer`). Hierop kan later een GUI worden gebouwd.
- `cli`: de commando's (Clikt).
