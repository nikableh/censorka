# Censorka

An offline image redaction editor for Android, with its logic in a Kotlin Multiplatform library so other native clients can follow. Application id `moe.nikableh.censorka`, MIT license, `main` branch.

The six milestones in docs/architecture.md are done. Work from here is changes to a finished app: fixes, design tweaks and features the user asks for.

## Read first

- [docs/code-map.md](docs/code-map.md) says where things are, how an edit goes through the code and where each kind of change starts. Read it before any code change
- [docs/architecture.md](docs/architecture.md) is the spec and the record of decisions. It is long, so list its headings and read the sections for the part you are changing. The "results" sections say why the code is the way it is. Always read "Not in scope" and "Ideas for later" before proposing or building a feature
- [docs/theme.md](docs/theme.md) and [docs/theme-tokens.json](docs/theme-tokens.json) hold every colour, type style, shape, spacing and size. The JSON wins over the tables
- The screens are on the design canvas linked in docs/architecture.md, under "Design and assets". Read it fresh with the claude-artifacts tools and never publish to it. If the tools are missing and the change depends on a frame, ask the user for an export of it
- [docs/releasing.md](docs/releasing.md) covers signing, releases and the Baseline Profile
- [branding/](branding/) holds the finished launcher and store icons
- [docs/research/](docs/research/) holds the evidence behind the decisions. Read it when a decision needs its reason, not by default

## Making a change

- Find the cause before the fix. Say which layer owns the behaviour, and change it there. A special case in a screen for something the domain or the ViewModel decides is the wrong fix
- Look for the function, component or token that already does the job, and extend it. When a second place needs the same thing, move it to one shared place in the same change. Do not copy it
- When the structure is in the way, change the structure first in its own commit with no change in behaviour, then make the change. Do not stack a flag or a workaround on top
- Replace, do not add beside. Remove the code, strings, tests and doc lines the change makes obsolete
- A bug fix comes with a test that failed before it. New logic goes in `shared` with a `commonTest`
- Add no layer, option or interface that nothing uses yet
- For a change to what the user sees, record the screenshots and look at every one that changed
- Update docs/architecture.md in the same commit when a decision changes, and docs/code-map.md when things move. Correct the line that is now wrong wherever it stands. Do not append a dated note under it

## Who decides

The user decides direction: what the app does, what is in scope, how it looks, and anything that breaks a format. When the spec contradicts itself, a frame contradicts it or a request conflicts with a product decision in it, say what you found, what the doc says and the options, then wait. Update the doc once they decide. A request that only changes how something works, with a clear result in mind, is the decision. Build it and correct the doc.

Operational details are yours: thresholds, names, test cases, internal structure. Decide, record it where it matters and mention it in a line at most.

Looks and common sense come before the Material 3 spec. When a request breaks M3, say so in one line and build it anyway. Never squeeze spacing or drop text to make a page fit. Pages scroll.

Never build anything listed under "Not in scope", even as a stub. An entry in "Ideas for later" needs a plan the user has agreed to first.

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
- `ProjectRulesTest` enforces several of these and a 700 line limit per source file outside the tests. When it fails, change the code. Never raise a limit or add an exception to pass
- The design side owns docs/theme.md and docs/theme-tokens.json. Never edit them from app work. Use the nearest token first. When a screen really needs a value no token has, report it to the user, who passes it to the Designer session
- No `INTERNET` permission, no Google Play libraries, no Firebase. A CI check fails on `INTERNET` in the merged manifest
- `draft.json`, `templates.json` and the settings file are contracts. A format change bumps `formatVersion`, reads older versions with defaults and adds a fixture
- Export never copies a metadata block. It re-encodes pixels into a fresh file
- No release candidate dependencies in a release build

## Build and test

Gradle runs on JDK 21 through `JAVA_HOME`. The Android SDK needs platform `android-37.2` and build-tools 36.0.0. On Windows use `.\gradlew.bat` in place of `./gradlew`.

- `./gradlew check` is the full check. It runs Spotless (ktlint with compose-rules), Android Lint on the app and on `shared`, the `shared` tests, the app's unit tests and the release manifest check that fails on `INTERNET`
- `./gradlew :shared:testAndroidHostTest` runs the `shared` tests. `commonTest` runs as Android host tests, because Android is the only target
- `./gradlew spotlessApply` fixes formatting. A compose-rules finding has to be fixed by hand
- `./gradlew :androidApp:installDebug` installs the debug build on a running emulator or device. Add `-Pcensorka.debugSuffix=true` to install it beside a release build as `moe.nikableh.censorka.debug`
- `./gradlew buildHealth` writes dependency advice to `build/reports/dependency-analysis/`. It is advisory and not part of `check`
- `./gradlew :androidApp:generateBaselineProfile` rewrites the committed Baseline Profile on a connected phone or emulator. It deletes Censorka's data there. Signing and releases are in [docs/releasing.md](docs/releasing.md)
- Lint baselines are `androidApp/lint-baseline.xml` and `shared/lint-baseline.xml`. Both are empty. Fix new findings instead of adding them

`./gradlew :androidApp:testDebugUnitTest -Proborazzi.test.record=true` records the Roborazzi screenshots into `androidApp/src/test/screenshots`. Compare a changed image with its frame by eye. `verifyRoborazzi` stays out of `check`, because images recorded on Windows may differ on Linux CI.

## Git

- Commit locally on `main` when a coherent piece of work is done. Never push, open pull requests or touch the remote unless the user says so in those words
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

End each piece of work with what changed, a "verified" list and a "not verified" list. A passing build is not a visual, device or runtime check.
