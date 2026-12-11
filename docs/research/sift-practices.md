# What Censorka can take from Sift

Read on 2026-12-10. Nothing in Sift was built, run or changed for this report.

## Where the evidence comes from

Sift is three codebases, and a practice can sit in one of them only. Every claim below names its source.

| Label | Ref | What it is |
|---|---|---|
| main | `main` at `30bc740` | Shipped 1.0.0 plus previews. One app module, one view model, file-based storage, no tests |
| roadmap | `claude/architecture-roadmap` at `bba7af7`, unmerged | `main` plus JVM tests, reported write failures, visible action guards, architecture rules in CLAUDE.md, a preview diff tool |
| rewrite | `claude/eloquent-goldberg-cf52c4` at `b27477e`, unmerged | A by-the-book rewrite from 2026-11-19: version catalog, Hilt, Room 3, DataStore, Navigation 3, a view model per screen |

Sift's own [architecture assessment](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/docs/architecture-assessment-2026-12-04.md) judged `v1.0.0` and concluded the rewrite should not be merged. That file is untracked in the rewrite worktree. Its line numbers refer to `v1.0.0`, so this report cites the current trees instead and uses the assessment only for history and reasons.

Links are relative to this file. `main` links point at the Sift checkout. Branch links point at the worktree that has the branch checked out, `.claude/worktrees/architecture-roadmap` for roadmap and `.claude/worktrees/progress-bar-redesign-c44437` for rewrite. Worktrees get deleted, so the ref and SHA above are the durable pointer.

Each practice carries one KMP mark:

- **shared KMP module**: the practice belongs in the shared logic library as it is
- **Android app only**: the practice stays in the Android client
- **needs a KMP equivalent**: the idea carries over, the library or API does not. The equivalent is named where known

Library names given as KMP equivalents were not checked against current docs in this session. The parallel [Google guidance report](google-guidance.md) is the place to confirm them.

## Top recommendations, ranked

