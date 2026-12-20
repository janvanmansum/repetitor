# Instellingen

In `~/.config/repetitor/` staan twee bestanden:

- `settings.yml`: instellingen van `repetitor` zelf. Dit bestand is verplicht, met alle instellingen erin: maak het met
  `repetitor config --init`. Erin staan waar MuseScore staat (`musescore`; `auto` zoekt de nieuwste versie), de
  directory met de partituren (`scoresDir`; `--init` vult de map in waar MuseScore partituren standaard opslaat) en de
  directory voor de MP3's (`outputDir`). Geef je bij `render` geen `-o` op, dan gaan de bestanden naar `outputDir`; een
  relatief pad daarin geldt ten opzichte van `scoresDir`. `~` mag.
  Elke bestandsnaam begint met de naam van de partituur, dus één directory voor alle stukken gaat goed.
  `render --all` rendert alle `.mscz` die direct in `scoresDir` staan (geen submappen) naar `outputDir`, of naar de
  directory van `-o`; de andere
  opties, zoals `--tutti-only` of `-n`, gelden voor elk stuk. Met `--tutti-only` worden stukken met één stem
  overgeslagen: die hebben geen tutti-bestand. Mislukt een stuk, dan gaat `repetitor` door met de rest en
  meldt het aan het eind welke stukken niet gelukt zijn.
  `renderSettingsDir` is de map waarin `render` de gebruikte instellingen bewaart (zie [Gebruikte instellingen](#gebruikte-instellingen)); een relatief pad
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

## Partijbestanden en tutti-bestand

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

## Gebruikte instellingen

Na een geslaagde `render` bewaart `repetitor` de instellingen waarmee gerenderd is in `renderSettingsDir` uit
`settings.yml`: na alle lagen en opties op de commandoregel, met alle waarden ingevuld en alleen voor de partijen van
dit stuk. Het bestand heet naar het stuk en de tijd van de render, zoals `Stuk-2026-12-16_213005.render.yml`. Het
formaat is dat van `Stuk.repetitor.yml`: kopieer het daarheen, naast de partituur, om verder te gaan vanaf die render.
Het bestand in `renderSettingsDir` zelf wordt **niet** gelezen. Bovenaan staan als commentaar de datum, de opdrachtregel
(met wat geen instelling is, zoals `-p`, `--tutti-only` en `--fragment`), de versies, een hash van de partituur, de output directory en
de gemaakte bestanden.

Render je opnieuw met dezelfde instellingen als de vorige keer, dan vervangt het nieuwe bestand het vorige. De MP3's
worden niet bewaard: die worden bij elke render overschreven.
Bij `-n` wordt niets geschreven.
