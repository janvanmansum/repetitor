# Een versie uitbrengen

GitHub Actions (`.github/workflows/ci.yml`) draait bij elke push de tests op Linux, Windows en macOS. Voor een nieuwe
versie: pas `version` in `build.gradle.kts` aan, commit, en push een tag met hetzelfde nummer:

```shell
git tag v0.1.0 && git push origin v0.1.0
```

Dan worden de bundels voor alle systemen gemaakt en klaargezet als concept-release op GitHub. Controleer die en
publiceer hem daar zelf. Met "Run workflow" op GitHub maak je de bundels zonder release, om ze te proberen.
