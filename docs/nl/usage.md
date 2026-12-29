# Gebruik

```bash
# Waar staan de instellingen, welke MuseScore wordt gebruikt
repetitor config

# Eerst nodig: schrijf settings.yml en score-defaults.yml
repetitor config --init

# Partijen, rol, label, huidige mixer
repetitor info Stuk.mscz

# Schrijf Stuk.repetitor.yml met de gevonden partijen en labels
repetitor init Stuk.mscz

# Begin opnieuw: overschrijf Stuk.repetitor.yml, zonder iets over te nemen
repetitor init -f Stuk.mscz

# Per stem een MP3 + Stuk-TUTTI.mp3, naar de outputDir uit settings.yml
repetitor render Stuk.mscz

# Naar een andere directory dan outputDir
repetitor render Stuk.mscz -o uit/

# Alle partituren in de scoresDir uit settings.yml
repetitor render --all

# Van elk stuk alleen het tutti-bestand
repetitor render --all --tutti-only

# Alle partituren naar een andere directory dan outputDir
repetitor render --all -o ~/tmp/mp3

# Alleen deze partijen, links/rechts verdeeld, in 192 kbps
repetitor render Stuk.mscz -p S1,A --pan 0.6 -b 192

# Alleen deze partijen, zonder tutti-bestand
repetitor render Stuk.mscz -p S1,A

# Hetzelfde, met -p herhaald
repetitor render Stuk.mscz -p S1 -p A

# Alle partijen, zonder tutti-bestand
repetitor render Stuk.mscz --parts-only

# Alleen het tutti-bestand
repetitor render Stuk.mscz --tutti-only

# Alleen tonen wat er gemaakt zou worden
repetitor render -n Stuk.mscz

# Alleen dit fragment (zie "Fragmenten")
repetitor render --fragment "Lastig_stuk" Stuk.mscz

# Alleen de fragmenten, niet het hele stuk
repetitor render --fragments-only Stuk.mscz

# Alleen het hele stuk, zonder de fragmenten
repetitor render --whole-only Stuk.mscz

# Elk bestand in twee tempo's
repetitor render --speed 100% --speed 75% Stuk.mscz

# Zonder het beatspoor in de partijbestanden (zie "Piano en beatspoor")
repetitor render --no-beat Stuk.mscz

# Zonder de piano die de eigen stem meespeelt
repetitor render --no-piano Stuk.mscz

# Klanken uit de partituur, niet uit de instellingen
repetitor render --score-sounds Stuk.mscz

# Andere stemmen nooit harder dan de eigen stem
repetitor render --others cap Stuk.mscz
```

Tijdens het werk toont `repetitor` een regel voor elk bestand. `DONE` verschijnt als het bestand klaar is:

```text
Rendering Stuk-S.mp3 ... DONE
Rendering Stuk-A.mp3 ...
```

`render --all` rendert de partituren die direct in `scoresDir` staan, niet die in submappen. De andere opties gelden voor
elk stuk. Met `--tutti-only` worden stukken met één stem overgeslagen: die hebben geen tutti-bestand. Mislukt een stuk, dan
gaat `repetitor` door met de rest en meldt het aan het eind welke stukken niet gelukt zijn.

Meer over de opties: [Instellingen](settings.md), [Partijbestanden en tutti-bestand](part-and-tutti.md),
[Stemmen en bestandsnamen](voices-and-file-names.md), [Tempo en extra maten](tempo-and-extra-measures.md),
[Fragmenten](fragments.md), [Klank en balans](sound-and-balance.md) en [Piano en beatspoor](piano-and-beat.md).
