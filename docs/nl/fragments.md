# Fragmenten

Met `fragments` in `Stuk.repetitor.yml` krijgt een deel van de partituur eigen bestanden: een lastig stuk in een lager
tempo, of de liedjes van een medley. Niet te verwarren met `sections`, de secties van het koor.

```yaml
wholeScore: yes            # ook het hele stuk exporteren (standaard)
fragments:
  - name: "Medley in love" # -> Stuk-Medley in love-S1.mp3, ...
    startMeasure: 1
    endMeasure: 16
    endBeforeBeat: 4       # tel 4 is de opmaat van het volgende liedje
    leadInMeasures: 1
    leadOutMeasures: 1
  - name: "Trouble in Paradise"
    startMeasure: 16
    startBeat: 4
  - name: "Lastig stuk"
    startMeasure: 40
    endMeasure: 47
    heldNotesAtStart: play
    onlyFor: [T1, T2]      # alleen deze bestanden
    part:
      speeds: [100%, 75%]
      beat: yes
      mix:
        otherVoicesDb: -20.0
```

- Zonder `startMeasure` begint een fragment bij het begin van de partituur, zonder `endMeasure` loopt het tot het
  einde. Fragmenten mogen overlappen.
- `startBeat` is de tel waarop het fragment begint, `endBeforeBeat` de eerste tel die er niet meer bij hoort. Tellen
  volgen de maatsoort (6/8 heeft er 6); `4.5` is halverwege tel 4. In een opmaat tellen ze als in een volle maat: een
  opmaat van 1 tel in 4/4 is tel 4.
- Maatnummers zijn die van MuseScore. Begint de nummering na een sectie-einde opnieuw, dan kan een nummer dubbel
  voorkomen; `repetitor` meldt dat. Zet dan in MuseScore bij het sectie-einde het opnieuw nummeren uit.
- `part:` en `tutti:` mogen alles bevatten wat ook bovenaan onder `part:` en `tutti:` mag. Wat er niet staat, komt uit
  de instellingen van het stuk. `speeds`, `leadInMeasures`, `leadOutMeasures` en `fillIncompleteMeasures` mogen ook
  direct in het fragment staan, voor allebei; `part:` en `tutti:` gaan voor. Opties bij `render` gaan boven alles.
- Met `onlyFor` krijgt een fragment alleen de genoemde bestanden: labels of namen van partijen, en `TUTTI` voor het
  tutti-bestand (dus `[A, TUTTI]`, of `[TUTTI]` voor alleen dat). Zonder `onlyFor` zijn het ze allemaal. De andere
  stemmen klinken gewoon mee. `-p`, `--parts-only` en `--tutti-only` beperken dit verder: `-p S1` slaat fragmenten over
  die niet voor S1 zijn. Noem je het fragment zelf, zoals in `--fragment "Lastig stuk" -p S1`, dan gaan `-p` en
  `--tutti-only` boven `onlyFor`.
- Een fragment dat halverwege een maat begint of eindigt, krijgt daar een kortere maat, net als bij een opmaat. Met
  extra maten wordt die aangevuld (zie [Extra maten](tempo-and-extra-measures.md#extra-maten-voor-en-na-het-stuk)).
- `heldNotesAtStart` gaat over noten die vóór het begin zijn ingezet en dan nog klinken: `omit` (de standaard) laat ze
  weg, `play` slaat ze bij het begin opnieuw aan. Een noot die over het einde heen loopt, wordt afgekapt.
- Toonsoort, maatsoort, tempo en dynamiek van vóór het begin blijven gelden. Een crescendo of ritenuto dat maar deels
  in het fragment valt, vervalt. Herhalingen en sprongen (D.C., D.S.) blijven alleen als ze er helemaal in vallen.
  Als het fragment daardoor anders kan klinken dan in het hele stuk, waarschuwt `repetitor`.
- Een fragment kan niet midden in een triool (of andere antimetrische figuur) beginnen of eindigen.

## Stemmen die ergens anders beginnen of eindigen

In een medley houdt soms één stem de laatste noot nog aan terwijl de andere al aan het volgende liedje zijn begonnen.
Met `overrides` krijgen sommige stemmen een eigen begin of einde:

```yaml
fragments:
  - name: "Liedje 1"
    startMeasure: 1
    endMeasure: 16
    endBeforeBeat: 4
    overrides:
      - voices: [basses]   # een sectie, een label of de naam van een partij
        endMeasure: 17
        endBeforeBeat: 3
  - name: "Liedje 2"
    startMeasure: 16
    startBeat: 4
    overrides:
      - voices: [basses]
        startMeasure: 17
        startBeat: 3
      - voices: [A2]
        skip: yes          # doet in dit liedje niet mee
```

- Het fragment loopt in al zijn bestanden van het vroegste begin tot het laatste einde van de partijen die niet worden
  overgeslagen. Buiten haar eigen bereik is een partij stil. Partijen zonder override, ook de begeleiding, volgen het
  fragment.
- `voices` bevat labels, namen van partijen (ook van begeleiding, zoals `"Piano"`) of namen van `sections`. Is een naam
  allebei, dan is het label of de partij bedoeld. Een partij mag maar in één override van een fragment staan.
- `startMeasure` en `startBeat` horen bij elkaar, en `endMeasure` en `endBeforeBeat` ook. Een override met alleen
  `endMeasure: 17` loopt tot het einde van maat 17, ook als het fragment een `endBeforeBeat` heeft. Zonder
  `startMeasure` of `endMeasure` geldt het begin of einde van het fragment.
- `heldNotesAtStart` mag ook in een override staan; het geldt dan bij het begin van die stemmen.
- Met `skip: yes` is een stem in het hele fragment stil en krijgt ze er geen eigen bestand van.
- Een meespelende piano volgt zijn stem. Het beatspoor, het tempo en de extra maten volgen het hele fragment.
- Stemmen die in de partituur één partij zijn, op dezelfde balk, kunnen geen verschillend begin of einde hebben.
