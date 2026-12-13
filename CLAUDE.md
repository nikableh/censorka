# Censorka

An offline image redaction editor for Android, with its logic in a Kotlin Multiplatform library so other native clients can follow. Application id `moe.nikableh.censorka`, MIT license, `main` branch.

## Read first

- [docs/architecture.md](docs/architecture.md) is the spec. Start with "For the agent implementing this", "Not in scope" and "Build order"
- [docs/theme.md](docs/theme.md) and [docs/theme-tokens.json](docs/theme-tokens.json) hold every colour, type style, shape, spacing and size. The JSON wins over the tables
- The screens are on the design canvas linked in docs/architecture.md, under "Design and assets". Read it fresh with the claude-artifacts tools and never publish to it
- [branding/](branding/) holds the finished launcher and store icons
- [docs/research/](docs/research/) holds the evidence behind the decisions. Read it when a decision needs its reason, not by default

## When the spec is wrong

Stop and report. That covers a check that disagrees with docs/architecture.md, a design frame that contradicts it, and a decision it does not cover. Give what you found, what the doc says and the options, then wait for the user. Update the doc once they decide.

Never build anything listed under "Not in scope", even as a stub.

## Rules that are easy to break

- `shared/commonMain` has no Compose, no `Context`, no `Resources`, no `Bitmap` and no `java.io.File`
- Shared code never emits user-facing text. It emits typed message keys, and the app resolves them from `strings.xml` in en, ru, uk, sr and b+sr+Latn. Counts use `<plurals>`
- One ViewModel per screen in `shared`, exposing one `StateFlow<XxxUiState>`. Screens take state and callbacks, never the ViewModel
- No event streams. Messages, dialogs and navigation triggers are fields in `UiState` that the UI clears through a callback
- Every action the ViewModel may refuse has `Available` or `Unavailable(reason)`, and the UI shows the reason. Nothing refuses silently
- Writes report failure through state. Catch specific exceptions and always rethrow `CancellationException`
- No hardcoded dispatchers, no `GlobalScope`, no coroutines launched in `init`
- Constructor injection everywhere. Graphs, bindings and providers live in graph files. Outside them, Metro appears only as `@Inject` on a constructor, the `Application` creating the graph, and the metrox ViewModel factory and `metroViewModel()` in the app
- No raw colour, `dp` or `sp` in a screen. Use the theme tokens
- Never edit docs/theme.md or docs/theme-tokens.json. They are copies of the design tools' originals, and the next copy from the design side overwrites any edit made here. If a screen needs a value no token has, report it to the user as a spec gap
- No `INTERNET` permission, no Google Play libraries, no Firebase. A CI check fails on `INTERNET` in the merged manifest
- `draft.json`, `templates.json` and the settings file are contracts. A format change bumps `formatVersion`, reads older versions with defaults and adds a fixture
- Export never copies a metadata block. It re-encodes pixels into a fresh file
- No release candidate dependencies in a release build

## Build and test

Gradle runs on JDK 21 through `JAVA_HOME`. The Android SDK needs platform `android-37.2` and build-tools 36.0.0. On Windows use `.\gradlew.bat` in place of `./gradlew`.

- `./gradlew check` is the full check. It runs Spotless (ktlint with compose-rules), Android Lint on the app and on `shared`, the `shared` tests and the release manifest check that fails on `INTERNET`
- `./gradlew :shared:testAndroidHostTest` runs the `shared` tests. `commonTest` runs as Android host tests, because Android is the only target
- `./gradlew spotlessApply` fixes formatting. A compose-rules finding has to be fixed by hand
- `./gradlew :androidApp:installDebug` installs the debug build on a running emulator or device. Add `-Pcensorka.debugSuffix=true` to install it beside a release build as `moe.nikableh.censorka.debug`
- `./gradlew buildHealth` writes dependency advice to `build/reports/dependency-analysis/`. It is advisory and not part of `check`
- `./gradlew :androidApp:generateBaselineProfile` rewrites the committed Baseline Profile on a connected phone or emulator. It deletes Censorka's data there. Signing and releases are in [docs/releasing.md](docs/releasing.md)
- Lint baselines are `androidApp/lint-baseline.xml` and `shared/lint-baseline.xml`. The app baseline is empty. Fix new findings instead of adding them

`./gradlew :androidApp:testDebugUnitTest -Proborazzi.test.record=true` records the Roborazzi screenshots into `androidApp/src/test/screenshots`. Compare a changed image with its frame by eye. `verifyRoborazzi` stays out of `check`, because images recorded on Windows may differ on Linux CI.

## Git

- Commit locally on `main` when a milestone or a coherent piece of one is done. Never push, open pull requests or touch the remote unless the user says so in those words
- Commit subjects are capitalized, have no prefix and no trailing period, and stay under about 65 characters. Add a body only when the subject alone would mislead. Match the style of `git log`
- No AI or Claude attribution anywhere. No `Co-Authored-By` trailers, no "Generated with" lines
- Code comments are rare and say why, not what

## Writing

For docs, comments and commit messages:

- No em dashes or en dashes. Use a full stop or a comma
- Colons only before a list or an example
- Sentence case headings, straight quotes
- Plain words. Say what the code does, with numbers where they exist

## Reporting

End each milestone with what works, a "verified" list and a "not verified" list. A passing build is not a visual, device or runtime check.
