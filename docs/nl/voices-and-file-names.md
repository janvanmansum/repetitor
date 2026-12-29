# Stemmen en bestandsnamen

Deze instellingen staan op het hoogste niveau van het
[instellingenbestand van de partituur](settings.md#instellingenbestand-van-een-partituur) of van `score-defaults.yml`, dus
niet onder `part:` of `tutti:`.

## Stemmen

Onder `voices` staan de partijen die een eigen bestand krijgen. Standaard zijn dat alle partijen met een steminstrument in
MuseScore. Stel `voices` in als dat niet klopt, bijvoorbeeld als een koorpartij een pianoklank heeft, of als een solist
geen bestand nodig heeft. Partijen die niet in de lijst staan, gelden als begeleiding. Elke stem moet ook in een
[sectie](sound-and-balance.md#secties) staan.

```yaml
voices: [Soprano, Alto]
```

## Labels

Onder `labels` staan de korte namen voor de bestandsnamen; je kunt ze ook gebruiken bij `-p`. De ingebouwde
standaardwaarden hebben labels voor gangbare stemmen, zoals `S1` voor "Soprano" en `A` voor "Alto". Elke stem moet een
label hebben, in `score-defaults.yml` of in het instellingenbestand van de partituur; anders stopt `repetitor` en meldt het
welke stemmen er geen hebben. Twee stemmen kunnen niet hetzelfde label hebben, en `TUTTI` is gereserveerd voor het
tutti-bestand.

```yaml
labels:
  Soprano: Sop  # -> Stuk-Sop.mp3
```

## Overslaan

Onder `skip` staan de partijen die in geen enkel bestand klinken, zoals een woodblock-partij die je niet wilt horen.
Partijen onder `skip` in `score-defaults.yml` worden ook altijd overgeslagen: een instellingenbestand van een partituur
kan partijen toevoegen, maar niet weghalen.

```yaml
skip: [Wood Blocks]
```

## Bitrate

`bitrate` is de bitrate van de MP3's in kbps, bijvoorbeeld `bitrate: 192`. Standaard is dat die van MuseScore, 128. De
optie `--bitrate` gaat erboven.
