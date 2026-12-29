# Policies for AI agents

Rules for AI agents that work on `repetitor`. How to build the project, and how the code is organized, is in
[docs/en/development.md](docs/en/development.md).

## Git

- Commit only when asked, and push only when asked. A request to commit is not a request to push.
- Do not ask after every change whether it should be committed or pushed.
- Write commit messages in English, with a first line that says what changes for the user or the developer.
- Pushing a tag that starts with `v` makes a draft release. Never do that without being asked, and so do not run
  `./gradlew release` either: it makes the next tag and pushes it.

## Code

- Names, comments, program messages and test names are in English, with American spelling.
- Use triple quotes (`"""`) for a string with double quotes that would otherwise have to be escaped, except when the string
  is only a double quote: `"\""`.
- Write text of several lines, such as the contents of a file, as a multi-line string with `trimIndent()`, not with `\n`.
- Start a string with triple quotes with `$$"""` when the text has a literal `$`.
- Lay out XML in a string over several lines, with indentation, such as the score in `BeatTrackTest`. Small elements
  (`<Tempo><tempo>2</tempo></Tempo>`) and short snippets stay on one line. In tests, `compactXml` removes the white space
  between the tags again.
- XML that would take more than 200 lines goes in a resource file that is read, not in a string.
- Reading scores, deciding what to make and calling MuseScore belong in `core`; `cli` has only the commands.
- The user's score is never changed: `repetitor` works on temporary copies. Keep it that way, and try out exports on a copy
  of a score, in a temporary directory.
- The program has to work on Linux, Windows and macOS. Do not assume Unix paths or line endings, in tests either.
- Run `./gradlew reformatChanged` after changing Kotlin code: `build` fails if a changed file is not formatted. It uses
  IntelliJ IDEA with the code style in `docs/resources/code-style.xml`. Do not add an `.editorconfig`: it overrides that file.
- Every source file has a license header. `./gradlew spotlessApply` adds it; put comments below the header and the first
  line of code, because Spotless replaces everything above that line.
- The YAML files in `core/src/main/resources` get no license header: `config --init` copies them to the user's settings.
- Run `./gradlew build` before calling a change finished. It runs the tests, and checks the
  license headers and the formatting.

## Documentation

- The English text (`docs/en`, with American spelling) is the master. Dutch (`docs/nl`) and any other languages follow it:
  when the English text changes, also when the user edited it, update the translations to match. Work the other way
  around only when the user explicitly asks for that.
- Give a page the same file name in all languages. Menu names are in `mkdocs.yml`, with their translations.
- When an option, a setting or the behavior of the program changes, change the documentation with it.
- Addresses of other websites are variables under `extra:` in `mkdocs.yml`, and those links open in a new tab:
  `[MkDocs]({{ mkdocs_url }}){:target=_blank}`. Links between pages are ordinary links: `[Usage](usage.md)`.
- Put commands, options, settings and file names in code style in running text, and so also `repetitor` itself. Headings
  are the exception.
- Code blocks with commands have to fit on the page without scrolling sideways: put the explanation on a line of its own
  above the command, and mark the block as `bash`.
- Run `mkdocs build --strict` after a change. It does not notice a misspelled variable; the `docs.yml` workflow does.
- Keep the notes that say the documentation was made with AI. Do not write that a person has reviewed something unless
  that is so.

## Honesty and privacy

- Say what was tested and what was not. Exporting on Windows and macOS, for example, cannot be tested on Linux.
- Do not put email addresses or other personal details in files, except the name in the license header.
