# Partijbestanden en tutti-bestand

`render` maakt per stem een **partijbestand** (`Stuk-S1.mp3`: die stem harder dan de andere) en een **tutti-bestand**
met alle stemmen (`Stuk-TUTTI.mp3`). Wat alleen voor de partijbestanden geldt, staat in het
[instellingenbestand van de partituur](settings.md#instellingenbestand-van-een-partituur) en in `score-defaults.yml` onder
`part:`, en wat alleen voor het tutti-bestand geldt onder `tutti:`. Dit zijn alle instellingen daar, met hun
standaardwaarden:

```yaml
part:
  speeds: [100%]                # zie "Tempo en extra maten"
  leadInMeasures: 0             # zie "Tempo en extra maten"
  leadOutMeasures: 0            # zie "Tempo en extra maten"
  fillIncompleteMeasures: auto  # auto | always; zie "Tempo en extra maten"
  soundProfile: score           # zie "Klank en balans"
  mix:
    focusDb: 0.0                # de eigen stem
    otherVoicesDb: -16.0        # de andere stemmen
    accompanimentDb: -3.0       # de begeleiding uit de partituur (piano, wood blocks, ...)
    pan: 0.0                    # 0..1: de eigen stem links, de andere rechts
    beatDb: -3.0                # het beatspoor
    pianoDb: -6.0               # de meespelende piano
  dynamics:
    range: written              # of bijvoorbeeld p-f
    others: written             # written | follow | cap
    capLevels: 0                # bij cap: hoeveel niveaus harder de andere mogen zijn
    highNotes:                  # de andere stemmen zachter waar ze hoog zingen
      from: none                # of bijvoorbeeld B4
      lowerBy: 2                # hoeveel niveaus zachter
      notBelow: mp              # maar niet zachter dan dit
    piano: written              # written | steady
  piano: no                     # meespelende piano
  beat: no                      # beatspoor
tutti:
  speeds: [100%]                # zie part hierboven
  leadInMeasures: 0             # zie part hierboven
  leadOutMeasures: 0            # zie part hierboven
  fillIncompleteMeasures: auto  # zie part hierboven
  soundProfile: score           # zie part hierboven
  mix:
    accompanimentDb: 0.0        # de begeleiding; standaard zoals in de partituur
    beatDb: -3.0                # zie part hierboven
  dynamics:
    range: written              # zie part hierboven
  beat: no                      # zie part hierboven
```

In het tutti-bestand staan de stemmen zoals in de mixer van de partituur, alleen gecorrigeerd voor de secties; er
speelt geen meespelende piano. De opties van `render` voor niveaus, dynamiek, piano en beat (`--focus-db`,
`--accompaniment-db`, `--dynamics-range`, `--piano`, `--beat`, ...) gelden voor de partijbestanden; het tutti-bestand
stel je in onder `tutti:`. Alleen `--speed` en `--sound-profile` gelden voor allebei.
