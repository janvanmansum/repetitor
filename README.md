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
./gradlew packageBundle      # -> cli/build/packages/: repetitor met een eigen Java, voor dit besturingssysteem
```

### Een versie uitbrengen

GitHub Actions (`.github/workflows/ci.yml`) draait bij elke push de tests op Linux, Windows en macOS. Voor een nieuwe
versie: pas `version` in `build.gradle.kts` aan, commit, en push een tag met hetzelfde nummer:

```shell
git tag v0.1.0 && git push origin v0.1.0
```

Dan worden de bundels voor alle systemen gemaakt en klaargezet als concept-release op GitHub. Controleer die en
publiceer hem daar zelf. Met "Run workflow" op GitHub maak je de bundels zonder release, om ze te proberen.

## Gebruik

```shell
repetitor config                      # waar staan de instellingen, welke MuseScore wordt gebruikt
repetitor config --init               # eerst nodig: schrijf settings.yml en score-defaults.yml
repetitor info Stuk.mscz              # partijen, rol, label, huidige mixer
repetitor init Stuk.mscz              # schrijf Stuk.repetitor.yml met de gevonden partijen en labels
repetitor init -f Stuk.mscz           # begin opnieuw: overschrijf Stuk.repetitor.yml, zonder iets over te nemen
repetitor render Stuk.mscz            # per stem een MP3 + Stuk-TUTTI.mp3, naar de outputDir uit settings.yml
repetitor render Stuk.mscz -o uit/    # naar een andere directory dan outputDir
repetitor render --all                # alle partituren in de scoresDir uit settings.yml
repetitor render --all --tutti-only   # van elk stuk alleen het tutti-bestand
repetitor render --all -o ~/tmp/mp3   # alle partituren naar een andere directory dan outputDir
repetitor render Stuk.mscz -p S1,A --pan 0.6 -b 192
repetitor render Stuk.mscz -p S1,A    # alleen deze partijen, zonder tutti-bestand
repetitor render Stuk.mscz --parts-only  # alle partijen, zonder tutti-bestand
repetitor render Stuk.mscz --tutti-only  # alleen het tutti-bestand
repetitor render -n Stuk.mscz         # alleen tonen wat er gemaakt zou worden
repetitor render --fragment "Lastig stuk" Stuk.mscz  # alleen dit fragment (zie "Fragmenten")
repetitor render --fragments-only Stuk.mscz  # alleen de fragmenten, niet het hele stuk
repetitor render --whole-only Stuk.mscz  # alleen het hele stuk, zonder de fragmenten
repetitor render --speed 100% --speed 75% Stuk.mscz  # elk bestand in twee tempo's
repetitor render --beat Stuk.mscz     # met een beatspoor (zie hieronder)
repetitor render --piano Stuk.mscz    # met een piano die de eigen stem meespeelt
repetitor render --score-sounds Stuk.mscz  # klanken uit de partituur, niet uit de instellingen
repetitor render --others cap Stuk.mscz    # andere stemmen nooit harder dan de eigen stem
```

## Instellingen

In `~/.config/repetitor/` staan twee bestanden:

- `settings.yml`: instellingen van repetitor zelf. Dit bestand is verplicht, met alle instellingen erin: maak het met
  `repetitor config --init`. Erin staan waar MuseScore staat (`musescore`; `auto` zoekt de nieuwste versie), de
  directory met de partituren (`scoresDir`; `--init` vult de map in waar MuseScore partituren standaard opslaat) en de
  directory voor de MP3's (`outputDir`). Geef je bij `render` geen `-o` op, dan gaan de bestanden naar `outputDir`; een
  relatief pad daarin geldt ten opzichte van `scoresDir`. `~` mag.
  Elke bestandsnaam begint met de naam van de partituur, dus één directory voor alle stukken gaat goed.
  `render --all` rendert alle `.mscz` die direct in `scoresDir` staan (geen submappen) naar `outputDir`, of naar de
  directory van `-o`; de andere
  opties, zoals `--tutti-only` of `-n`, gelden voor elk stuk. Met `--tutti-only` worden stukken met één stem
  overgeslagen: die hebben geen tutti-bestand. Mislukt een stuk, dan gaat repetitor door met de rest en
  meldt het aan het eind welke stukken niet gelukt zijn.
  `renderSettingsDir` is de map waarin `render` de gebruikte instellingen bewaart (zie hieronder); een relatief pad
  geldt ten opzichte van `scoresDir`.
- `score-defaults.yml`: de standaardwaarden voor elke partituur (mix, dynamiek, klanken, secties, ...). Heette eerder
  `config.yml`; zolang `score-defaults.yml` niet bestaat, wordt `config.yml` nog gelezen.

```yaml
# settings.yml
musescore: auto
scoresDir: ~/Koor
outputDir: _mp3         # -> ~/Koor/_mp3
renderSettingsDir: _rendered  # -> ~/Koor/_rendered
```

De instellingen voor een partituur worden gelaagd: ingebouwde standaardwaarden < `score-defaults.yml` <
`Stuk.repetitor.yml` naast de partituur < opties op de commandoregel.

### Partijbestanden en tutti-bestand

`render` maakt per stem een **partijbestand** (`Stuk-S1.mp3`: die stem harder dan de andere) en een **tutti-bestand**
met alle stemmen (`Stuk-TUTTI.mp3`). Wat alleen voor de partijbestanden geldt staat onder `part:`, wat alleen voor het
tutti-bestand geldt onder `tutti:`. Bovenaan staat wat voor alle bestanden geldt: `voices`, `labels`, `sections`,
`sounds`, `skip`, `beat: groups`, `bitrate`, `wholeScore` en `fragments`. Aan/uit mag als `yes`/`no` of `true`/`false`.

```yaml
part:
  speeds: [100%]          # zie "Tempo"
  leadInMeasures: 0       # zie "Extra maten voor en na het stuk"
  leadOutMeasures: 0
  fillIncompleteMeasures: auto  # auto | always
  soundProfile: score     # zie "Klankprofiel"
  mix:
    focusDb: 0.0          # de eigen stem
    otherVoicesDb: -16.0  # de andere stemmen
    accompanimentDb: -3.0 # de begeleiding uit de partituur (piano, wood blocks, ...)
    pan: 0.0              # 0..1: de eigen stem links, de andere rechts
    beatDb: -3.0          # het beatspoor
    pianoDb: -6.0         # de meespelende piano
  dynamics:
    range: written        # of bijvoorbeeld p-f
    others: written       # written | follow | cap
    capLevels: 0
    piano: written        # written | steady
  piano: no               # meespelende piano
  beat: no                # beatspoor
