# Veelgestelde vragen

## Algemeen

### Wat betekent "repetitor"?

Een repetitor is iemand die muziek instudeert met zangers, vaak aan de piano, tot ze hun partij kennen. Het woord komt van
het Latijnse *repetere*, herhalen. Het programma helpt je bij hetzelfde: het oefenen van je eigen partij. Lees
meer op [Wikipedia]({{ repetitor_wikipedia_url }}){:target=_blank}.

### Is `repetitor` gratis?

Ja, `repetitor` is gratis en open source. De [broncode]({{ source_url }}){:target=_blank} staat op GitHub, onder de
[Apache-licentie 2.0]({{ license_url }}){:target=_blank}.

### Is `repetitor` met AI geschreven?

Ja. Het idee en de specificaties komen van de auteur, die heeft bepaald wat het programma moet doen en hoe het moet
werken. De code en deze documentatie zijn grotendeels door AI geschreven, op basis van die specificaties.

## Beginnen

### Verandert `repetitor` mijn partituur?

Nee. `repetitor` werkt met tijdelijke kopieën. Het schrijft alleen MP3's en instellingenbestanden; de `.mscz` blijft zoals
hij is.

### Welke MuseScore heb ik nodig?

MuseScore Studio 4. `repetitor config` laat zien welke wordt gebruikt. Met `musescore: auto` is dat de nieuwste versie die
is gevonden; wil je een andere, zet het pad daarvan dan achter `musescore` in [`settings.yml`](settings.md).

### Windows of macOS waarschuwt voor het programma. Wat nu?

Het programma is niet ondertekend. Hoe je het toch start, staat bij
[Uitpakken en starten](installation.md#uitpakken-en-starten).

## Stemmen en bestanden

### Waarom krijgt een stem geen eigen bestand?

`repetitor` herkent stemmen aan hun instrument in MuseScore. Een koorpartij met een pianoklank geldt bijvoorbeeld als
begeleiding. `repetitor info Stuk.mscz` toont de rol van elke partij. Geef de stemmen zelf op met
[`voices`](voices-and-file-names.md#stemmen).

### Wat betekent "Not in a section"?

Elke stem moet in een van de [`sections`](sound-and-balance.md#secties) staan, want die bepalen de balans.
`repetitor init Stuk.mscz` schrijft een instellingenbestand waarin elke stem een sectie heeft. Bestaat dat bestand al, zet
de stem daar dan zelf bij `sections`.

### Hoe maak ik alleen het bestand van mijn eigen stem?

Gebruik `-p` met het label of de naam van de partij:

```bash
repetitor render -p A Stuk.mscz
```

### Twee stemmen staan op één balk. Kunnen ze aparte bestanden krijgen?

Niet zolang ze in de partituur één partij zijn. Maak er in MuseScore eerst aparte partijen van, elk op een eigen balk.

### Hoe krijg ik bestanden van één passage, of van elk liedje van een medley?

Met [`fragments`](fragments.md). Zingt één stem nog door terwijl de andere al aan het volgende liedje beginnen, gebruik
dan [`overrides`](fragments.md#stemmen-die-ergens-anders-beginnen-of-eindigen).

### In één liedje zingen alle sopranen hetzelfde. Kunnen ze één bestand krijgen?

Ja, met [`togetherAs`](fragments.md#stemmen-die-hetzelfde-zingen) in het fragment van dat liedje.

## Klank

### Mijn eigen stem springt er niet genoeg uit. Wat kan ik doen?

Maak de andere stemmen zachter. Standaard staan ze op −16 dB:

```yaml
part:
  mix:
    otherVoicesDb: -22.0
```

Gebeurt het maar op sommige plekken, dan ligt het waarschijnlijk aan de [dynamiek](sound-and-balance.md#dynamiek): jouw
stem zingt p terwijl een andere f zingt. `others: cap` voorkomt dat. Zingt de
andere stem daar hoog, dan maakt [`highNotes`](sound-and-balance.md#hoge-noten) haar zachter. Een
[meespelende piano](piano-and-beat.md#meespelende-piano) kan ook helpen.

### `repetitor` waarschuwt dat een stem "may be drowned out". Is dat erg?

Vaak niet. De waarschuwing betekent dat een stem misschien wordt overstemd, maar `repetitor` vergelijkt alleen de
dynamiektekens: ze verschijnt als een andere stem minstens twee niveaus luider is genoteerd, zoals f tegen p. Op rusten
let `repetitor` niet, dus misschien zingt een van de twee stemmen daar niet eens. Luister naar het bestand en vertrouw op
je oren. Is je stem echt te zacht, kijk dan bij de vorige vraag.

### Waarom klinken de stemmen anders dan in MuseScore?

`repetitor` kiest voor de gebruikelijke koorstemmen zelf een klank. Met `scoreSounds: yes` krijg je de klanken uit de
partituur; zie [Klank per stem](sound-and-balance.md#klank-per-stem).

### Waarom hoor ik geen Muse Sounds?

Muse Sounds moet geïnstalleerd zijn, en gekozen in de partituur of met
[`soundProfile`](sound-and-balance.md#klankprofiel). Is het niet geïnstalleerd, dan hoor je MuseScore Basic, zonder
foutmelding.

### Waarom hoor ik een metronoom waar ik niet om heb gevraagd?

Op Windows en macOS kan de metronoom van MuseScore zelf in de bestanden te horen zijn. Zet hem uit in MuseScore en
exporteer opnieuw. Op Linux doet `repetitor` dat voor je. Wil je een tikkende tel die je zelf kunt instellen, gebruik dan
het [beatspoor](piano-and-beat.md#beatspoor).

## Tempo en tellen

### Verandert de toonhoogte in een lager tempo?

Nee, alleen het tempo verandert. Zie [Tempo](tempo-and-extra-measures.md#tempo).

### Waarom zegt `repetitor` dat een maat geen tel 4 heeft?

Tellen volgen de maatsoort. In 2/2 heeft een maat twee tellen, dus de vierde kwartnoot is tel `2.5`. Zie
[Fragmenten](fragments.md).

## Instellingen

### Ik heb een instelling veranderd, maar er gebeurt niets. Hoe kan dat?

Misschien gaat een andere instelling voor. Opties op de commandoregel gaan voor alles, dan komt `Stuk.repetitor.yml` en
daarna `score-defaults.yml`. Kijk ook of de instelling op de goede plek staat: instellingen onder `part:` gelden
niet voor het tutti-bestand, dat zijn eigen instellingen onder `tutti:` heeft. `repetitor render -n Stuk.mscz` toont de
belangrijkste instellingen zonder te exporteren.

### Hoe zie ik met welke instellingen ik een bestand heb gemaakt?

Na elke geslaagde `render` bewaart `repetitor` ze in de `renderSettingsDir`. Zie
[Gebruikte instellingen](settings.md#gebruikte-instellingen).

## Mijn vraag staat er niet bij

Stel hem op [GitHub]({{ issues_url }}){:target=_blank}.
