# Klank en balans

## Klankprofiel

Met `soundProfile` kies je het klankprofiel van MuseScore, voor `part:` en `tutti:` apart. Zo kan het tutti-bestand
rijker klinken dan de partijbestanden:

```yaml
part:
  soundProfile: MuseScore Basic
tutti:
  soundProfile: MuseSounds
```

| Instelling of onderwerp | Uitleg |
|---|---|
| `score` | De standaard: houdt het klankprofiel dat in de partituur gekozen is. |
| `MuseSounds` | Werkt alleen als Muse Sounds (MuseSampler) geïnstalleerd is. Anders klinkt het bestand zonder foutmelding hetzelfde als met `MuseScore Basic`. |
| Opties bij `render` | `--sound-profile` geldt voor alle bestanden, `--part-sound-profile` alleen voor de partijbestanden en `--tutti-sound-profile` alleen voor het tutti-bestand. |
| Verschillende profielen | MuseScore neemt per run één klankprofiel. Zijn de profielen verschillend, dan start `repetitor` MuseScore twee keer. |

## Klank per stem

Per partij kun je een klank kiezen: een [General MIDI-naam]({{ general_midi_url }}){:target=_blank} ("Voice Oohs", "Choir
Aahs", "Cello", ...) of een nummer van 0 tot en met 127. De (Engelstalige) lijst achter de link telt vanaf 1, dus trek 1
af van de nummers daar: "Cello" is 43 in de lijst en 42 in `repetitor`. Een paar namen zijn daar anders gespeld; kent
`repetitor` een naam niet, gebruik dan het nummer.

Standaard krijgen de vrouwenstemmen "Voice Oohs" en de mannenstemmen "Choir Aahs". Een instelling gaat boven de klank die
in de mixer van MuseScore gekozen is.

```yaml
sounds:
  Tenor: score      # de klank uit de partituur houden
  Bass: Cello       # of 42: de nummers beginnen bij 0, dus trek 1 af als je lijst bij 1 begint
```

Met `scoreSounds: yes` gebruik je alle klanken uit de partituur, en telt `sounds` niet mee. Zet het in het
[instellingenbestand van de partituur](settings.md#instellingenbestand-van-een-partituur) voor één stuk, of in
`score-defaults.yml` voor alle stukken. Met `repetitor render --score-sounds` doe je hetzelfde voor één run.

`repetitor info` laat per partij zien welke klank wordt gebruikt en wat er in de partituur staat. Klanken kiezen werkt
alleen met het klankprofiel "MuseScore Basic"; sporen die Muse Sounds gebruiken blijven zoals ze zijn.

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

| Instelling of onderwerp | Uitleg |
|---|---|
| Volume van een stem | Een stem krijgt 10·log10(grootte / aantal stemmen in de sectie) dB, ten opzichte van de gemiddelde grootte van de secties in het stuk. Met gelijke groottes krijgen twee stemmen in één sectie elk −3 dB. |
| De geoefende stem | Die blijft op `focusDb`; de secties bepalen de balans van de andere stemmen en van het bestand met alle stemmen. |
| Mixer van de partituur | Het volume uit de secties komt bovenop het volume in de mixer. |
| `voices`, `size` | Elke stem moet in precies één sectie staan, en `size` is verplicht; anders stopt `render` met een melding. |
| Standaard | Vier secties van grootte 1 (sopranos, altos, tenors, basses) met de gebruikelijke namen. |
| `sections` in `Stuk.repetitor.yml` | Vervangt de globale lijst helemaal. |
| `repetitor init` | Zet de secties van de partituur in het bestand, en maakt voor een stem die nog nergens in staat een eigen sectie. |
| `repetitor info` | Toont per stem de sectie en het volume dat daaruit volgt. |

## Dynamiek

MuseScore speelt de dynamiek van de partituur (pp ... ff) gewoon mee, ook in de oefenbestanden. Gemeten met
MuseScore Basic scheelt pp tegen ff ongeveer 25 dB: pp −18, p −10, mp −5, f +4, ff +7 dB ten opzichte van mf.
Zonder dynamiekteken klinkt een stem als mp. De andere stemmen staan standaard 16 dB zachter, dus zingt de eigen stem
p terwijl een andere f zingt, dan springt hij er nauwelijks meer uit. `repetitor info` en `repetitor render -n`
laten zien waar dat gebeurt (twee niveaus of meer verschil).

MuseScore 4 gebruikt alleen het teken zelf; de velocity die in een dynamiekteken staat, negeert het. `repetitor` werkt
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