tutti:
  speeds: [100%]
  leadInMeasures: 0
  leadOutMeasures: 0
  fillIncompleteMeasures: auto
  soundProfile: score
  mix:
    accompanimentDb: 0.0  # de begeleiding; standaard zoals in de partituur
    beatDb: -3.0
  dynamics:
    range: written
  beat: no
beat:
  groups: {}              # groepering per maatsoort, zie "Beatspoor"
```

In het tutti-bestand staan de stemmen zoals in de mixer van de partituur, alleen gecorrigeerd voor de secties; er
speelt geen meespelende piano. De opties van `render` voor niveaus, dynamiek, piano en beat (`--focus-db`,
`--accompaniment-db`, `--dynamics-range`, `--piano`, `--beat`, ...) gelden voor de partijbestanden; het tutti-bestand
stel je in onder `tutti:`. Alleen `--speed` en `--sound-profile` gelden voor allebei. Een bestand in het oude formaat (`mix:`, `dynamics:`, `piano:` of `soundProfile:` bovenaan, of
`beat: enabled:`) geeft een foutmelding; `repetitor config --init` en `repetitor init` schrijven het nieuwe formaat.

## Tempo

Met `speeds` maak je elk bestand in een of meer tempo's, als percentage van het tempo in de partituur. De toonhoogte
blijft gelijk. `part:` en `tutti:` hebben elk hun eigen lijst:

```yaml
part:
  speeds: [100%, 75%]   # Stuk-S1.mp3 en Stuk-S1_75pc.mp3, en zo voor elke stem
tutti:
  speeds: [100%]        # alleen Stuk-TUTTI.mp3; weglaten mag ook
