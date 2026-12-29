# repetitor

`repetitor` maakt oefenbestanden voor koorzangers. Je geeft het een partituur uit
[MuseScore Studio 4]({{ musescore_url }}){:target=_blank}, en krijgt voor elke stem een MP3 waarin die stem er duidelijk uitspringt
en de andere stemmen zachter meeklinken. Zo leer je je eigen partij, terwijl je hoort hoe die in het geheel past. Daarnaast
maakt `repetitor` een tutti-bestand, met alle stemmen in balans.

Als het oefenen daarom vraagt, kan `repetitor` ook:

- bestanden in een lager (of hoger) tempo maken, met dezelfde toonhoogte;
- lastige passages, of de liedjes van een medley, als aparte bestanden maken;
- een tikkende tel toevoegen, en extra maten vooraf om in te komen;
- een piano de eigen stem laten meespelen;
- de balans, de klank en de dynamiek van de stemmen aanpassen.

De partituur zelf verandert daarbij niet. Je legt de instellingen één keer vast, voor alle stukken of per stuk. Wijzigt de
partituur, dan maak je met één opdracht alle bestanden opnieuw.

`repetitor` is een programma voor de commandoregel, voor Linux, Windows en macOS. MuseScore verzorgt het geluid en moet dus
geïnstalleerd zijn. Begin bij [Installatie](installation.md) en [Stap voor stap](tutorial.md); de opdrachten staan bij
[Gebruik](usage.md).

## Hoe het werkt

Een `.mscz` is een zip met daarin `audiosettings.json`: de mixer van MuseScore. Per oefenbestand maakt
`repetitor` een tijdelijke kopie van de partituur met een aangepaste mixer: de eigen partij luid, de andere stemmen
zachter en eventueel links/rechts gezet. Daarna exporteert MuseScore alle kopieën in één keer naar MP3 (`-j job.json`).
De niveaus zijn **relatief** ten opzichte van de mixer in de partituur. Balanceer de stemmen dus eerst in MuseScore.
Solo-standen in de partituur worden genegeerd.

Stemmen worden herkend aan het instrument (alles wat in MuseScore een `voice.*`-instrument is). Andere partijen
(piano, wood blocks) gelden als begeleiding.

!!! note "Over deze documentatie"
    Deze documentatie is grotendeels met AI gemaakt. Klopt er iets niet of is iets onduidelijk, meld het dan
    op [GitHub]({{ issues_url }}){:target=_blank}.
