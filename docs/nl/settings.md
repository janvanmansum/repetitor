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

Het bestand kan deze instellingen hebben. Ze mogen allemaal weggelaten worden:

| Instelling | Waarvoor | Uitleg |
|---|---|---|
| `part` | de partijbestanden: tempo, niveaus, dynamiek, piano, beat, ... | [Partijbestanden en tutti-bestand](part-and-tutti.md) |
| `tutti` | hetzelfde voor het tutti-bestand | [Partijbestanden en tutti-bestand](part-and-tutti.md) |
| `beat` | hoe de tellen per maatsoort gegroepeerd zijn | [Piano en beatspoor](piano-and-beat.md#beatspoor) |
| `sounds` | de klank van elke partij | [Klank en balans](sound-and-balance.md#klank-per-stem) |
| `scoreSounds` | of de klanken uit de partituur worden gebruikt in plaats van `sounds` | [Klank en balans](sound-and-balance.md#klank-per-stem) |
| `sections` | de secties van het koor en hun grootte | [Klank en balans](sound-and-balance.md#secties) |
| `fragments` | aparte bestanden voor delen van de partituur | [Fragmenten](fragments.md) |
| `wholeScore` | of ook het hele stuk wordt geëxporteerd | [Fragmenten](fragments.md) |
| `voices` | de partijen die een eigen bestand krijgen | [Stemmen en bestandsnamen](voices-and-file-names.md#stemmen) |
| `labels` | de korte namen van de partijen in de bestandsnamen | [Stemmen en bestandsnamen](voices-and-file-names.md#labels) |
| `skip` | de partijen die in geen enkel bestand klinken | [Stemmen en bestandsnamen](voices-and-file-names.md#overslaan) |
| `bitrate` | de bitrate van de MP3's in kbps | [Stemmen en bestandsnamen](voices-and-file-names.md#bitrate) |

Aan/uit mag als `yes`/`no` of `true`/`false`.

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
