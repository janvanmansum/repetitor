# Fragmenten

Met `fragments` in `Stuk.repetitor.yml` krijgt een deel van de partituur eigen bestanden: een lastig stuk in een lager
tempo, of de liedjes van een medley. Niet te verwarren met `sections`, de secties van het koor.

```yaml
wholeScore: yes            # ook het hele stuk exporteren (standaard)
fragments:
  - name: "Medley_in_love" # -> Stuk-Medley_in_love-S1.mp3, ...
    startMeasure: 1
    endMeasure: 16
    endBeforeBeat: 4       # tel 4 is de opmaat van het volgende liedje
    leadInMeasures: 1
    leadOutMeasures: 1
  - name: "Trouble_in_Paradise"
    startMeasure: 16
    startBeat: 4
  - name: "Lastig_stuk"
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

| Instelling of onderwerp | Uitleg |
|---|---|
| `startMeasure`, `endMeasure` | De eerste en de laatste maat. Zonder `startMeasure` begint een fragment bij het begin van de partituur, zonder `endMeasure` loopt het tot het einde. Fragmenten mogen overlappen. |
| `startBeat`, `endBeforeBeat` | De tel waarop het fragment begint, en de eerste tel die er niet meer bij hoort. Tellen volgen de maatsoort (6/8 heeft er 6); `4.5` is halverwege tel 4. In een opmaat tellen ze als in een volle maat: een opmaat van 1 tel in 4/4 is tel 4. |
| Maatnummers | Die van MuseScore. Begint de nummering na een sectie-einde opnieuw, dan kan een nummer dubbel voorkomen; `repetitor` meldt dat. Zet dan in MuseScore bij het sectie-einde het opnieuw nummeren uit. |
| `part`, `tutti` | Alles wat ook bovenaan onder `part:` en `tutti:` mag. Wat er niet staat, komt uit de instellingen van het stuk. Opties bij `render` gaan boven alles. |
| `speeds`, `leadInMeasures`, `leadOutMeasures`, `fillIncompleteMeasures` | Mogen ook direct in het fragment staan, voor `part:` en `tutti:` allebei; wat onder `part:` en `tutti:` staat, gaat voor. |
| `onlyFor` | De enige bestanden die het fragment krijgt: labels of namen van partijen, en `TUTTI` voor het tutti-bestand (dus `[A, TUTTI]`, of `[TUTTI]` voor alleen dat). Zonder `onlyFor` zijn het ze allemaal. De andere stemmen klinken gewoon mee. |
| `-p`, `--parts-only`, `--tutti-only` | Deze opties beperken de bestanden verder: `-p S1` slaat fragmenten over die niet voor S1 zijn. Noem je het fragment zelf, zoals in `--fragment "Lastig_stuk" -p S1`, dan gaan `-p` en `--tutti-only` boven `onlyFor`. |
| `heldNotesAtStart` | Wat er gebeurt met noten die vóór het begin zijn ingezet en dan nog klinken: `omit` (de standaard) laat ze weg, `play` slaat ze bij het begin opnieuw aan. Een noot die over het einde heen loopt, wordt afgekapt. |
| Begin of einde halverwege een maat | Het fragment krijgt daar een kortere maat, net als bij een opmaat. Met extra maten wordt die aangevuld (zie [Extra maten](tempo-and-extra-measures.md#extra-maten-voor-en-na-het-stuk)). |
| Toonsoort, maatsoort, tempo en dynamiek | Die van vóór het begin blijven gelden. Een crescendo of ritenuto dat maar deels in het fragment valt, vervalt. |
| Herhalingen en sprongen (D.C., D.S.) | Blijven alleen als ze helemaal in het fragment vallen. |
| Waarschuwingen | Als het fragment door een vervallen crescendo, ritenuto, herhaling of sprong anders kan klinken dan in het hele stuk, waarschuwt `repetitor`. |
| Triolen en andere antimetrische figuren | Een fragment kan er niet midden in beginnen of eindigen. |

## Stemmen die ergens anders beginnen of eindigen

In een medley houdt soms één stem de laatste noot nog aan terwijl de andere al aan het volgende liedje zijn begonnen.
Met `overrides` krijgen sommige stemmen een eigen begin of einde:

```yaml
fragments:
  - name: "Liedje_1"
    startMeasure: 1
    endMeasure: 16
    endBeforeBeat: 4
    overrides:
      - voices: [basses]   # een sectie, een label of de naam van een partij
        endMeasure: 17
        endBeforeBeat: 3
  - name: "Liedje_2"
    startMeasure: 16
    startBeat: 4
    overrides:
      - voices: [basses]
        startMeasure: 17
        startBeat: 3
      - voices: [A2]
        skip: yes          # doet in dit liedje niet mee
