# Piano en beatspoor

## Meespelende piano

Met `part: piano: yes` in de instellingen, de standaard, speelt in elk oefenbestand een piano de eigen stem mee:
in het basbestand speelt de piano de bas. `repetitor` kopieert daarvoor in de tijdelijke kopie de noten van elke stem
naar een eigen pianopartij ("Piano: Bass"), met dynamiek, bogen en overbindingen, maar zonder tekst, akkoordsymbolen,
tempo en herhalingen (die staan al in de partituur). De piano staat aan dezelfde kant als de stem bij `--pan`.
In het tutti-bestand speelt geen piano. `part: piano: no` of `--no-piano` zet hem uit. Het volume stel je in met `--piano-db` of `part: mix: pianoDb:`
(standaard +6 dB).

## Beatspoor

Met `part: beat: yes` en/of `tutti: beat: yes` in de instellingen, allebei de standaard, voegt `repetitor` aan de tijdelijke kopie van de partituur
een wood-blockpartij toe die elke tel tikt: hoog met accent op de 1, laag met accent op de andere hoofdtellen
(de 3 in 4/4, de 4 in 6/8) en laag op de rest. Maten en maatsoorten komen uit de partituur; MuseScore speelt
herhalingen en tempowisselingen gewoon mee. Een opmaat tikt de laatste tellen; twee korte maten die samen één maat
vormen (bijvoorbeeld 5/8 + 1/8 rond een herhaalteken) tellen door. `repetitor info` laat het patroon per maatsoort zien.
`no` zet het uit; voor de partijbestanden kan dat ook met `--no-beat`.

Heeft de partituur al een eigen wood-blockpartij, dan wordt er geen beatspoor toegevoegd. Zet die partij onder `skip:`
om toch het gegenereerde beatspoor te gebruiken. De groepering is per maatsoort in te stellen:

```yaml
part:
  beat: yes
  mix:
    beatDb: -3.0
tutti:
  beat: no
beat:
  groups:
    "7/8": "3+2+2"
    "12/8": "6+6"
```

De metronoom van MuseScore is hiervoor niet geschikt: die accentueert alleen de 1. Staat hij aan in MuseScore, dan
zou hij in elke export meeklinken (het is een instelling van het programma, niet van de partituur). Op Linux start
`repetitor` MuseScore daarom met een tijdelijke kopie van de MuseScore-instellingen waarin de metronoom uit staat; je
eigen instellingen blijven ongewijzigd. Op Windows en macOS waarschuwt `repetitor` alleen.
