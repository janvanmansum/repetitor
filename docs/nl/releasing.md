# Een versie uitbrengen

GitHub Actions (`.github/workflows/ci.yml`) draait de tests op Linux en Windows bij elke pull request en elke push naar
`master`. Op macOS draaien ze alleen voor een release, omdat GitHub vaak geen macOS-computer beschikbaar heeft. Zet voor een
nieuwe versie een tag met het nummer op de laatste commit van `master`, en push die tag:

```shell
git tag v0.1.0 && git push origin v0.1.0
```

Dan draaien de tests op alle drie de systemen. Slagen ze, dan worden de bundels gemaakt en klaargezet als concept-release op
GitHub. Controleer die en publiceer hem daar zelf. Met "Run workflow" op GitHub draai je dezelfde tests en maak je de bundels
zonder release, om ze te proberen.

## Het versienummer

Het nummer staat niet in een bestand: de [axion-release-plugin]({{ axion_release_url }}){:target=_blank} haalt het uit de tag.
Na de tag `v0.1.0` krijgen de volgende commits de versie `0.1.1-SNAPSHOT`, tot er een nieuwe tag is. Zo zie je de versie:

```shell
./gradlew currentVersion
```
