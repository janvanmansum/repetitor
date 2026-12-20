# Instellingen

`repetitor` bewaart de instellingen in twee bestanden. In welke directory die staan, hangt af van je besturingssysteem (zie
[Installatie](installation.md#eerste-keer)); `repetitor config` laat het zien. De bestanden zijn:

- `settings.yml`: instellingen van `repetitor` zelf. Dit bestand is verplicht, met alle instellingen erin; maak het met
  `repetitor config --init`. Erin staan welke MuseScore wordt gebruikt (`musescore`; `auto` zoekt de nieuwste versie), de
  directory met je partituren (`scoresDir`), de directory voor de MP3's als je geen `-o` opgeeft (`outputDir`) en die voor
  de [gebruikte instellingen](#gebruikte-instellingen) (`renderSettingsDir`). `~` mag; relatieve paden in de laatste twee
  gelden ten opzichte van `scoresDir`.

    ```yaml
    # settings.yml
    musescore: auto
    scoresDir: ~/Koor
    outputDir: _mp3         # -> ~/Koor/_mp3
    renderSettingsDir: _rendered  # -> ~/Koor/_rendered
    ```

- `score-defaults.yml`: de standaardwaarden voor de
  [**instellingenbestanden van partituren**](#instellingenbestand-van-een-partituur). Ook dit bestand wordt gemaakt met
  `repetitor config --init`, samen met `settings.yml`. Wat niet in `score-defaults.yml` staat, komt uit de ingebouwde
  standaardwaarden.

Opties op de commandoregel gaan boven de instellingen in deze bestanden.

## Instellingenbestand van een partituur

Een partituur kan een eigen instellingenbestand naast zich hebben, bijvoorbeeld `Stuk.repetitor.yml` voor `Stuk.mscz`.
Maak het met `repetitor init <stuk>`. Wat er niet in staat, komt uit `score-defaults.yml`, en wat ook daar niet staat,
heeft een ingebouwde waarde.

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
stel je in onder `tutti:`. Alleen `--speed` en `--sound-profile` gelden voor allebei.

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