```

- Een snelheid is een percentage (`75%`) of een fractie (`0.75`, `1.5`), van 10% tot en met 400%.
- Een lijst vervangt die uit de vorige laag helemaal. Zonder `speeds` geldt de vorige laag; standaard is dat 100%.
- Bij `render` vervangt `--speed` beide lijsten, `--part-speed` alleen die van de partijbestanden en `--tutti-speed`
  alleen die van het tutti-bestand. Alle drie mag je herhalen. `--speed 75% --tutti-speed 100%` geeft de partijen op
  75% en het tutti-bestand op 100%.
- repetitor past in de tijdelijke kopie de tempotekens aan, en de pauzes bij ademtekens en sectie-einden. Ritenuto's en
  fermates gaan vanzelf mee, net als het beatspoor en de meespelende piano.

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

- Met een beatspoor (zie "Beatspoor") tikken de extra maten mee. Zonder beatspoor zijn ze stil, ook als de partituur
  een eigen wood-blockpartij heeft.
- Vooraan gelden de maatsoort en het tempo van het begin van het stuk, achteraan die van het einde.
- Een opmaat wordt eerst aangevuld tot een volledige maat; die aanvulling telt niet mee. Met `leadInMeasures: 1` en een
  opmaat van 1 tel in 4/4 hoor je dus 4 tellen, dan 3 tellen, en dan de opmaat. Een onvolledige laatste maat wordt bij
  `leadOutMeasures` net zo aangevuld.
- `fillIncompleteMeasures` bepaalt wanneer dat aanvullen gebeurt. `auto` (de standaard) doet het alleen aan de kant waar
  extra maten komen. `always` doet het altijd, dus ook bij 0 extra maten: je hoort dan alleen 3 tellen en de opmaat.
  Begin en einde worden dan allebei aangevuld, zodat de telling bij herhaald afspelen doorloopt.
- Herhalingen en D.C. gaan terug naar het echte begin, niet naar de extra maten. Na een *al Fine* klinken de maten
  achteraan ook.
- Bij `render`: `--part-lead-in-measures`, `--part-lead-out-measures`, `--tutti-lead-in-measures`,
  `--tutti-lead-out-measures`, `--part-fill-incomplete-measures` en `--tutti-fill-incomplete-measures`.

## Fragmenten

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
  voorkomen; repetitor meldt dat. Zet dan in MuseScore bij het sectie-einde het opnieuw nummeren uit.
- `part:` en `tutti:` mogen alles bevatten wat ook bovenaan onder `part:` en `tutti:` mag. Wat er niet staat, komt uit
  de instellingen van het stuk. `speeds`, `leadInMeasures`, `leadOutMeasures` en `fillIncompleteMeasures` mogen ook
  direct in het fragment staan, voor allebei; `part:` en `tutti:` gaan voor. Opties bij `render` gaan boven alles.
- Met `onlyFor` krijgt een fragment alleen de genoemde bestanden: labels of namen van partijen, en `TUTTI` voor het
  tutti-bestand (dus `[A, TUTTI]`, of `[TUTTI]` voor alleen dat). Zonder `onlyFor` zijn het ze allemaal. De andere
  stemmen klinken gewoon mee. `-p`, `--parts-only` en `--tutti-only` beperken dit verder: `-p S1` slaat fragmenten over
  die niet voor S1 zijn. Noem je het fragment zelf, zoals in `--fragment "Lastig stuk" -p S1`, dan gaan `-p` en
  `--tutti-only` boven `onlyFor`.
- Een fragment dat halverwege een maat begint of eindigt, krijgt daar een kortere maat, net als bij een opmaat. Met
  extra maten wordt die aangevuld (zie hierboven).
- `heldNotesAtStart` gaat over noten die vóór het begin zijn ingezet en dan nog klinken: `omit` (de standaard) laat ze
  weg, `play` slaat ze bij het begin opnieuw aan. Een noot die over het einde heen loopt, wordt afgekapt.
- Toonsoort, maatsoort, tempo en dynamiek van vóór het begin blijven gelden. Een crescendo of ritenuto dat maar deels
  in het fragment valt, vervalt. Herhalingen en sprongen (D.C., D.S.) blijven alleen als ze er helemaal in vallen.
  Als het fragment daardoor anders kan klinken dan in het hele stuk, waarschuwt repetitor.
- Een fragment kan niet midden in een triool (of andere antimetrische figuur) beginnen of eindigen.

## Gebruikte instellingen

Na een geslaagde `render` bewaart repetitor de instellingen waarmee gerenderd is in `renderSettingsDir` uit
`settings.yml`: na alle lagen en opties op de commandoregel, met alle waarden ingevuld en alleen voor de partijen van
dit stuk. Het bestand heet naar het stuk en de tijd van de render, zoals `Stuk-2026-12-16_213005.render.yml`. Het
formaat is dat van `Stuk.repetitor.yml`: kopieer het daarheen, naast de partituur, om verder te gaan vanaf die render.
Het bestand in `renderSettingsDir` zelf wordt **niet** gelezen. Bovenaan staan als commentaar de datum, de opdrachtregel
(met wat geen instelling is, zoals `-p`, `--tutti-only` en `--fragment`), de versies, een hash van de partituur, de output directory en
de gemaakte bestanden.

Render je opnieuw met dezelfde instellingen als de vorige keer, dan vervangt het nieuwe bestand het vorige. De MP3's
worden niet bewaard: die worden bij elke render overschreven.
Bij `-n` wordt niets geschreven.

## Klankprofiel

Met `soundProfile` kies je het klankprofiel van MuseScore, voor `part:` en `tutti:` apart. Zo kan het tutti-bestand
rijker klinken dan de partijbestanden:

```yaml
part:
  soundProfile: MuseScore Basic
