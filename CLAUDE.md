# Censorka

An offline image redaction editor for Android, with its logic in a Kotlin Multiplatform library so other native clients can follow. Application id `moe.nikableh.censorka`, MIT license, `main` branch.

The six milestones in docs/architecture.md are done. Work from here is changes to a finished app: fixes, design tweaks and features the user asks for.

## Read first

- [docs/code-map.md](docs/code-map.md) says where things are, how an edit goes through the code and where each kind of change starts. Read it before any code change
- [docs/architecture.md](docs/architecture.md) is the spec and the record of decisions. It is long, so list its headings and read the sections for the part you are changing. The "results" sections say why the code is the way it is. Always read "Not in scope" and "Ideas for later" before proposing or building a feature
- [docs/theme.md](docs/theme.md) and [docs/theme-tokens.json](docs/theme-tokens.json) hold every colour, type style, shape, spacing and size. The JSON wins over the tables
- The screens are on the design canvas linked in docs/architecture.md, under "Design and assets". It is a clickable prototype of the app in the light theme. Read it fresh with the claude-artifacts tools. A change to what the user sees updates the frames it touches in the same piece of work. If the tools are missing and the change depends on a frame, ask the user for an export of it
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
- Judge a file by what it does, not by its length. One algorithm or one screen can be long. Split a file when it holds concerns that change for different reasons
- For a change to what the user sees, record the screenshots and look at every one that changed
- Update docs/architecture.md in the same commit when a decision changes, and docs/code-map.md when things move. Correct the line that is now wrong wherever it stands. Do not append a dated note under it

## When the spec is wrong

Stop and report. That covers a check that disagrees with docs/architecture.md, a design frame that contradicts it, and a decision it does not cover. Give what you found, what the doc says and the options, then wait for the user. Update the doc once they decide.

Never build anything listed under "Not in scope", even as a stub.

## Saved data survives every update

This is non-negotiable. Someone who updates from any released version, however many they skip, keeps every draft and every setting. No feature or cleanup is worth breaking that. When a change seems to need it, stop and ask the user.

It covers `draft.json`, the files beside it, `settings.json`, the added fonts, and the places they are kept in.

- Every format change is backwards compatible and bumps `FORMAT_VERSION`. The reader takes every version from `OLDEST_VERSION`, which is what v1.0.0 writes and never goes up
- A new field has a default that means what its absence meant. One without a default makes every older draft unreadable
- Never rename, remove or reuse a key, a type or an enum value that an older file may hold. When a meaning has to change, convert the old value on read, by the file's version. That goes for rules outside the file too, such as **Flat page size**, when they decide what a stored number means
- When files move, the app finds them in the old place and moves them, as `FileDraftRepository.prepare` does
- `shared/src/commonTest/fixtures/released` holds what released versions wrote. Never edit or delete a file there. When `ReleasedFormatsTest` fails, change the code, not the test. A key goes on its `dropped` list only when it held nothing the user made or chose
- A new kind of step, shape or style also goes into `DraftFixtures`, since that draft is what gets frozen at a release

## Rules that are easy to break

- `shared/commonMain` has no Compose, no `Context`, no `Resources`, no `Bitmap` and no `java.io.File`
- Shared code never emits user-facing text. It emits typed message keys, and the app resolves them from `strings.xml` in en, ru, uk, sr and b+sr+Latn. Counts use `<plurals>`
- One ViewModel per screen in `shared`, exposing one `StateFlow<XxxUiState>`. Screens take state and callbacks, never the ViewModel
- No event streams. Messages, dialogs and navigation triggers are fields in `UiState` that the UI clears through a callback
- Every action the ViewModel may refuse has `Available` or `Unavailable(reason)`, and the UI shows the reason. Nothing refuses silently
- Writes report failure through state. Catch specific exceptions and always rethrow `CancellationException`
- No hardcoded dispatchers, no `GlobalScope`, no coroutines launched in `init`
- Constructor injection everywhere. Graphs, bindings and providers live in graph files. Outside them, Metro appears only as `@Inject` on a constructor, `@AssistedInject` with its `@Assisted` parameter on a ViewModel that takes a `SavedStateHandle` or a `DraftId`, the `Application` creating the graph, and the metrox ViewModel factory, `metroViewModel()` and `assistedMetroViewModel()` in the app
- No raw colour, `dp` or `sp` in a screen. Use the theme tokens
- `ProjectRulesTest` enforces several of these. When it fails, change the code, not the test
- The session that changes the app also updates the design: the canvas frames the change touches, docs/theme.md and docs/theme-tokens.json. Use the nearest token first. When a screen really needs a new value, add it to docs/theme-tokens.json, then docs/theme.md and the Kotlin theme, in the same change
- No `INTERNET` permission, no Google Play libraries, no Firebase. A CI check fails on `INTERNET` in the merged manifest
- Export re-encodes pixels into a fresh file. With Keep metadata on it copies the original's metadata through `PhotoMetadata.forCopy`, which drops anything that holds a second picture
- No release candidate dependencies in a release build

