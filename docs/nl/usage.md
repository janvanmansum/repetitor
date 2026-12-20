# Gebruik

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
repetitor render --beat Stuk.mscz     # met een beatspoor (zie "Beatspoor")
repetitor render --piano Stuk.mscz    # met een piano die de eigen stem meespeelt
repetitor render --score-sounds Stuk.mscz  # klanken uit de partituur, niet uit de instellingen
repetitor render --others cap Stuk.mscz    # andere stemmen nooit harder dan de eigen stem
```

Meer over de opties: [Instellingen](settings.md), [Tempo en extra maten](tempo-and-extra-measures.md),
[Fragmenten](fragments.md), [Klank en balans](sound-and-balance.md) en [Piano en beatspoor](piano-and-beat.md).
