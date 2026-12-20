# Installatie

Je hebt [MuseScore Studio 4](https://musescore.org/nl/download) nodig. Van repetitor zelf zijn er twee soorten
bestanden, op de [releases-pagina](https://github.com/janvanmansum/repetitor/releases):

| Bestand | Voor |
|---|---|
| `repetitor-<versie>-linux-x64.tar.gz` | Linux |
| `repetitor-<versie>-windows-x64.zip` | Windows |
| `repetitor-<versie>-macos-arm64.tar.gz` | Mac met Apple-processor (M1 of nieuwer) |
| `repetitor-<versie>-macos-x64.tar.gz` | Mac met Intel-processor |
| `repetitor-<versie>-java21.zip` | elk systeem waar Java 21 of nieuwer al op staat |

De eerste vier zijn bundels met een eigen Java: je hoeft verder niets te installeren.

## Uitpakken en starten

repetitor is een programma voor de commandoregel. Pak het bestand uit op een vaste plek. Het programma is dan:

| Bestand | Programma |
|---|---|
| Linux | `repetitor/bin/repetitor` |
| Windows | `repetitor\repetitor.exe` |
| macOS | `repetitor.app/Contents/MacOS/repetitor` |
| `java21` | `bin/repetitor`, op Windows `bin\repetitor.bat` |

Zet de directory van het programma in je `PATH` om het overal met `repetitor` te kunnen starten.

De bundels zijn niet ondertekend, dus Windows en macOS kunnen ervoor waarschuwen:

- Windows: kies in het venster van SmartScreen "Meer informatie" en dan "Toch uitvoeren".
- macOS: haal na het uitpakken de blokkade weg met `xattr -dr com.apple.quarantine repetitor.app`.

## Eerste keer

```shell
repetitor config --init
```

Dit schrijft de bestanden met [instellingen](settings.md), en laat zien waar die staan en welke MuseScore gevonden
is. De directory hangt af van het systeem:

| Systeem | Directory |
|---|---|
| Linux | `~/.config/repetitor` |
| Windows | `%APPDATA%\repetitor` |
| macOS | `~/Library/Application Support/repetitor` |