```

| Instelling of onderwerp | Uitleg |
|---|---|
| Lengte van het fragment | Het loopt in al zijn bestanden van het vroegste begin tot het laatste einde van de partijen die niet worden overgeslagen. Buiten haar eigen bereik is een partij stil. Partijen zonder override, ook de begeleiding, volgen het fragment. |
| `voices` | Labels, namen van partijen (ook van begeleiding, zoals `"Piano"`) of namen van `sections`. Is een naam allebei, dan is het label of de partij bedoeld. Een partij mag maar in één override van een fragment staan. |
| `startMeasure`, `startBeat`, `endMeasure`, `endBeforeBeat` | `startMeasure` en `startBeat` horen bij elkaar, en `endMeasure` en `endBeforeBeat` ook. Een override met alleen `endMeasure: 17` loopt tot het einde van maat 17, ook als het fragment een `endBeforeBeat` heeft. Zonder `startMeasure` of `endMeasure` geldt het begin of einde van het fragment. |
| `heldNotesAtStart` | Zoals bij een fragment, maar dan bij het begin van die stemmen. |
| `skip: yes` | De stem is in het hele fragment stil en krijgt er geen eigen bestand van. |
| Meespelende piano, beatspoor, tempo, extra maten | Een meespelende piano volgt zijn stem. Het beatspoor, het tempo en de extra maten volgen het hele fragment. |
| Stemmen op dezelfde balk | Als ze in de partituur één partij zijn, kunnen ze geen verschillend begin of einde hebben. |

## Stemmen die hetzelfde zingen

Soms is een verdeelde sectie in één liedje niet verdeeld: alle sopranen zingen dezelfde partij. Met `togetherAs` krijgen
die stemmen in dat fragment één bestand, met een eigen label:

```yaml
fragments:
  - name: "Liedje_2"
    startMeasure: 58
    endMeasure: 75
    overrides:
      - voices: [S1, S2]
        togetherAs:
          label: S          # -> Stuk-Liedje_2-S.mp3, in plaats van S1 en S2
          notesFrom: [S1]   # S2 heeft dezelfde noten
    part:
      dynamics:
        others: cap         # andere stemmen nooit harder dan de geoefende
```

| Instelling of onderwerp | Uitleg |
|---|---|
| `label` | Alleen voor de bestandsnaam; het moet anders zijn dan de labels van de andere bestanden van het fragment. |
| `notesFrom` | De stemmen waarvan de noten worden afgespeeld, voor alle `voices` van de override; er kunnen alleen stemmen uit die lijst in staan. Zonder `notesFrom` worden de noten van allemaal afgespeeld. Gebruik dat als ze meestal samen zingen, maar zich af en toe splitsen. |
| Meer stemmen die klinken | Ze worden tegelijk afgespeeld. In hun eigen bestand is elk iets zachter, zodat ze samen ongeveer even luid zijn als één stem. Een meespelende piano speelt de noten van elk van die stemmen. |
| Balans in de andere bestanden | De stemmen zijn samen even luid als ze apart zouden zijn: zingen alle sopranen de partij van `S1`, dan krijgt die het niveau van de hele sectie. |
| Een stem die niet zingt | Zingt een stem in het fragment helemaal niet, bijvoorbeeld tijdens een solo van `S1`, gebruik dan `skip: yes` voor die stem. Het bestand heet dan gewoon `S1`, en de stemmen die overblijven worden niet luider. |
| `-p`, `onlyFor` | Ze vinden het bestand met het label en met de stemmen: `-p S`, `-p S1` en `-p S2` maken het allemaal. Waar geen `S` is, zoals in het hele stuk, maakt `-p S` niets. |
| Andere instellingen van de override | Een eigen begin of einde mag ook, maar `skip` niet. |
| `others` | Niet verplicht, en niet alleen voor stemmen die samen zingen: hoe de dynamiek van de andere stemmen zich verhoudt tot de geoefende stem (zie [Dynamiek](sound-and-balance.md#dynamiek)). Klinken er meer stemmen samen, dan volgen de andere met `follow` de eerste daarvan in de volgorde van de partituur, en worden ze met `cap` begrensd door de zachtste. |