## Build and test

Gradle runs on JDK 21 through `JAVA_HOME`. The Android SDK needs platform `android-37.2` and build-tools 36.0.0. On Windows use `.\gradlew.bat` in place of `./gradlew`.

- `./gradlew check` is the full check. It runs Spotless (ktlint with compose-rules), Android Lint on the app and on `shared`, the `shared` tests, the app's unit tests and the release manifest check that fails on `INTERNET`
- While working, run only the tests related to the change, such as `./gradlew :shared:testAndroidHostTest --tests "*CropEditTest"` or `./gradlew :androidApp:testDebugUnitTest --tests "*SelectionGestureTest"`. Do not run a whole test suite or `./gradlew check` at the end of a change
- Run `./gradlew check` only when the user asks to merge into `main`, before `main` moves, on the code that will land there. If it fails, fix the cause with the related tests, then run it again. Until then, list it under "not verified"
- `./gradlew :shared:testAndroidHostTest` runs the `shared` tests. `commonTest` runs as Android host tests, because Android is the only target
- `./gradlew spotlessApply` fixes formatting. A compose-rules finding has to be fixed by hand
- For your own work, such as compiling and trying a change on an emulator, use the debug build, `./gradlew :androidApp:assembleDebug`. After a one-file edit in the app it takes about 20 seconds, and the optimized one 70 to 90
- Any build you send or hand to the user is the dev build, without being asked. It is the release build with its optimizations under the id `moe.nikableh.censorka.dev`, named Censorka Dev, with a construction ribbon across the icon, and signed with the Android debug key, so it installs beside the store's and keeps its own drafts and settings. Never send a debug build. Run `./gradlew :androidApp:assembleDev`, which leaves it in `androidApp/build/outputs/apk/dev/`, and check that it starts on an emulator before sending it. Build it once, when the work is ready to try, not after every edit
- `./gradlew :androidApp:installDebug` installs the debug build on a running emulator or device. It has the dev build's id, name and icon, so each installs over the other and keeps the data
- `./gradlew buildHealth` writes dependency advice to `build/reports/dependency-analysis/`. It is advisory and not part of `check`
- `./gradlew :androidApp:generateBaselineProfile` rewrites the committed Baseline Profile on a connected phone or emulator. It deletes Censorka's data there. Signing and releases are in [docs/releasing.md](docs/releasing.md)
- Lint baselines are `androidApp/lint-baseline.xml` and `shared/lint-baseline.xml`. Both are empty. Fix new findings instead of adding them

`./gradlew :androidApp:testDebugUnitTest --tests "*ExportScreenshotTest" -Proborazzi.test.record=true` records the Roborazzi screenshots into `androidApp/src/test/screenshots`. Name the tests of the screens the change touches, since without `--tests` it runs the whole suite. Compare a changed image with its frame by eye. `verifyRoborazzi` stays out of `check`, because images recorded on Windows may differ on Linux CI.

## Git

- Commit locally on the branch the session started on when a coherent piece of work is done. Merge into `main` only when the user says so. Never push, open pull requests or touch the remote unless the user says so in those words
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
