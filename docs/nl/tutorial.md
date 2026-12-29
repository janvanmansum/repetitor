# Een voorbeeld, stap voor stap

Hier maak je oefenbestanden voor een kort lied, en bouw je stap voor stap het instellingenbestand ervan op. Je hebt
`repetitor` en MuseScore Studio 4 nodig, en de instellingen van `repetitor config --init` (zie
[Installatie](installation.md)). De uitvoer op deze pagina is die met de standaardinstellingen.

## Het lied

"Greensleeves" is een Engelse melodie uit de 16e eeuw, hier in een zetting voor vier stemmen.

[Download Greensleeves.mscz](../resources/Greensleeves.mscz), en zet het bestand in de map met je partituren: de `scoresDir` in
`settings.yml`. Open een terminal in die map.

![De partituur van Greensleeves, voor sopraan, alt, tenor en bas](../resources/Greensleeves.png)

De noten komen uit de uitgave van Steve Dunlop bij het [Mutopia Project]({{ greensleeves_url }}){:target=_blank}, die tot het
publieke domein behoort. Het tempo en de dynamiek zijn voor deze pagina toegevoegd.

## Stap 1: bekijk de partituur

```bash
repetitor info Greensleeves.mscz
```

Dit toont onder meer de gevonden stemmen en hun labels, de korte namen voor in de bestandsnamen: `S1`, `A`, `T` en `B`. Je
ziet ook waar een stem misschien slecht te horen is:

```text
Dynamics:       measures 1-8: Alto p against Soprano mf
                measures 1-8: Tenor p against Soprano mf
                measures 1-8: Bass p against Soprano mf
```

De sopranen hebben daar de melodie, en de andere stemmen begeleiden ze zacht. In stap 5 doe je daar iets aan.

## Stap 2: maak de eerste bestanden

```bash
repetitor render Greensleeves.mscz
```

Je hebt nu vijf MP3's in de `outputDir` uit `settings.yml` (standaard `_mp3`, in de map met je partituren): één per stem, en
`Greensleeves-TUTTI.mp3` met alle stemmen in balans. Luister naar `Greensleeves-A.mp3`: de alten springen eruit, en
de anderen klinken op de achtergrond.

## Stap 3: maak een instellingenbestand

```bash
repetitor init Greensleeves.mscz
```

Dit schrijft `Greensleeves.repetitor.yml` naast de partituur. Open het in een teksteditor. De gevonden stemmen en labels
staan erin. De andere instellingen staan er ook in, maar als commentaar, met een `#` ervoor.

Er is maar één sopraanpartij, dus `S` is een beter label dan `S1`. Verander het onder `labels`:

```yaml
labels:
  "Soprano": "S"
  "Alto": "A"
  "Tenor": "T"
  "Bass": "B"
```

Met `-n` zie je wat een verandering doet, zonder dat er bestanden worden gemaakt:

```bash
repetitor render -n Greensleeves.mscz
```

Het eerste bestand heet nu `Greensleeves-S.mp3`. Het oude `Greensleeves-S1.mp3` wordt niet verwijderd; dat kun je
zelf doen.

## Stap 4: op tijd inzetten

Het lied begint met een opmaat, zonder enige waarschuwing. Zet dit aan het eind van het instellingenbestand:

```yaml
part:
  leadInMeasures: 1
  beat: yes
```

Het inspringen is van belang: gebruik spaties, geen tabs. De partijbestanden hebben nu een tikkende beat, en één extra maat
aan het begin. De opmaat wordt ook aangevuld tot een hele maat, dus je hoort 6 tellen, dan 5 tellen, en dan zet je in. Het
tutti-bestand heeft eigen instellingen, onder `tutti:`, en blijft zoals het was.

Meer hierover: [Tempo en extra maten](tempo-and-extra-measures.md) en [Piano en beatspoor](piano-and-beat.md).

## Stap 5: hoor jezelf in zachte passages

In stap 1 bleek dat de alten, tenoren en bassen *p* zingen terwijl de sopranen *mf* zingen. Met `others: cap` zijn de andere
stemmen nooit luider dan die van jou. Breid `part:` daarmee uit:

```yaml
part:
  leadInMeasures: 1
  beat: yes
  dynamics:
    others: cap
```

Voer de opdracht met `-n` uit stap 3 nog eens uit: de regels met "may be drowned out" zijn weg. Meer hierover:
[Dynamiek](sound-and-balance.md#dynamiek).

## Stap 6: oefen één passage

Stel dat het refrein, vanaf maat 9, extra oefening nodig heeft. Geef het eigen bestanden, op het gewone tempo en langzamer,
met een piano die je partij meespeelt:

```yaml
fragments:
  - name: "Refrain"
    startMeasure: 9
    speeds: [100%, 75%]
    part:
      piano: yes
```

Zonder `endMeasure` loopt het fragment tot het eind van het lied. Het heeft ook de beat en de extra maat uit `part:`. Dit
geeft tien bestanden extra, zoals `Greensleeves-Refrain-A.mp3` en `Greensleeves-Refrain-A_75pc.mp3`.

Je hoeft niet elke keer alles opnieuw te maken. Dit maakt alleen het fragment, alleen voor de alten:

```bash
repetitor render --fragment "Refrain" -p A Greensleeves.mscz
```

En dit probeert een lager tempo, zonder het instellingenbestand te veranderen:

```bash
repetitor render --fragment "Refrain" -p A --speed 60% Greensleeves.mscz
```

Meer hierover: [Fragmenten](fragments.md).

## Stap 7: laat het klinken als je eigen koor

Stel dat je koor 8 sopranen, 6 alten, 3 tenoren en 4 bassen heeft. Met `sections` volgt de balans die aantallen:

```yaml
sections:
  sopranos:
    size: 8
    voices: ["Soprano"]
  altos:
    size: 6
    voices: ["Alto"]
  tenors:
    size: 3
    voices: ["Tenor"]
  basses:
    size: 4
    voices: ["Bass"]
```

Dit hoor je het best in het tutti-bestand. In de partijbestanden blijft je eigen stem even luid als eerst. Meer hierover:
[Secties](sound-and-balance.md#secties).

## Het resultaat

Dit is het hele instellingenbestand, zonder het commentaar:

```yaml
voices:
  - "Soprano"
  - "Alto"
  - "Tenor"
  - "Bass"

labels:
  "Soprano": "S"
  "Alto": "A"
  "Tenor": "T"
  "Bass": "B"

part:
  leadInMeasures: 1
  beat: yes
  dynamics:
    others: cap

fragments:
  - name: "Refrain"
    startMeasure: 9
    speeds: [100%, 75%]
    part:
      piano: yes

sections:
  sopranos:
    size: 8
    voices: ["Soprano"]
  altos:
    size: 6
    voices: ["Alto"]
  tenors:
    size: 3
    voices: ["Tenor"]
  basses:
    size: 4
    voices: ["Bass"]
```

Maak er alle bestanden mee:

```bash
repetitor render Greensleeves.mscz
```

Als je de partituur later in MuseScore verandert, maakt dezelfde opdracht ze opnieuw.

## Verder

- Doe hetzelfde met een eigen partituur.
- Zet instellingen die je voor elk stuk wilt, zoals de beat en de secties, in `score-defaults.yml`: zie
  [Instellingen](settings.md).
- Zie [Gebruik](usage.md) voor de andere opdrachten en opties.