1. **Screens take a state contract, not the view model.** On main every screen takes `SiftUi`, an interface, and previews pass `PreviewSift` with plain defaults ([SiftUi.kt:13](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftUi.kt#L13), [Previews.kt:132](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Previews.kt#L132)). That one seam gave Sift previews of every screen and dialog. For Censorka, make the contract an immutable state object plus callbacks, defined in the shared module. *State types: shared KMP module. Previews: Android app only.*
2. **Give each screen its own state holder.** Sift's single shared state made a screen sliding out show the next screen's data, and the fixes are still in the code ([Access.kt:112](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Access.kt#L112), [PickerScreen.kt:162](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/PickerScreen.kt#L162)). The rewrite's per-entry view models fixed that ([rewrite SiftApp.kt:72](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/app/SiftApp.kt#L72)). *needs a KMP equivalent: a multiplatform ViewModel in the shared module.*
3. **Treat stored files as a contract with fixture tests.** Roadmap states that every released format must still read and that a new line shape gets a fixture ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)), and `StoreTest` replays every older queue line format ([StoreTest.kt:40](../../../sift/.claude/worktrees/architecture-roadmap/app/src/test/kotlin/moe/nikableh/sift/StoreTest.kt#L40)). *shared KMP module.*
4. **Writes report failure, and actions never refuse silently.** Roadmap made `writeAtomic` return a result, reports a failed queue save once through `Store.onQueueUnsaved`, and makes a blocked action either wait or say why ([roadmap Store.kt:474](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L474), [roadmap SiftViewModel.kt:510](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L510), [:527](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L527)). *shared KMP module.*
5. **Test on the JVM with real temp folders and fakes at the platform seam, no mocks.** Roadmap has 42 JUnit tests on `Store`, `Mover` and the selection grouping, including a randomized check against a full rebuild ([SelectionGroupsTest.kt:34](../../../sift/.claude/worktrees/architecture-roadmap/app/src/test/kotlin/moe/nikableh/sift/SelectionGroupsTest.kt#L34)). The rewrite puts the one platform call behind `FileOps` and swaps in `JvmFileOps` in tests ([FileOps.kt:11](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/data/moves/FileOps.kt#L11), [TestDb.kt:19](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/test/kotlin/moe/nikableh/sift/data/TestDb.kt#L19)). Neither branch uses a mocking library. *shared KMP module, in `commonTest`.*
6. **Make long, risky operations crash-safe with a journal.** `Mover` announces each rename in a `.next` file before it happens, and `settle` writes the line a killed run owed ([Mover.kt:128](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Mover.kt#L128)). A run marker names the batch so the next launch can recover it ([Store.kt:122](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L122)). *shared KMP module, with file I/O behind an interface.*
7. **Keep process-scoped work out of the view model.** `MoveRunner` owns a Move for the process, and a later view model picks up its outcome ([MoveRunner.kt:22](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveRunner.kt#L22), [SiftViewModel.kt:262](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L262)). The foreground service only keeps the process alive, and the run works without it ([MoveService.kt:23](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveService.kt#L23)). *Runner: shared KMP module. Service: Android app only.*
8. **Ship releases from a tag with a pinned certificate and an attestation.** The workflow checks the tag against `versionName`, fails if the APK is not signed by the production key, attests provenance and publishes the R8 mapping ([release.yml:83](../../../sift/.github/workflows/release.yml#L83), [:115](../../../sift/.github/workflows/release.yml#L115)). *Android app only.*
9. **Commit the Baseline Profile and generate it from a seeded device.** The generator seeds its own photos and walks first-run, so it needs no prepared phone ([BaselineProfileGenerator.kt:48](../../../sift/baselineprofile/src/main/kotlin/moe/nikableh/sift/baselineprofile/BaselineProfileGenerator.kt#L48)), and the release build reads the committed file ([app/build.gradle.kts:62](../../../sift/app/build.gradle.kts#L62)). *Android app only.*
10. **Write the rules down where agents read them.** Roadmap's CLAUDE.md lists the architecture rules, the hidden contracts and how to test and preview ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)), and `tools/previews.py` renders every preview before and after a change and compares the PNGs ([previews.py](../../../sift/.claude/worktrees/architecture-roadmap/tools/previews.py)). *Repo-wide.*

## Module and package layout

**main.** Two Gradle modules, `:app` and `:baselineprofile` ([settings.gradle.kts](../../../sift/settings.gradle.kts)). All app code sits in one package with a `ui` subpackage: 31 files, data objects at the top level next to the view model ([MainActivity.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MainActivity.kt), [Store.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt), [ui/SiftApp.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SiftApp.kt)). There is no domain layer.

**Dependency direction on main runs both ways.** `MoveRunner`, a data object, imports a UI text helper and Compose state ([MoveRunner.kt:13](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveRunner.kt#L13)). The view model imports a UI constant ([SiftViewModel.kt:30](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L30)). `Pages`, the review viewer's bitmap window, holds Compose snapshot state ([Pages.kt:16](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Pages.kt#L16)).

**rewrite.** Packages by layer and then by feature: `data/` with `db`, `queue`, `moves`, `settings`, `media`, `legacy`; `domain/` with use cases; `di/`; `ui/<feature>/` with a screen and a view model each ([Route.kt](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/navigation/Route.kt), [MoveUseCases.kt](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/domain/MoveUseCases.kt), [AppModule.kt](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/di/AppModule.kt)). The assessment counted 75 files and 11,763 lines for fewer features than main ([assessment](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/docs/architecture-assessment-2026-12-04.md)).

**For Censorka.** Use the rewrite's direction (UI depends on domain, domain on data, nothing points back), with the module boundary doing the enforcing: a `shared` KMP module for state, domain and data, and an Android `app` module for Compose, platform services and navigation. *Layout: shared KMP module plus Android app only.*

## State management

**main uses one view model as an MVVM store of Compose snapshot state.** `SiftViewModel` is an `AndroidViewModel` with about 48 `mutableStateOf` properties and public functions as intents ([SiftViewModel.kt:105](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L105)). Screens call `vm.assign(dest)` and read `vm.photos` directly. The reason it stays on snapshot state is specific to Sift: the photo pager expects the identical `Bitmap` back in the same frame, which a `Flow` hop would break ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)). Do not carry that rule into Censorka unless Censorka has the same same-frame need.

**Navigation, dialogs and gates are sealed types.** `Screen`, `Dialog` and `Gate` are sealed interfaces or enums ([SiftViewModel.kt:32](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L32), [:42](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L42), [:73](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L73)). `gate` derives which full-screen state to show from the rest ([SiftUi.kt:71](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftUi.kt#L71)). *shared KMP module.*

**One-off events go through a `MutableSharedFlow<String>`.** The app shell collects it and drops duplicates already waiting ([SiftApp.kt:48](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SiftApp.kt#L48)). The strings are built in the view model, in English ([roadmap SiftViewModel.kt:527](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L527)).

**rewrite uses UDF with `StateFlow`.** Each screen has an immutable `UiState` data class, and the view model combines repository flows with `stateIn` ([HomeViewModel.kt:37](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/home/HomeViewModel.kt#L37), [:79](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/home/HomeViewModel.kt#L79)). Dialogs are a nullable sealed field with `dismissDialog()` ([HomeViewModel.kt:151](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/home/HomeViewModel.kt#L151)), and messages are a `@StringRes` field the screen clears after showing. Each screen's own Scaffold hosts its own `SnackbarHost`, and there is no app-wide message flow ([ui-rewrite-brief.md](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/docs/ui-rewrite-brief.md)). The same brief bans passing the view model below the screen composable.

**Action availability is state.** The assessment found buttons that stayed enabled while the view model silently returned ([SiftViewModel.kt:323](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L323) is one such `if (busy) return`). Roadmap's rule is that a control is disabled while busy, waits and then runs, or says why ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)). The rewrite's use cases still refuse silently ([MoveUseCases.kt:47](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/domain/MoveUseCases.kt#L47)).

**For Censorka.** Per-screen view models in the shared module that expose `StateFlow<UiState>`, intents as functions, dialogs as a sealed field, events as typed values (not strings), a snackbar host and message state per screen, and `canX` flags for every action that can be refused. *needs a KMP equivalent: the AndroidX ViewModel and lifecycle libraries publish multiplatform artifacts; a Swift client needs a bridge to collect `StateFlow` (SKIE or KMP-NativeCoroutines are the usual names).*

## Navigation

**main hand-builds the back stack.** It is a `mutableStateListOf<Screen>` in the view model, drawn with `AnimatedContent` over a `SeekableTransitionState`, and `PredictiveBackHandler` drags the slide with the finger ([SiftViewModel.kt:108](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L108), [SiftApp.kt:62](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SiftApp.kt#L62), [:73](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SiftApp.kt#L73)). Only Home keeps saved state across screens ([SiftApp.kt:127](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SiftApp.kt#L127)), and the back stack does not survive process death.

**rewrite uses Navigation 3.** Routes are `@Serializable` `NavKey`s, a small `Navigator` interface is all a screen sees, and `NavDisplay` gets a saveable-state and a view-model-store decorator per entry ([Route.kt:8](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/navigation/Route.kt#L8), [:33](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/navigation/Route.kt#L33), [rewrite SiftApp.kt:48](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/app/SiftApp.kt#L48)). View models never navigate; a finished action is state the screen reacts to ([ui-rewrite-brief.md](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/docs/ui-rewrite-brief.md)).

**For Censorka.** Navigation 3 with the rewrite's `Navigator` seam. *Android app only for now: each native client owns its navigation, and the shared module exposes state, not routes.*

## Dependency injection

**main has none.** Data lives in Kotlin `object`s, and the view model is created with `by viewModels()` ([MainActivity.kt:20](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MainActivity.kt#L20), [Store.kt:15](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L15)).

**rewrite uses Hilt with KSP.** It provides qualified dispatchers and an application `CoroutineScope` for process-scoped work ([AppModule.kt:46](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/di/AppModule.kt#L46), [:61](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/di/AppModule.kt#L61)). The assessment's verdict for Sift was a hand-written `AppContainer` of about 40 lines instead, because the graph is small ([assessment](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/docs/architecture-assessment-2026-12-04.md)).

**For Censorka.** Keep injected dispatchers and an application scope. *needs a KMP equivalent: Hilt is Android only. Koin, kotlin-inject and Metro are the multiplatform names, or a manual container in common code.*

## Concurrency

- **Snapshot in, compute off thread, swap in.** Work leaves the main thread through `viewModelScope.launch { withContext(Dispatchers.IO) { ... } }`, builds a complete result there and assigns it in one step ([SiftViewModel.kt:262](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L262)). Inputs are copied on the main thread first ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)). *shared KMP module.*
- **Stale results are dropped.** Async work checks a generation counter or path before it lands ([SiftViewModel.kt:1232](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L1232)). *shared KMP module.*
- **Ordered writes on one thread.** `Store` queues every write on a single-thread executor ([Store.kt:24](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L24)). *needs a KMP equivalent: a coroutine dispatcher limited to parallelism 1, or a `Mutex`.*
- **Process scope.** `MoveRunner` has its own `SupervisorJob` scope on `Dispatchers.Main.immediate` ([MoveRunner.kt:38](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveRunner.kt#L38)). The rewrite injects it as `@ApplicationScope` ([AppModule.kt:61](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/di/AppModule.kt#L61)). *shared KMP module.*
- **"Main thread only" is a comment, not a check.** `Store`, `MoveRunner` and the view model rely on it ([Store.kt:14](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L14), [MoveRunner.kt:17](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveRunner.kt#L17)). The rewrite added StrictMode in debug builds to catch main-thread disk work ([SiftApplication.kt:41](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/SiftApplication.kt#L41)). *StrictMode: Android app only.*

## Error handling

- **main swallows write failures.** `markRunning` and `writeAtomic` catch and ignore every exception ([Store.kt:122](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L122), [:377](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L377)).
- **roadmap reports them.** `writeAtomic` returns a `Boolean`, a failed queue write calls `onQueueUnsaved` once, and the view model shows a storage-full message ([roadmap Store.kt:474](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L474), [:403](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L403), [roadmap SiftViewModel.kt:260](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L260)). A run starts only once its marker is on disk ([roadmap Store.kt:172](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L172)).
- **Results carry partial failure.** `Mover.Result` lists settled, failed and cancelled items instead of throwing ([Mover.kt:19](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Mover.kt#L19)), and the UI shows them in a dialog ([SiftViewModel.kt:42](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L42)).
- **Damaged storage is set aside, not overwritten** on roadmap (commit `413d706`), and the rewrite's DataStore uses a corruption handler ([AppModule.kt:93](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/di/AppModule.kt#L93)).

*All shared KMP module.*

## Persistence

**main stores plain files in `filesDir`.** Settings are `config.json`, the queue is `pending.log` with one JSON line per decision where the last line for a path wins, and each Move writes a journal ([Store.kt:98](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L98), [:203](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L203)). Old formats keep reading because new fields read with defaults ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)). Atomic writes go through a temp file and `fd.sync()` ([Store.kt:377](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L377)). Backup is off and data extraction rules exclude the data, because the files name paths on one phone ([AndroidManifest.xml:27](../../../sift/app/src/main/AndroidManifest.xml#L27)).

**rewrite moved to Room 3 and DataStore.** It has exported schemas, a `@Serializable` settings object and a one-time importer for the old files ([app/build.gradle.kts:78](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/build.gradle.kts#L78), [SiftDatabase.kt:17](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/data/db/SiftDatabase.kt#L17), [Settings.kt:15](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/data/settings/Settings.kt#L15)). Its queue table holds one destination per photo, so the importer would drop every extra destination from 1.0.0 data, which is the main reason the assessment said not to merge ([assessment](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/docs/architecture-assessment-2026-12-04.md)).

**For Censorka.** Pick the storage once, version it from the first release, and add a fixture test per format before shipping. *needs a KMP equivalent: `org.json` becomes kotlinx.serialization, `java.io.File` becomes kotlinx-io or Okio, and Room and DataStore both have multiplatform artifacts if Censorka wants them.*

## Networking

Sift has none. The manifest declares no `INTERNET` permission ([AndroidManifest.xml](../../../sift/app/src/main/AndroidManifest.xml)). Nothing to reuse.

## Serialization

main uses `org.json` by hand ([Store.kt:4](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L4), [Mover.kt:8](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Mover.kt#L8)). The rewrite uses kotlinx.serialization for routes and settings ([Route.kt:8](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/ui/navigation/Route.kt#L8), [Settings.kt:15](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/data/settings/Settings.kt#L15)). *kotlinx.serialization: shared KMP module.*

## Background work

- **A started foreground service of type `dataSync`, as a hint.** It is started with `startService`, not `startForegroundService`, so a run that ends before the notification shows cannot crash the app, and a refusal does not stop the run ([MoveService.kt:107](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveService.kt#L107), [:48](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveService.kt#L48)).
- **It handles the Android 15 time limit** in `onTimeout` ([MoveService.kt:64](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveService.kt#L64)), shows the notification at once on Android 12+ ([:89](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveService.kt#L89)), and holds a partial wake lock with a cap.
- **No WorkManager.** The work is user-started and interactive, so a service fits.

*Service: Android app only. The runner and its outcome model: shared KMP module.*

## Compose UI

**Theme.** `MaterialExpressiveTheme` with the expressive motion scheme, wallpaper colors from Android 12 and a fallback below, following the system light or dark setting with no in-app switch ([Theme.kt:33](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Theme.kt#L33)). Brand colors stay fixed and are turned at most 5° toward the wallpaper's primary in CIELAB, with tone pairs for container and ink ([Theme.kt:49](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Theme.kt#L49), [:84](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Theme.kt#L84), [:107](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Theme.kt#L107)). *Android app only.*

**Design system.** Small shared tokens in `ui/`: segmented list colors, FAB elevation, the folder palette ([Theme.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Theme.kt)), motion curves and transitions ([Motion.kt:58](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Motion.kt#L58)), page margins ([Layout.kt:16](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Layout.kt#L16)) and text helpers ([Text.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Text.kt)). There is no separate design-system module. *Android app only.*

**Previews.** Every screen, sheet, dialog and component has a private preview in its own file, with `@PreviewLightDark` for components and a fixed-size `@PreviewPhone` for anything that opens a window ([Previews.kt:45](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Previews.kt#L45)). `SiftPreview` applies the theme and gives Coil generated pictures ([Previews.kt:50](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Previews.kt#L50)). `DialogStates` is a `PreviewParameterProvider` with one state per dialog ([Dialogs.kt:488](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Dialogs.kt#L488)). CLAUDE.md documents rendering them headless with the Android CLI ([CLAUDE.md](../../../sift/CLAUDE.md)). *Android app only.*

**Adaptive layouts.** No `WindowSizeClass`. Screens use `BoxWithConstraints` and a margin helper that switches at 600dp and caps content at 560dp ([Layout.kt:16](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Layout.kt#L16), [HomeScreen.kt:160](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/HomeScreen.kt#L160)). There is a landscape preview annotation ([Previews.kt:235](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Previews.kt#L235)). This is thin for a modern app; see the Google guidance report.

**Animations and reduced motion.** Screen changes are a slide, never a fade, with Material emphasized easing ([Motion.kt:58](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Motion.kt#L58)). `rememberAnimationsOn` observes the animator duration scale live, and every transition and the loading indicator fall back to a fade or a still shape ([Motion.kt:30](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Motion.kt#L30), [:49](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Motion.kt#L49)). *Android app only.*

**Edge to edge and system UI.** `enableEdgeToEdge` with transparent bars, contrast enforcement turned off for HyperOS, re-applied on `uiMode` change ([MainActivity.kt:54](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MainActivity.kt#L54), [:59](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MainActivity.kt#L59)). The splash screen API waits for the icon animation to finish before it fades ([MainActivity.kt:23](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MainActivity.kt#L23)). Predictive back is on in the manifest ([AndroidManifest.xml](../../../sift/app/src/main/AndroidManifest.xml)). *Android app only.*

**Accessibility.** Live regions and custom actions exist in places ([HomeScreen.kt:304](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/HomeScreen.kt#L304), [ReviewViewer.kt:56](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/ReviewViewer.kt#L56)). No systematic audit was found.

**Interop.** The photo pager is a 909-line custom `View` hosted with `AndroidView` ([ZoomImageView.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ZoomImageView.kt), [SortScreen.kt:408](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SortScreen.kt#L408)). Coil 3 handles thumbnails with a video frame decoder ([MainActivity.kt:41](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MainActivity.kt#L41)).

## Build setup

| Practice | Where | KMP mark |
|---|---|---|
| Repositories only in settings, `FAIL_ON_PROJECT_REPOS` | [settings.gradle.kts](../../../sift/settings.gradle.kts) | shared KMP module (whole build) |
| Version catalog, KSP, config cache and build cache | rewrite: [libs.versions.toml](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/gradle/libs.versions.toml), [gradle.properties](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/gradle.properties) | shared KMP module (whole build) |
| Daemon JVM toolchain pinned to 25, Java 17 bytecode | [gradle-daemon-jvm.properties](../../../sift/gradle/gradle-daemon-jvm.properties), [app/build.gradle.kts](../../../sift/app/build.gradle.kts) | shared KMP module (whole build) |
| Compose opt-ins set once in `compilerOptions` | [app/build.gradle.kts:116](../../../sift/app/build.gradle.kts#L116) | Android app only |
| R8 with resource shrinking, default optimize rules, no custom keep rules | [app/build.gradle.kts:38](../../../sift/app/build.gradle.kts#L38) | Android app only |
| Release signing from env vars, debug-key fallback, CI checks the certificate | [app/build.gradle.kts:23](../../../sift/app/build.gradle.kts#L23), [release.yml:83](../../../sift/.github/workflows/release.yml#L83) | Android app only |
| `dependenciesInfo.includeInApk = false` for F-Droid | [app/build.gradle.kts:46](../../../sift/app/build.gradle.kts#L46) | Android app only |
| Locale filters, opt-in debug `applicationIdSuffix` to install beside the release | rewrite: [app/build.gradle.kts:43](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/build.gradle.kts#L43), [:57](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/build.gradle.kts#L57) | Android app only |
| Baseline Profile merged into main, saved in `src`, no generation during build | [app/build.gradle.kts:62](../../../sift/app/build.gradle.kts#L62), [baselineprofile/build.gradle.kts](../../../sift/baselineprofile/build.gradle.kts) | Android app only |
| Startup benchmark with and without the profile | rewrite: [StartupBenchmark.kt](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/baselineprofile/src/main/kotlin/moe/nikableh/sift/baselineprofile/StartupBenchmark.kt) | Android app only |
| CI: tag-triggered release only, `permissions: {}` at the top, no Gradle cache for releases | [release.yml:12](../../../sift/.github/workflows/release.yml#L12), [:60](../../../sift/.github/workflows/release.yml#L60) | Android app only |

Sift has no convention plugins, no detekt, ktlint or Compose lint rules, and no CI on pushes or pull requests. With only two modules that was cheap. Censorka will have at least a shared module, the app and the profile module, which is where a `build-logic` included build starts paying off. *needs a KMP equivalent: convention plugins that configure the KMP targets once.*

## Testing

- **Unit tests run on the JVM against a temp folder** (roadmap). `StoreTest` and `MoverTest` cover queue replay with torn lines, journals, recovery after a kill and every older format ([StoreTest.kt](../../../sift/.claude/worktrees/architecture-roadmap/app/src/test/kotlin/moe/nikableh/sift/StoreTest.kt), [MoverTest.kt:114](../../../sift/.claude/worktrees/architecture-roadmap/app/src/test/kotlin/moe/nikableh/sift/MoverTest.kt#L114)). A folder created where a file should go makes a write fail the way a full disk does ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)).
- **Test seams are small.** `Store.init(dir: File)`, `Store.reset()` and `Store.awaitWrites()` exist for tests ([roadmap Store.kt:103](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L103), [:112](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L112), [:138](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L138)). `Mover` takes a `rescan` lambda instead of a `Context` ([roadmap Mover.kt:42](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/Mover.kt#L42)).
- **Pure logic is pulled out to test it.** `SelectionGroups.build` became its own object with a randomized property test ([SelectionGroups.kt:14](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/SelectionGroups.kt#L14), [SelectionGroupsTest.kt](../../../sift/.claude/worktrees/architecture-roadmap/app/src/test/kotlin/moe/nikableh/sift/SelectionGroupsTest.kt)).
- **Fakes, not mocks.** `JvmFileOps` and an in-memory Room database under Robolectric (rewrite, [TestDb.kt:14](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/test/kotlin/moe/nikableh/sift/data/TestDb.kt#L14)). Turbine is in the rewrite's catalog but no test imports it ([libs.versions.toml](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/gradle/libs.versions.toml)).
- **Fixture paths go through `File`** so they match on Windows ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)).
- **No UI or screenshot tests.** The closest thing is the preview render and compare tool, which flags any pixel change in a refactor ([previews.py](../../../sift/.claude/worktrees/architecture-roadmap/tools/previews.py)).
- **Device-only parts are named.** The view model, `MoveRunner` and the write grant are tested on a copy with its own `applicationIdSuffix` ([roadmap CLAUDE.md](../../../sift/.claude/worktrees/architecture-roadmap/CLAUDE.md)).

*Tests of shared logic: shared KMP module in `commonTest` (kotlin.test plus kotlinx-coroutines-test; JUnit 4 rules such as `TemporaryFolder` are JVM only). Preview and screenshot checks: Android app only.*

## KMP fit, practice by practice

What on main ties logic to Android or the JVM today:

- `SiftUi` exposes `java.io.File`, `android.graphics.Bitmap`, `IntentSender` and `AnimatedImageDrawable` ([SiftUi.kt:3](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftUi.kt#L3))
- `SiftViewModel` is an `AndroidViewModel` that reads `Environment`, `StorageManager` and `MediaStore` ([SiftViewModel.kt:1](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L1))
- `Store` uses `Context`, `org.json` and `java.util.concurrent.Executors` ([Store.kt:3](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L3))
- `MoveRunner` and `Pages` hold Compose snapshot state ([MoveRunner.kt:4](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveRunner.kt#L4), [Pages.kt:5](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Pages.kt#L5)). A Swift client cannot observe Compose snapshot state without a bridge, so shared state should be `StateFlow`
- `ImageLoader` uses `android.util.LruCache` ([ImageLoader.kt:24](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ImageLoader.kt#L24))

| Practice | Mark | Equivalent or note |
|---|---|---|
| Immutable UiState, sealed dialogs and events, `canX` flags | shared KMP module | |
| Per-screen view models | needs a KMP equivalent | AndroidX multiplatform ViewModel; SKIE or KMP-NativeCoroutines for Swift |
| `SiftUi`-style contract plus preview stand-in | shared KMP module for the state types, Android app only for previews | Previews take the shared state type directly |
| Navigation 3 with a `Navigator` seam | Android app only | Each client owns navigation |
| Hand-built predictive back | Android app only | Prefer the library's |
| DI with qualified dispatchers and app scope | needs a KMP equivalent | Koin, kotlin-inject, Metro, or a manual container |
| Single-thread ordered writes | needs a KMP equivalent | `limitedParallelism(1)` or a `Mutex` |
| File formats as a contract, fixture tests | shared KMP module | |
| Journal and crash recovery | shared KMP module | File I/O through kotlinx-io or Okio |
| JSON | needs a KMP equivalent | kotlinx.serialization |
| Room and DataStore (rewrite) | needs a KMP equivalent | Both publish multiplatform artifacts |
| Process-scoped runner | shared KMP module | |
| Foreground service, wake lock, notification | Android app only | Each client keeps its own background mechanism |
| Theme, motion, reduced motion, edge to edge, splash | Android app only | Unless Censorka adopts Compose Multiplatform for UI |
| Strings | needs a KMP equivalent | Shared code returns typed messages; each client localizes. Compose Multiplatform resources if UI is shared |
| JVM tests on temp folders, fakes at seams | shared KMP module | `commonTest`; JUnit 4 rules stay in `jvmTest` or `androidUnitTest` |
| Baseline Profile, R8, release workflow | Android app only | |
| Version catalog, config cache | shared KMP module (whole build) | |
| Convention plugins | needs a KMP equivalent | `build-logic` with KMP target setup |
| StrictMode in debug | Android app only | |

## What not to repeat

| What Sift does | Where | Why not |
|---|---|---|
| One 1,286-line view model behind a 156-line interface, handed whole to every screen | [SiftViewModel.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt), [SiftUi.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftUi.kt) | A screen sliding out shows the next screen's data, and each screen needed its own workaround ([Access.kt:112](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Access.kt#L112), [PickerScreen.kt:162](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/PickerScreen.kt#L162)). Logic fused into it got copied when a second viewer needed it ([Pages.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Pages.kt)) |
| A shared `SnackbarHostState` hosted by each screen's own Scaffold | [SiftApp.kt:48](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SiftApp.kt#L48), [HomeScreen.kt:194](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/HomeScreen.kt#L194), [SortScreen.kt:611](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SortScreen.kt#L611) | The problem is the one shared state, not the hosts. Both screens drew the same message during a slide, which took three fix commits per the assessment. Keep a host in each screen, but give each screen its own `SnackbarHostState` and its own message, as the rewrite does |
| Process-wide `object` singletons with public mutable fields, main thread only by comment | [Store.kt:15](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L15), [MoveRunner.kt:22](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveRunner.kt#L22) | Untestable without `reset()` hooks, and nothing enforces the threading rule. Use classes with injected scopes |
| Non-observable data read during composition | [Store.kt:67](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L67) (`pending` is a plain map) | Screens show the right thing only when some other state happens to recompose them |
| Data layer importing Compose state and UI helpers | [MoveRunner.kt:4](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveRunner.kt#L4), [MoveRunner.kt:13](../../../sift/app/src/main/kotlin/moe/nikableh/sift/MoveRunner.kt#L13), [SiftViewModel.kt:30](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L30) | Breaks the layering, and in KMP it would not compile in common code |
| Swallowed write failures | [Store.kt:122](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L122), [:377](../../../sift/app/src/main/kotlin/moe/nikableh/sift/Store.kt#L377) | A full disk loses choices with no message. Roadmap fixed it; start Censorka with the roadmap rule |
| Silent refusals, in both main and rewrite | [SiftViewModel.kt:323](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L323), [MoveUseCases.kt:47](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/domain/MoveUseCases.kt#L47) | Buttons do nothing with no feedback |
| UI strings hardcoded in Kotlin, two entries in `strings.xml`, English messages built in the view model | [Text.kt:45](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Text.kt#L45), [strings.xml](../../../sift/app/src/main/res/values/strings.xml), [roadmap SiftViewModel.kt:529](../../../sift/.claude/worktrees/architecture-roadmap/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L529) | No localization, plurals by hand, and shared logic that emits English cannot serve other clients |
| Hardcoded dependency versions, no catalog | [app/build.gradle.kts:124](../../../sift/app/build.gradle.kts#L124) | The rewrite already moved to a catalog; start there |
| A release candidate dependency in a 1.0.0 release | [app/build.gradle.kts:126](../../../sift/app/build.gradle.kts#L126) | `material3:1.5.0-rc01` shipped while the BOM pinned another version |
| A Gradle task that reads an AGP intermediates path | [app/build.gradle.kts:73](../../../sift/app/build.gradle.kts#L73) | Its own comment says a renamed AGP task or path fails the build. It worked around an API 37 install issue; recheck whether Censorka needs it before copying |
| Broad `configChanges` including orientation, size and density | [AndroidManifest.xml:38](../../../sift/app/src/main/AndroidManifest.xml#L38) | Hides missing saved state: only Home keeps state ([SiftApp.kt:127](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SiftApp.kt#L127)), and process death still resets the rest |
| A hand-built back stack that is not saved | [SiftViewModel.kt:108](../../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L108), [SiftApp.kt:62](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SiftApp.kt#L62) | Lost on process death; Navigation 3 restores it |
| 1,000-line screen files | [SortScreen.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SortScreen.kt) (1,247 lines), [HomeScreen.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/HomeScreen.kt) (887) | Parallel sessions collided in them per the assessment. Roadmap began splitting `SortScreen` (commit `22ed92a`) |
| State mirrored between a custom `View` and Compose | [ZoomImageView.kt](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ZoomImageView.kt), [SortScreen.kt:408](../../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/SortScreen.kt#L408) | A state machine whose rules live in comments. Prefer Compose gestures unless a measured need says otherwise |
| A big-bang rewrite with a storage importer that lost data | rewrite: [SiftDatabase.kt:17](../../../sift/.claude/worktrees/progress-bar-redesign-c44437/app/src/main/kotlin/moe/nikableh/sift/data/db/SiftDatabase.kt#L17) | One destination per row could not hold 1.0.0's multi-folder queue lines. For Censorka the lesson is the format contract and fixture tests from day one |
| No lint, no PR CI | [.github/workflows](../../../sift/.github/workflows/release.yml) is the only workflow | Agents copy the patterns in front of them, and nothing catches a bad one before release |

## Open questions for Censorka

- Whether the UI is native per platform or Compose Multiplatform decides which Android-only rows above can move to shared code.
- Whether Censorka has any same-frame requirement like Sift's photo pager. If not, `StateFlow` everywhere is simpler.
- Whether Censorka needs networking, which Sift never had, so this report has nothing to offer there.
