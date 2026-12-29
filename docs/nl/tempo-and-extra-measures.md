# Tempo en extra maten

## Tempo

Met `speeds` maak je elk bestand in een of meer tempo's, als percentage van het tempo in de partituur. De toonhoogte
blijft gelijk. `part:` en `tutti:` hebben elk hun eigen lijst:

```yaml
part:
  speeds: [100%, 75%]   # Stuk-S1.mp3 en Stuk-S1_75pc.mp3, en zo voor elke stem
tutti:
  speeds: [100%]        # alleen Stuk-TUTTI.mp3; weglaten mag ook
```

| Instelling of onderwerp | Uitleg |
|---|---|
| Snelheid | Een percentage (`75%`) of een fractie (`0.75`, `1.5`), van 10% tot en met 400%. |
| `speeds` | Een lijst vervangt die uit de vorige laag helemaal. Zonder `speeds` geldt de vorige laag; standaard is dat 100%. |
| Opties bij `render` | `--speed` vervangt beide lijsten, `--part-speed` alleen die van de partijbestanden en `--tutti-speed` alleen die van het tutti-bestand. Alle drie mag je herhalen. `--speed 75% --tutti-speed 100%` geeft de partijen op 75% en het tutti-bestand op 100%. |
| Wat er met het tempo meegaat | `repetitor` past in de tijdelijke kopie de tempotekens aan, en de pauzes bij ademtekens en sectie-einden. Ritenuto's en fermates gaan vanzelf mee, net als het beatspoor en de meespelende piano. |

## Extra maten voor en na het stuk

Met `leadInMeasures` begint een bestand met een of meer extra maten, zodat je je kunt voorbereiden. Met
`leadOutMeasures` komen er maten achter het stuk, handig als je speler op herhalen staat. `part:` en `tutti:` hebben
elk hun eigen aantallen; standaard zijn ze 0:

```yaml
part:
  leadInMeasures: 1
  leadOutMeasures: 1
  beat: yes
```

| Instelling of onderwerp | Uitleg |
|---|---|
| Beatspoor | Met een [beatspoor](piano-and-beat.md#beatspoor) tikken de extra maten mee. Zonder beatspoor zijn ze stil, ook als de partituur een eigen wood-blockpartij heeft. |
| Maatsoort en tempo | Vooraan gelden die van het begin van het stuk, achteraan die van het einde. |
| Opmaat | Die wordt eerst aangevuld tot een volledige maat; die aanvulling telt niet mee. Met `leadInMeasures: 1` en een opmaat van 1 tel in 4/4 hoor je dus 4 tellen, dan 3 tellen, en dan de opmaat. |
| Onvolledige laatste maat | Die wordt bij `leadOutMeasures` net zo aangevuld. |
| `fillIncompleteMeasures: auto` | Een maat wordt alleen aangevuld aan de kant waar extra maten komen. |
| `fillIncompleteMeasures: always` | De standaard: maten worden altijd aangevuld, dus ook bij 0 extra maten: je hoort dan alleen 3 tellen en de opmaat. Begin en einde worden allebei aangevuld, zodat de telling bij herhaald afspelen doorloopt. |
| Herhalingen en sprongen | Herhalingen en D.C. gaan terug naar het echte begin, niet naar de extra maten. Na een *al Fine* klinken de maten achteraan ook. |
| Opties bij `render` | `--part-lead-in-measures`, `--part-lead-out-measures`, `--tutti-lead-in-measures`, `--tutti-lead-out-measures`, `--part-fill-incomplete-measures` en `--tutti-fill-incomplete-measures`. |
