# Releasing a version

On every push, GitHub Actions (`.github/workflows/ci.yml`) runs the tests on Linux, Windows and macOS. For a new version:
change `version` in `build.gradle.kts`, commit, and push a tag with the same number:

```shell
git tag v0.1.0 && git push origin v0.1.0
```

The bundles for all systems are then made and prepared as a draft release on GitHub. Check it and publish it there
yourself. With "Run workflow" on GitHub you make the bundles without a release, to try them out.
