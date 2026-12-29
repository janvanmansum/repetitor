# Releasing a version

GitHub Actions (`.github/workflows/ci.yml`) runs the tests on Linux and Windows for every pull request and every push to
`master`. On macOS they only run for a release, because GitHub often has no macOS computer available. For a new version, put
a tag with the number on the latest commit of `master`, and push the tag:

```shell
git tag v0.1.0 && git push origin v0.1.0
```

The tests then run on all three systems. If they pass, the bundles are made and prepared as a draft release on GitHub. Check
it and publish it there yourself. With "Run workflow" on GitHub you run the same tests and make the bundles without a
release, to try them out.

## The version number

The number is not in a file: the [axion-release plugin]({{ axion_release_url }}){:target=_blank} takes it from the tag. After
the tag `v0.1.0`, the next commits get the version `0.1.1-SNAPSHOT`, until there is a new tag. To see the version:

```shell
./gradlew currentVersion
```