tutti:
  soundProfile: MuseSounds
```

- `score` (de standaard) houdt het klankprofiel dat in de partituur gekozen is.
- `MuseSounds` werkt alleen als Muse Sounds (MuseSampler) geïnstalleerd is. Anders klinkt het bestand zonder
  foutmelding hetzelfde als met `MuseScore Basic`.
- Bij `render` geldt `--sound-profile` voor alle bestanden, `--part-sound-profile` alleen voor de partijbestanden en
  `--tutti-sound-profile` alleen voor het tutti-bestand.
- MuseScore neemt per run één klankprofiel. Zijn de profielen verschillend, dan start repetitor MuseScore twee keer.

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

| Instelling (`part: dynamics:`) | Optie bij `render` | Wat het doet |
|---|---|---|
| `range: p-f` | `--dynamics-range p-f` | zachtere tekens worden p, hardere f (alle partijen) |
| `others: follow` | `--others follow` | de andere stemmen krijgen de dynamiek van de eigen stem |
| `others: cap` | `--others cap` | de andere stemmen houden hun eigen dynamiek, maar nooit harder dan de eigen stem |
| `capLevels: 1` | `--cap-levels 1` | bij `cap`: zoveel niveaus harder mag wel |
| `piano: steady` | `--piano-steady` | de meespelende piano speelt altijd mf |

Het tutti-bestand heeft alleen `tutti: dynamics: range:`, los van de partijbestanden; standaard klinkt het zoals
geschreven.
Bij `cap` vervalt een crescendo van een andere stem dat boven de grens zou uitkomen. De waarschuwingen kijken naar de
tekens in volgorde van de partituur, zonder rusten en herhalingen mee te tellen.

## Meespelende piano

Met `--piano` (of `part: piano: yes` in de instellingen) speelt in elk oefenbestand een piano de eigen stem mee:
in het basbestand speelt de piano de bas. repetitor kopieert daarvoor in de tijdelijke kopie de noten van elke stem
naar een eigen pianopartij ("Piano: Bass"), met dynamiek, bogen en overbindingen, maar zonder tekst, akkoordsymbolen,
tempo en herhalingen (die staan al in de partituur). De piano staat aan dezelfde kant als de stem bij `--pan`.
In het tutti-bestand speelt geen piano. Het volume stel je in met `--piano-db` of `part: mix: pianoDb:`
(standaard −6 dB).

## Beatspoor

Met `part: beat: yes` en/of `tutti: beat: yes` in de instellingen (of `--beat` voor de partijbestanden) voegt repetitor aan de tijdelijke kopie van de partituur
een wood-blockpartij toe die elke tel tikt: hoog met accent op de 1, laag met accent op de andere hoofdtellen
(de 3 in 4/4, de 4 in 6/8) en laag op de rest. Maten en maatsoorten komen uit de partituur; MuseScore speelt
herhalingen en tempowisselingen gewoon mee. Een opmaat tikt de laatste tellen; twee korte maten die samen één maat
vormen (bijvoorbeeld 5/8 + 1/8 rond een herhaalteken) tellen door. `repetitor info` laat het patroon per maatsoort zien.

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
repetitor MuseScore daarom met een tijdelijke kopie van de MuseScore-instellingen waarin de metronoom uit staat; je
eigen instellingen blijven ongewijzigd. Op Windows en macOS waarschuwt repetitor alleen.

## Structuur

- `core`: partituur lezen (`Score`), bepalen welke bestanden met welke mix (`PracticePlanner`), instellingen
  (`Config`), beatspoor en meespelende piano maken (`BeatTrack`, `PianoTrack`, met `ScoreEdit`), fragmenten (`Fragment`), dynamiek (`Dynamics`), MuseScore zoeken en aanroepen (`MuseScore`, `Renderer`). Hierop kan later een GUI worden gebouwd.
- `cli`: de commando's (Clikt).
