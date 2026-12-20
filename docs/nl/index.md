# repetitor

Maakt oefenbestanden (MP3) voor elke koorpartij, rechtstreeks vanuit een MuseScore 4-partituur (`.mscz`).
Er is geen MIDI, Fluidsynth of FFmpeg meer nodig: alleen MuseScore Studio 4. Zie [Installatie](installation.md) en
[Gebruik](usage.md) om te beginnen.

## Hoe het werkt

Een `.mscz` is een zip met daarin `audiosettings.json`: de mixer van MuseScore. Per oefenbestand maakt
repetitor een tijdelijke kopie van de partituur met een aangepaste mixer: de eigen partij luid, de andere stemmen
zachter en eventueel links/rechts gezet. Daarna exporteert MuseScore alle kopieën in één keer naar MP3 (`-j job.json`).
De niveaus zijn **relatief** ten opzichte van de mixer in de partituur. Balanceer de stemmen dus eerst in MuseScore.
Solo-standen in de partituur worden genegeerd.

Stemmen worden herkend aan het instrument (alles wat in MuseScore een `voice.*`-instrument is). Andere partijen
(piano, wood blocks) gelden als begeleiding.
