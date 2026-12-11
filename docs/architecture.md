# Censorka architecture decisions

Draft of 2026-12-10, checked against the design canvas notes and [theme.md](theme.md) on 2026-12-11. Milestone 1 (Bootstrap) was built on 2026-12-11, see [Bootstrap results](#bootstrap-results).

This file merges two research reports into one set of decisions. The evidence stays in the reports, and each decision links to the section that backs it.

- [research/sift-practices.md](research/sift-practices.md) covers what Sift did, what worked and what not to repeat
- [research/google-guidance.md](research/google-guidance.md) covers official Google and JetBrains guidance as of December 2026, with dated sources

Each decision is tagged with where it lives. **shared** is the KMP logic library, **app** is the Android client and **build** is Gradle and CI.

## For the agent implementing this

This doc, the design canvas and [theme.md](theme.md) are the spec. Build in the order of [Build order](#build-order), one milestone at a time.

When something in this doc turns out to be wrong, stop and report it instead of working around it. That covers a bootstrap check that disagrees with the doc (an API level, a library version, photo picker behaviour), a design frame that contradicts the doc, and a decision the doc does not cover. Say what you found, what the doc says, and the options. Then wait for the user, and update this doc once they decide. The sections marked as inference are proposals, and an implementation reason to change them is worth reporting too.

Two things are never decided by the implementing agent. Nothing in [Not in scope](#not-in-scope) gets built, and nothing is pushed, published or sent anywhere without the user saying so.

## What Censorka is, as far as architecture cares

These product decisions are already made, and they override both reports:

- An offline image redaction editor. The manifest has no `INTERNET` permission
- One image at a time. No batch, no multi-image, no project files
- Three ways in. Open a file, paste an image from the clipboard, or share one to Censorka from another app. No recent images list, because the originals are sensitive
- Every redaction is its own editable layer. Strokes come from the brush or the ruler, regions from rectangle, ellipse, lasso and polygon selections. Layers cannot be merged (Merge was removed on 2026-12-11)
- Crop, straighten, quarter turns and flips, and the layers move with the image. No filters or colour adjustments
- Named templates store the size, position and style of each layer relative to the image size, never pixels
- Autosave, with a restore card after the app was killed
- Export always strips optional and compromising metadata. HEIC, AVIF and Ultra HDR input is accepted, and the gain map is dropped on export
- Light and dark themes. A theme setting offers System, Light and Dark, and System is the default
- Censorka's own colour, type, shape and spacing tokens, in [theme.md](theme.md) and [theme-tokens.json](theme-tokens.json). They use M3 Expressive's slots and names, not its default values
- The user picks where the exported image goes. The choices are overwriting the source file, a new file in the source's folder, or a Censorka album
- Material 3 Expressive, Android first, Chromebook and large screens in mind
- Published on both Google Play and F-Droid from one build
- English, Russian, Ukrainian and Serbian at launch
- Logic lives in a KMP library so that native clients can follow later. Only the Android client exists for now
- Application id `moe.nikableh.censorka`. MIT license. Source at `git@github.com:nikableh/censorka.git` (https://github.com/nikableh/censorka), default branch `main`

## Not in scope

The user rejected these. Do not build them, stub them or leave hooks for them, and do not propose them again.

- Anything based on OCR or text detection, and face, barcode or licence plate detection
- Perspective crop
- Tool presets and export presets
- Batch, multi-image, project files, PDF and stitching
- Redaction styles beyond solid, blur, pixelate and smart fill
- Labels, arrows and watermarks
- App lock and `FLAG_SECURE`
- An export log
- Move up and Move down buttons for layers. Reorder is by drag
- Merging layers. Multi-select exists for Delete only
- A recent images list, and a Settings switch for one
- A licenses screen, list or link in About. License texts stay in the repository
- An in-app language list
- Rating, review and update prompts, and anything else from Google Play libraries
- Dynamic colour, for now. The design lists it as a later option

## Design and assets

**Canvas.** The screens are on a private claude.ai Design canvas, slug `ad6218a8-013f-4662-adc8-0941c6dbb98d`, https://claude.ai/artifact/NQnZX19eosBKu38gJozYaG. Read it with the claude-artifacts tools (`list_files`, then `read_file` on `project/canvas.json` and the frame files). The user and a Design session also edit it, so read it fresh each time and never publish to it. If the tools are not available, stop and ask the user for exported frames instead of guessing from this doc.

- The Screens page is the spec. Frames are 390 by 844 px, and 1 px there is 1 dp. Each frame exists in dark (`Name.dc.html`) and light (`NameLight.dc.html`). Light frames sit on the left, dark ones 3070 px to the right
- The sticky note under each frame says how it behaves. Notes that say "my addition" or "my proposal" were accepted along with the frame unless this doc says otherwise
- Frames to build, by number: 1 start, 2 editor, 3 style, 4 brush, 5 to 7 ruler, 8 and 9 selection, 10 and 11 layers, 12 crop, 13 export, 14 to 14d settings, 15 restore card, 16 loupe, 17 compare, 18 snap to layers, 19 layer adjust, 20 layer menu, 21 to 23 templates, 24 to 27 save location, 28 crash report card, 29 damaged draft, 30 save failed, 31 history, 32 to 35 colour and stroke style, 36 to 41 dialogs and menus, 42 and 43 settings dialogs, 44 and 44b About, 45 snap step menu, 46 start without a clipboard image, 47 template review warning
- The "Home screen options" page holds rejected start screens. Only H was chosen, and it is frame 1. The "Icon animation" page holds splash options. Only F, tilt and land at 940 ms, was chosen. Nothing else on those two pages gets built
- The "Theme" page draws the tokens from [theme-tokens.json](theme-tokens.json). The JSON wins if the two disagree
- Chromebook and wide layouts are not drawn. Build them from the text in [Android app](#android-app) after the phone layout works

**Branding.** [branding/](../branding/) holds the finished icon. Copy `branding/android/res/` into the app's `res/`. It has the adaptive icon with a monochrome layer for themed icons and the background colour. `minSdk` is 33, so delete the `mipmap-*dpi` PNG fallbacks. [branding/README.md](../branding/README.md) lists the store and web files, including the 512 px Play icon. The splash animation is not in `branding/` yet. Build it as an animated vector drawable from frame F on the Icon animation page, ending on the static icon. [design/icon-animations.mp4](../design/icon-animations.mp4) is a recording of the options.

## Top decisions

1. **Two Gradle modules, `shared` and `androidApp`, plus `build-logic`.** `shared` has no Compose and no Android types. AGP 9 requires the app to be a separate module anyway. *build* ([Google, module layout](research/google-guidance.md#module-layout))
2. **One screen-level ViewModel per screen, in `shared`, exposing one `StateFlow<XxxUiState>`.** Actions are plain methods. This fixes the worst Sift bug, where one shared ViewModel showed the next screen's data during a slide. *shared* ([Google, UDF](research/google-guidance.md#udf-and-ui-state-modeling), [Sift, state management](research/sift-practices.md#state-management))
3. **Screens take state plus callbacks, never the ViewModel.** A thin route composable collects the ViewModel and passes `UiState` and lambdas to the screen. Previews and screenshot tests pass state directly. This is Sift's best seam, kept. *app*
4. **No event streams. Messages, navigation triggers and dialogs are fields in `UiState`.** The UI shows them and calls back to clear them. *shared*
5. **Shared code never emits user-facing text.** It emits typed message keys and values, and the Android app resolves them from `strings.xml`. This keeps localization native on every client. *shared and app*
6. **Plain versioned files for the autosave draft, DataStore with a serialized `Settings` class for settings, no Room.** The draft format is a contract from the first release, with fixture tests. *shared* (deviation, see below)
7. **Metro for DI from the first commit.** The graph lives in `shared`, and the Android app supplies the platform bindings. *shared and app* ([Google, dependency injection](research/google-guidance.md#dependency-injection))
8. **Writes report failure, and no action ever refuses silently.** Every refusable action exposes its availability in state with a typed reason, and the UI shows the reason next to the control or as its tooltip. *shared* ([Sift, error handling](research/sift-practices.md#error-handling))
9. **Compose only, single activity, Navigation 3 1.2.x, Material 3 1.5 with `MaterialExpressiveTheme` fed by Censorka's own fixed tokens.** No dynamic colour for now. The design lists it as a later option. *app*
10. **Adaptive, edge to edge and predictive back from the first screen. Target SDK 37.** *app* ([Google, adaptive UI](research/google-guidance.md#adaptive-ui))
11. **Tests in `commonTest` with fakes and no mocking library. Roborazzi screenshots in the app.** *shared and app*
12. **Version catalog, binary convention plugins, AGP 9 built-in Kotlin, no kapt.** *build*
13. **One build for Play and F-Droid, signed with one key, with no Google code and no `INTERNET`.** Play gets an App Bundle and F-Droid a reproducible APK, both from the same variant and tag, with an attestation and an R8 mapping. *build and app* ([stores research](research/languages-and-stores.md), [Sift, top recommendations 8 and 9](research/sift-practices.md#top-recommendations-ranked))

## Conflicts settled

| Topic | Sift | Google | Decision | Why |
|---|---|---|---|---|
| One-off events | main sends `SharedFlow<String>` to an app-wide snackbar. The rewrite moved to state | Events become state the UI acknowledges | State. A `userMessage: UserMessage?` field plus `onUserMessageShown()` | Events can drop while the UI is gone. Sift's English strings also cannot serve a second client |
| Snackbars | One `SnackbarHostState` shared by every screen's host caused double messages during slides | Message is state, snackbar is UI logic | Each screen has its own Scaffold, its own `SnackbarHostState` and its own message field | Fixes the Sift bug without moving the host to the app shell |
| DI | Assessment preferred a 40-line manual container. The rewrite used Hilt | Hilt not allowed in `commonMain`. Metro is the report's default, Koin the fallback | Metro from the start. Constructor injection everywhere. Graphs and bindings stay in graph files, while `@Inject` on constructors, graph creation in `Application` and the metrox ViewModel APIs in the app are allowed elsewhere (decided 2026-12-11) | Compile-time graph checks and Dagger-style ergonomics, and it is a compiler plugin, so it needs no KSP. Metro's [compatibility table](https://github.com/ZacSweers/metro/blob/main/docs/compatibility.md) (read 2026-12-10) lists Kotlin 2.5.0 final as supported from Metro 1.6.0, and its CI tests 2.5.0. The cost is that compiler plugin APIs are unstable, so a future Kotlin bump can wait on a Metro release. Metro aims to support the next two Kotlin tooling releases |
| Snapshot state vs `StateFlow` | main kept Compose snapshot state because the photo pager needed the same `Bitmap` in the same frame | `StateFlow` from the ViewModel, Compose `State` never in shared code | `StateFlow` for screen state. In-flight gesture state stays in Compose (see the editor section) | The editor needs frame-rate drag, nudge and loupe. Keeping those in the UI and committing on gesture end gives smooth input without Compose types in `shared`. This split is my inference, not from either report |
| Domain layer | The rewrite's full use-case layer was judged over-built for its size | Optional, add when logic is reused or a ViewModel grows | A `domain` package in `shared` for the document model, layer geometry, undo history and export planning. No use-case class per action | That logic is real, pure and worth testing alone. Thin pass-through use cases add files and nothing else |
| Process-scoped work | `MoveRunner` outlived the ViewModel, with a foreground service as a hint | Long work in an injected app scope, WorkManager only if it must survive process death | Export runs in the injected app scope. No service, no WorkManager | Export of one image is short. The autosave draft already covers process death |
| Adaptive layout | `BoxWithConstraints` and a 600dp margin helper only | Window size classes, `NavigationSuiteScaffold`, list-detail scenes, Play Tier 3 from April 2027 | Google | Sift was thin here, and Chromebook support is a stated goal |
| Navigation | Hand-built back stack, lost on process death. The rewrite used Navigation 3 with a `Navigator` seam | Navigation 3 | Navigation 3 with the rewrite's small `Navigator` interface. Keys stay in the app | Each future client owns its own navigation |
| Theme override | Follows system, no switch | A `ThemeMode` enum stored in DataStore, mapped to a color scheme in the app | Google. `ThemeMode { System, Light, Dark }`, default `System` | The design already has the switch. The enum lives in `shared` so a future client reads the same preference without Compose |
| Strings | Hardcoded English in Kotlin | Resolve strings in the UI layer | `strings.xml` from the first screen, with plurals. Shared code emits keys | Four languages at launch, three of them with more plural forms than English |

## Deliberate deviations from the reports

- **No Room 3.** Censorka stores one draft, a short list of templates and its settings. A database adds a schema, migrations and KSP for no query that needs it. Templates are listed whole and filtered by image size in memory. Revisit only if a feature needs indexed queries, which the rejected list (no project files, no batch) makes unlikely
- **No KSP at all, for now.** Room was the only KSP user in the Google plan, and Metro is a compiler plugin. This removes the riskiest unverified pairing in the version baseline
- **No Ktor, no offline-first sync, no WorkManager, no deep links.** No `INTERNET` permission. The Google sections on networking and sync do not apply
- **No foreground service.** See the conflicts table

## Module layout

```
censorka/
  build-logic/          included build, convention plugins
  gradle/libs.versions.toml
  shared/               KMP library (com.android.kotlin.multiplatform.library)
    src/commonMain/     domain, data, ViewModels, message keys
    src/androidMain/    file paths, image decode and encode, metadata-free writer
    src/commonTest/
    src/androidHostTest/
  androidApp/           com.android.application: Activity, Compose UI, theme, Nav3, container root
  baselineprofile/      com.android.test generator, added once the editor exists
```

- Start with one `shared` module. Split only when build time or ownership asks for it ([Google, module layout](research/google-guidance.md#module-layout))
- Inside `shared`, packages go by layer then feature: `domain/`, `data/`, `ui/<feature>/` for ViewModels and `UiState`
- Declare the Android target with `kotlin { android { } }`. Add `iosArm64` and `iosSimulatorArm64` only when an iOS client starts
- Use interfaces with constructor injection for platform code. Keep `expect`/`actual` to small factory functions
- The Metro graph is declared in `shared/commonMain`. The Android app creates it once in `Application`, passing the platform bindings (decoder, encoder, saver, file paths) as graph inputs. ViewModels come from the graph through Metro's ViewModel artifacts

## Rules for `shared`

- No Compose, no `Context`, no `Resources`, no `Bitmap`, no `java.io.File` in `commonMain`
- Dependencies point one way, from ViewModel to domain and repositories, repositories to data sources. Nothing points back up
- Every public suspend function is main-safe. The class that blocks moves work to an injected dispatcher. No hardcoded `Dispatchers.IO`, no `GlobalScope`
- An injected app-lifetime `CoroutineScope` for export and autosave
- Draft writes go through one writer at a time, using `limitedParallelism(1)` or a `Mutex`. This replaces Sift's single-thread executor
- Catch specific exceptions, always rethrow `CancellationException`
- Results carry partial failure as values, not exceptions thrown at the UI
- `MutableStateFlow` stays private. State is built with `combine` and `stateIn(viewModelScope, WhileSubscribed(5_000), initial)`. No coroutines launched in `init`
- Use `kotlin.time.Instant` and `Clock`, injected so tests can control time
- Public API shapes that export cleanly to Swift later: `suspend`, `Flow`, `StateFlow`, sealed state, few generics

## UI state contract

- Every screen gets one immutable `XxxUiState` data class, or a sealed interface where loading, ready and error look different
- Actions are methods named `onVerbTarget()`
- Dialogs are a nullable sealed `dialog` field with `onDialogDismissed()`
- Messages are a nullable `userMessage` field holding a typed key, its arguments and an optional action. The design has two kinds. A transient message times out, like "Saved to Pictures/Censorka" with Open or a deleted template with Undo. A sticky message stays until dismissed, like the album fallback and a failed save. The kind is part of the message, so the UI picks the snackbar duration from it
- Every action the ViewModel may refuse has an availability value, `Available` or `Unavailable(reason)`, where the reason is a typed message key. Icon buttons show the reason as a tooltip on long press or hover. Text buttons show it under the control, like Overwrite on a HEIC source or a template saved from another image size. This replaces a bare `canX` boolean, because a boolean cannot say why
- `SavedStateHandle` holds only the minimum input. Everything else reloads from the draft
- The app collects with `collectAsStateWithLifecycle()`
- Compose sees `shared` models as unstable because `shared` does not use the Compose compiler. Strong skipping covers this in most cases. If profiling shows extra recomposition, list the `shared` model packages in a stability configuration file in the app ([Google, quality](research/google-guidance.md#quality))

## Editor model and gestures

Neither report covers an image editor, so everything in this section is my inference. Treat it as a starting proposal.

The design fixes what the model has to hold. How it is split up is still my proposal.

- The document is an immutable value holding the source image reference, an image transform and a list of layers. The bottom original image is not a layer in the model, even though the layers panel draws it as one
- Each layer stores its geometry in source image pixel coordinates, so the layers do not depend on screen size or zoom
- The image transform holds the crop rectangle, the straighten angle, quarter turns and flips. Layers keep their source coordinates and the transform is applied at render, which is how "layers move with the image" comes for free. Ruler angles and snap are measured against the image, so they ignore the view rotation
- A layer is a stroke or a region. A stroke has a path, a width, a tip shape and end caps. A region is a rectangle, an ellipse, a lasso or a polygon, built with add and subtract while it is a live selection. Both carry a style (solid with a colour, blur or pixelate with a strength, or smart fill), a name, hidden, locked, a preview opacity and a review flag
- Preview opacity is per layer and set from the layer menu and the adjust panel, so it is document state and goes in the draft. Export ignores it and saves every redaction fully opaque
- A layer with no name shows a default name built in the UI from its kind and number. `shared` stores null, not English text. Rename to an empty name puts null back
- Layers applied from a template carry the review flag until the user taps Done. Undo removes all of them in one step. Export draws them like any other layer but warns at the top, the same way it warns about a hidden layer, because an unreviewed template layer may sit in the wrong place on this image. The warning's action goes back to the editor with those layers selected (decided 2026-12-11)
- Undo and redo are a history of document values in `shared/domain`. A document is a short list of shapes, so keeping whole copies is cheap
- Each history step has a typed label key plus arguments such as the layer name, so the history list can show it in any language. Tapping a step moves to it, and the steps above it stay available to redo until the next edit
- History survives process death (decided 2026-12-11). After a restore, undo, redo and the history list work as they did before the app was killed. History ends only when the image is closed, by Discard or by leaving after an export
- One user action is one undo step. That covers one gesture, one template apply with all its layers, and one Change style sheet however many fields it changed. During a drag, resize or pinch, the live geometry is Compose state in the editor. On gesture end, the app calls `onLayerChanged(id, geometry)` once
- Loupe, hold to compare, the ruler position and the current view are view state in the app. They are never exported, and they do not need to survive process death
- Snap to layers, the ruler's direction lock, angle snap, pixel nudge, grow and shrink, and match angle from two points are pure functions in `shared/domain`, tested in `commonTest`
- Snap events carry a flag the app turns into a haptic tick, when the haptic setting is on
- The eyedropper samples what the user sees, redaction layers included, at full image resolution. Smart fill takes the median colour under the region from full resolution source pixels. Both need a full resolution read of a small area, not the downsampled preview

## Persistence and autosave

- The draft is a folder in app storage holding a copy of the source image and a `draft.json` with a `formatVersion` field, written with kotlinx.serialization
- `draft.json` holds the whole undo history, not only the current document: every step's label, the index of the current step, and the steps above it that redo can still reach. Brush and lasso paths can have many points, so each step should not repeat every layer. My proposal is to store each layer revision once, keyed by layer id and revision, and to store each step as its image transform plus a list of those keys. That mirrors how the immutable documents share unchanged layers in memory
- A history step that fails to read makes the whole draft count as damaged. Restoring half a history would make undo jump to a state the user never saw
- Writes are atomic. Write a temp file, sync it, then rename it. A failed write is reported once through state, not swallowed ([Sift, error handling](research/sift-practices.md#error-handling))
- A damaged draft is moved aside, not overwritten, and the restore card says it could not be restored. Dismissing that card deletes the damaged draft. Autosave never touches the source image
- The draft records whether it has changes that were not exported. Back from the editor asks first only when it does, and Discard deletes the draft
- New fields read with defaults. Every released format gets a fixture file and a test that it still reads ([Sift, top recommendation 3](research/sift-practices.md#top-recommendations-ranked))
- Templates live in their own `templates.json` in app storage, with its own `formatVersion`, the same atomic writes and the same fixture rule. Each template holds a name, the source image size it came from, and for each visible layer its kind, geometry relative to that size, and style. Hidden layers and pixels are never stored. A template applies only to an image of the same size
- Settings use one DataStore instance, created in common code with a platform file path. They hold the theme mode, the default save target, the default format, the default style, the default brush, the snap step, the haptic tick on snap, the snap to layers default, the loupe switch and the recent colours. The types live in `shared`
- Some editor controls write back to Settings and some do not. The snap step menu on the ruler writes the Snap step setting, so the choice sticks. The Snap to layers toggle in the editor and the Save to choice on Export change only the open image
- Turn backup off and exclude the draft and the templates from data extraction rules. A draft may contain the very image the user is redacting, and template names may describe it

## Image pipeline

This section is also my inference, and the API levels are unverified.

- Decode and encode live in `androidMain` behind interfaces such as `PhotoDecoder` and `PhotoEncoder` in `commonMain`. Fakes stand in for them in `commonTest`
- Export re-encodes pixels from the decoded and redacted bitmap and writes a fresh file. No metadata block is copied, so nothing can leak by accident. The design's list of what is always removed is location, device and camera, dates and times, the embedded thumbnail, XMP and IPTC, maker notes, content credentials, the original file name, and HDR gain maps and depth data
- Before encoding, export bakes the orientation into the pixels and converts the colour profile to sRGB. Only visible layers are drawn, and a hidden layer raises a warning at the top of Export. Template layers still under review raise a second warning in the same style (frame 47). When both apply, both show, hidden layer first
- Export writes JPEG, PNG or WebP, with a quality setting for the lossy ones. The default format setting is either one of those or Same as original, which keeps PNG, JPEG and WebP and turns HEIC and other formats Censorka cannot write into JPEG. Overwrite always keeps the source format and file name
- The new file gets a neutral random name such as `image-7f3a.jpg`. Overwrite keeps the source's name
- Share and Copy beside Save copy encode to a file in the app's cache and hand a `FileProvider` URI to `ACTION_SEND` or to the clipboard. They never go through `PhotoSaver` and never write to shared storage. The cache file is deleted when the image is closed
- A test decodes every exported fixture and fails if it finds any EXIF, XMP or IPTC field, a thumbnail, a gain map, depth data, a C2PA manifest, or a colour profile other than sRGB
- Render the editor preview on a downsampled bitmap and the export at full resolution, so large photos do not exhaust memory
- Preview and export use the same redaction renderer, with blur and pixelate strength in image pixels so the preview scales it down. A redaction that looks covered in the editor must be at least as covered in the file. A test renders each style at both resolutions and compares them
- `minSdk` is 33 (decided 2026-12-11). Raise it only if the platform decoder needs a later level for HEIC, AVIF or Ultra HDR. Check that at bootstrap

### Blur and pixelate strength floor

Picked on 2026-12-11 as a starting point. The user will ask for a change if it feels wrong.

A weak blur or a fine pixelate can leave text readable, and both can be attacked by rendering candidate text in a known font and matching the result. Solid stays the default style, and the style sheet's hint already says blur and pixelate over text can sometimes be reversed and points to solid or smart fill. Blur and pixelate also get a floor, so that no slider position is weak enough to read.

- Strength is measured against a reference size `R` in image pixels. For a stroke, `R` is its width, which is close to the height of the text line it covers. For a region, `R` is the shorter side of its bounding box, capped at 64 px so a large region over a paragraph is not forced into a huge blur
- Pixelate. The block size is at least `R`, and never below 8 px. At the floor, one block covers a whole line height, so a character becomes at most one or two flat squares. The block grid starts at the region's own corner, not the image origin
- Blur. A Gaussian with sigma at least `R / 2`, and never below 6 px. The renderer clamps sampling to the region's edge instead of pulling in pixels from outside. The result is rounded to 8 bits per channel, which on its own defeats deconvolution at this sigma
- The slider runs from the floor at its left end to 4 times the floor at its right end. A new layer starts at 2 times the floor
- Floors and multipliers are constants in `shared/domain`, not settings. A unit test fails if any slider position renders below the floor, for strokes and regions of several sizes

## Save location

The setting is `SaveTarget { Album, SameFolder, Overwrite }` in `shared`. `Album` is the default because it needs no extra access. The Settings value is only a default. The Export sheet lets the user pick a different target for the current image, and that choice is held in the export screen's `UiState` and saved in the draft, so it survives process death. It never writes back to Settings. The save step sits behind a `PhotoSaver` interface in `commonMain`, with the MediaStore code in `androidMain`. It returns a sealed result, never throws at the UI: saved (with where), needs consent, saved elsewhere (with why), or failed.

- **Album.** Insert a new image into `Pictures/Censorka/` through MediaStore with `IS_PENDING` set until the bytes are written. An app needs no permission to insert its own media
- **Same folder.** Insert a new image with `RELATIVE_PATH` copied from the source. This works only when the source is a MediaStore item whose `RELATIVE_PATH` the app can read. Open image uses the document picker, whose Images root maps to MediaStore through `MediaStore.getMediaUri`. A cloud URI, another root or a pasted image may not have one. Then the image goes to the album and the result says so, which follows the no silent refusal rule
- **Overwrite.** Write the redacted image over the source URI. For media the app does not own, Android needs `MediaStore.createWriteRequest`, which shows a system consent dialog. `MANAGE_MEDIA` (API 31) skips that dialog once the user grants it in settings, but only alongside read access and `ACCESS_MEDIA_LOCATION`. Sift used this exact pair ([SiftViewModel.kt:967](../../sift/app/src/main/kotlin/moe/nikableh/sift/SiftViewModel.kt#L967), [Access.kt:77](../../sift/app/src/main/kotlin/moe/nikableh/sift/ui/Access.kt#L77)). Source: [MediaStore.createWriteRequest](https://developer.android.com/reference/kotlin/android/provider/MediaStore) and [MANAGE_MEDIA](https://developer.android.com/reference/kotlin/android/Manifest.permission), read 2026-12-10

How overwrite stays safe (my inference):

- Encode to a temp file in app storage first, then copy it over the source. A failed encode never touches the original
- Overwrite in the source's own format, so a `.heic` file never ends up holding JPEG bytes. Overwrite is unavailable when the app cannot encode that format, with that as the reason
- The original metadata is gone after overwrite. That is the point of the app, but the confirm step should say the original cannot be recovered
- Keep the autosave draft until the save result comes back as saved

Consent dialogs need an `Activity`, so `shared` cannot launch them. The ViewModel puts a `pendingConsent` value in state, the app launches the system dialog, and it reports the answer back through `onConsentResult(granted)`.

To verify at bootstrap:

- Photo picker URIs expose no `RELATIVE_PATH` and refuse writes, so Open image uses the document picker (`ACTION_OPEN_DOCUMENT`) instead (decided 2026-12-11, see [Bootstrap results](#bootstrap-results))
- What a pasted or shared image allows. Its URI grant cannot be persisted. It survives a background kill while the task is restored from Recents, and ends when the task is gone or the app is force stopped (measured 2026-12-11, see [Bootstrap results](#bootstrap-results)). So after a cold restore Same folder and Overwrite may have to become unavailable with a reason. The draft's own copy of the source keeps the editing itself safe
- Which formats the platform can encode, which sets the availability of Overwrite per format
- Whether Play asks for a declaration for `MANAGE_MEDIA`

## Android app

- **Compose only.** No Fragments, no XML layouts, no View-based Jetpack libraries. Sift's custom `View` pager is not repeated. Use Compose gestures unless a measured need says otherwise ([Google, Compose](research/google-guidance.md#compose-material-3-expressive-and-theming))
- **Theme.** A `CensorkaTheme` composable wraps `MaterialExpressiveTheme` with the fixed light and dark colour schemes, typography and shapes from [theme-tokens.json](theme-tokens.json). Roles M3 has no slot for go in `CensorkaColors` and `CensorkaExtras` through CompositionLocals, as in [theme.md, Compose mapping](theme.md#compose-mapping). Spacing and size tokens are a Kotlin object, so no screen writes a raw `dp`. A JVM test reads `theme-tokens.json` and fails when the Kotlin values drift from it. The app maps `ThemeMode` to light or dark, using `isSystemInDarkTheme()` for `System`. The splash screen and system bars follow the in-app choice too. The activity calls `UiModeManager.setApplicationNightMode` (API 31) whenever the mode changes, and the system reads that mode for the next launch's splash (verified on API 37.0). Material Symbols, not `material-icons`
- **Fonts.** Roboto Flex on its variable weight axis (the theme uses weight 650) and Roboto Mono at 500, both bundled in `res/font`. Downloadable fonts need the Play services font provider and a network, so they are out
- **Touch targets.** Controls draw at 44 dp and take touches across 48 dp. Material components do this themselves. Our own 44 dp controls put `minimumInteractiveComponentSize()` before the size modifier ([theme.md, touch target](theme.md#touch-target))
- **Ways in.** The single activity has an `ACTION_SEND` intent filter for `image/*` and handles a share that arrives while it is open through `onNewIntent`. The start screen shows Paste image only while the clipboard holds an image. The app checks with `getPrimaryClipDescription()`, which reads only the MIME type, so Android shows no clipboard toast. It checks again on window focus and from an `OnPrimaryClipChangedListener`, and reports the result to the ViewModel through `onClipboardChanged(hasImage)`. The clipboard is an Android fact, so `shared` only receives it. Open image uses the document picker, `ACTION_OPEN_DOCUMENT` with `image/*`, and takes a persistable read and write grant, so Same folder and Overwrite work for an opened file (decided 2026-12-11)
- **Launch.** The splash screen API with the tilt and land animated icon (design option F). The launcher icon is Redacted Line as an adaptive icon with a monochrome layer for themed icons
- **About.** It shows the version name and the commit the build came from. Source code opens https://github.com/nikableh/censorka and Send feedback opens its issues page, both in the browser through `ACTION_VIEW`, which needs no `INTERNET`
- **Experimental APIs.** Wrap still-experimental expressive components (`LoadingIndicator`, `MaterialShapes`) in thin app components so churn stays in one place
- **Text input.** State-based `TextFieldState` from the first field
- **Layout.** `FlexBox` and `Grid` instead of `FlowRow` and `constraintlayout-compose`
- **Adaptive.** Branch on `currentWindowAdaptiveInfoV2().windowSizeClass`. Never lock orientation. Cap content width. On wide windows the bottom toolbar becomes a vertical toolbar on the left, and sheets become a right side panel with layers always open. The ViewModel exposes selection, the app decides pane count. Every gesture has a visible control. Keyboard and mouse get Ctrl+Z and Ctrl+Shift+Z, R for the ruler, `[` and `]` for brush size, arrow keys for nudge and the wheel for zoom, which the design lists as candidates
- **Edge to edge.** `enableEdgeToEdge()`, `adjustResize`, apply `Scaffold` padding yourself. Splash screen API
- **Back.** Navigation 3's predictive back. For the editor's unsaved state, use `NavigationBackHandler` with `enabled` driven from state
- **Motion.** `MaterialTheme.motionScheme` specs, shared elements between the picker and the editor. Honor the animator duration scale the way Sift's `rememberAnimationsOn` did
- **Accessibility.** Semantics on every custom control, especially layer handles. Automated accessibility checks in Compose tests, plus a manual TalkBack pass before release
- **Previews.** Every screen, dialog and component has a preview that takes `UiState` directly, in light and dark, phone and tablet sizes

## Languages

Evidence for this section is in [research/languages-and-stores.md](research/languages-and-stores.md). No new locale APIs arrived in Android 16 or 17. The current approach is still the Android 13 per-app language system.

- English is the default. Russian, Ukrainian and Serbian ship at launch
- Serbian is written in both Cyrillic and Latin. Ship both, as `values-sr` (Cyrillic) and `values-b+sr+Latn`. Android never falls back from one script to the other, so every string needs both
- `androidResources { generateLocaleConfig = true }` with a `resources.properties` setting `unqualifiedResLocale=en`. This puts Censorka in the system's App languages settings with no code. `localeFilters` lists exactly `en`, `ru`, `uk`, `sr` and `b+sr+Latn`, and a check confirms the generated config has those five entries
- No in-app language list. The Settings screen has a Language row that opens the system's own per-app language page for Censorka, through an intent with `Settings.ACTION_APP_LOCALE_SETTINGS` and the data URI `package:<applicationId>`. The row has no subtitle. Android stores and backs up the choice, and the app keeps no copy. Source: [Settings reference](https://developer.android.com/reference/kotlin/android/provider/Settings) and [app languages guide](https://developer.android.com/guide/topics/resources/app-languages), read 2026-12-10
- If no activity resolves that intent on some vendor build, fall back to the app's details page with `ACTION_APPLICATION_DETAILS_SETTINGS`
- The intent needs API 33, which is `minSdk`, so the Language row is always shown
- Skip `setOverrideLocaleConfig`, the grammatical gender API and Play's automatic string translation
- Every count uses `<plurals>`. Russian and Ukrainian need the `one`, `few`, `many` and `other` forms, Serbian needs `one`, `few` and `other`, and English needs two. Source: CLDR plural rules
- Every preview and screenshot test runs in at least one of the long-text languages as well as English, to catch clipped labels
- Drafted translations get a native speaker's review before release
- Store listings for F-Droid live as fastlane metadata in all four languages (see release)

## Build and quality

- One `libs.versions.toml`. Binary convention plugins in an included `build-logic`: KMP library, Android app, Compose, tests. No `allprojects` or `subprojects`
- AGP 9 built-in Kotlin, `compilerOptions`, the new DSL only. Java toolchain set explicitly
- `FAIL_ON_PROJECT_REPOS`, build cache, configuration cache, parallel execution
- LF line endings for every text file, set in `.gitattributes` with `* text=auto eol=lf`, so checkouts match on Windows and Linux whatever `core.autocrlf` says. The one exception is `.bat` and `.cmd` files, which keep CRLF because `cmd.exe` misreads labels in LF batch files. Binary types are marked `binary`. Add new binary types there when they appear
- `targetSdk` set explicitly, never left to default to `compileSdk`
- Android Lint in CI with `checkDependencies = true` so `shared` is covered, and a baseline. `checkDependencies` alone does not reach `shared`. At bootstrap a planted `NewApi` error in `shared/androidMain` went unreported until `shared` also applied `com.android.lint`, which adds `:shared:lintAndroidMain` to `check`
- ktlint 1.8.x through Spotless, plus the compose-rules ruleset. No detekt until 2.0 is stable
- dependency-analysis plugin for unused dependencies
- No product flavors (see Play and F-Droid). An opt-in debug `applicationIdSuffix` so a debug build installs beside the release (from Sift's rewrite)
- No release candidate dependencies in a release build. Sift shipped `material3:1.5.0-rc01` in 1.0.0
- CI on every push and pull request runs lint, ktlint and tests. Sift only had a release workflow, and nothing caught a bad pattern before release
- A `CLAUDE.md` that lists these rules, the draft format contract and how to run tests and previews, so agents follow the rules instead of copying whatever is nearby

## Testing

- Most tests in `shared/commonTest` with `kotlin.test`, `runTest` and an injected `StandardTestDispatcher`. Turbine for flow sequences
- Fakes named `Fake*` that implement the same interfaces. No mocking library
- Draft store tests on a real temp folder, including torn writes, damaged files and every older format
- Template store tests on the same terms, plus applying a template to an image of another size, which must be refused with a reason
- History tests that one template apply and one style sheet each undo in one step, and that jumping back keeps the later steps for redo until the next edit. A round trip through `draft.json` keeps every step, its label, the current index and the redo steps
- Save flow tests against a `FakePhotoSaver` for every `SaveTarget`, including a per-image choice that differs from the Settings default, consent denied, same folder falling back to the album, and an overwrite of a format the app cannot encode
- A pure function for each piece of geometry (snap, nudge, hit testing), with randomized property tests where a simpler reference exists, as Sift did for its selection grouping
- Compose UI tests on the v2 APIs, on Robolectric where possible, with `TestFailurePolicy` capturing a screenshot on failure
- Roborazzi screenshot tests from the previews. This replaces Sift's `previews.py` diff tool with something CI can run
- One Macrobenchmark for startup and editor open, on a physical device

## Release and performance

- R8 with `optimization { enable = true }`. `shared` ships consumer keep rules if it ever needs any
- Baseline and Startup Profiles from a generator that seeds its own test images and walks the first-run flow, so it needs no prepared phone. The generated profile is committed
- Release workflow triggered by a tag. It checks the tag against `versionName`, fails unless the APK and bundle carry the production certificate, attests provenance and publishes the R8 mapping. Top-level `permissions: {}`. It builds the Play bundle and the F-Droid APK from the same variant and commit
- Check that native libraries are 16 KB page aligned
- Lazy initialization, no work in `Application.onCreate` that the first screen does not need
- Crash reports need no SDK and no network. An uncaught exception handler plus `ApplicationExitInfo` saves a report, and the next launch offers to share it through `ACTION_SEND`. Play users also show up in Android vitals, which needs no SDK

## Play and F-Droid

One build for both stores, with no product flavors. Play's libraries offer nothing an offline app needs. In-App Review was the only candidate, and a second variant to build, test and screenshot costs more than a rating prompt is worth. Evidence is in [research/languages-and-stores.md](research/languages-and-stores.md). If a Play-only feature is ever wanted, split into `play` and `fdroid` flavors then. Store-specific code would sit behind an interface with one implementation per flavor.

**Code and dependencies**

- No Google Play libraries, no Play services, no Firebase, no Google Gradle plugins. F-Droid's inclusion policy forbids Play Services, Firebase and Crashlytics outright, and Play does not require any of them
- No `INTERNET` permission. A CI check reads the merged release manifest and fails if `INTERNET` appears, so a new dependency cannot add it unnoticed
- Builds from a clean tag checkout with no prebuilt binaries
- About shows the commit hash, so the build reads it from git through a configuration cache safe `providers.exec`. It uses the hash alone, with no build time and no dirty flag, so F-Droid's build of the same tag gets the same bytes
- Not used, with reasons. In-App Review and In-App Updates are Play-only code, and the update check adds little for a small offline app. Play Integrity needs a backend. Crashlytics and Analytics need `INTERNET`

**Signing**

- One signing key for both stores, so users can move between Play and F-Droid without reinstalling
- On Play, choose "Change key" in Play App Signing and upload that key before any release reaches open testing or production. New Play apps otherwise get Google-generated keys by default, and then the two stores' builds can never update each other
- F-Droid publishes the developer-signed APK through reproducible builds, with `Binaries:` and `AllowedAPKSigningKeys:` in its metadata. Its `License:` field is `MIT`

**Packaging per store**

- Play gets an Android App Bundle, F-Droid gets an APK, both from the same release variant
- `dependenciesInfo { includeInApk = false }`, because F-Droid's scanner reports that block. It stays in the bundle for Play's SDK reports
- `bundle { language { enableSplit = false } }`, so picking an app language that differs from the system's works offline on Play installs
- fastlane metadata in the repo root under `fastlane/metadata/android/<locale>/`, in all shipped languages. F-Droid reads it, and the Play listing can be filled from it by hand
- One version code scheme

**Baseline Profile and reproducibility**

F-Droid's docs say `baseline.prof` is not always deterministic. If F-Droid's build does not match ours byte for byte, the first step is to make profile generation deterministic. If that fails, F-Droid can sign its own build instead, at the cost of the one-key promise for F-Droid users. Dropping the Baseline Profile for both stores is the last resort.

## Sift mistakes and how this plan avoids them

| Sift mistake | Covered by |
|---|---|
| One huge ViewModel handed to every screen | One ViewModel per screen, screens take state |
| One `SnackbarHostState` shared across screens | Per-screen host and message |
| `object` singletons, main thread by comment | Classes in the Metro graph, injected scopes and dispatchers |
| Non-observable data read in composition | Everything the UI reads comes through `StateFlow` |
| Data layer importing Compose | `shared` cannot depend on Compose |
| Swallowed write failures | Writes report failure through state |
| Silent refusals | Availability values with a typed reason |
| Hardcoded English strings | Message keys, `strings.xml` |
| No version catalog | Catalog from day one |
| RC dependency in a release | Rule in build and quality |
| Gradle task reading AGP intermediates | Not copied. Recheck only if the API 37 install issue shows up |
| Broad `configChanges` | Not used. State survives through ViewModels, saved state and the draft |
| Unsaved hand-built back stack | Navigation 3 with `rememberNavBackStack` |
| 1,000-line screen files | One file per screen, components split out early |
| State mirrored between a `View` and Compose | Compose gestures only |
| Storage importer that lost data | Draft format contract and fixtures from the first release |
| No lint, no PR CI | CI on every push and pull request |

## Version baseline

Use the [Google report's version table](research/google-guidance.md#version-baseline-december-2026), minus Room 3, KSP and Ktor. The pins that remain are Kotlin 2.5.0, AGP 9.5.x with Gradle 9.6.0, Compose BOM 2026.12.00 with Material 3 1.5.0, Navigation 3 1.2.2, Material 3 Adaptive 1.3.0, Lifecycle 2.11.1, DataStore 1.3.0, kotlinx.serialization 1.13.0, Metro 1.6.1, compileSdk 37.2 and targetSdk 37. The Kotlin and AGP fallback pairs in that table still apply.

compileSdk moved from 37.1 to 37.2 on 2026-12-11 (decided by the user at bootstrap). 37.2 is Android 17 QPR2, the newest stable minor since 2026-12-03. Compose 1.13 asks for at least 37.1, and AGP's table lists 9.4.0 as the minimum for 37.2. The DSL is `compileSdk { version = release(37) { minorApiLevel = 2 } }`, in `android { }` for the app and in `kotlin { android { } }` for `shared`.

The bootstrap build of 2026-12-11 passed `./gradlew check` with Kotlin 2.5.0, AGP 9.5.3, Gradle 9.6.0 and Metro 1.6.1, so the default pair stays. Tooling pins the doc did not give are Spotless 8.12.0, ktlint 1.8.0, compose-rules 0.6.10 and dependency-analysis 3.21.0. ktlint 2.0 changed its rule set API, so stay on 1.8 until compose-rules supports 2.0. dependency-analysis 3.21.0 warns that it is tested only up to AGP 9.3.1.

## To confirm

These are defaults I picked. Change any of them before the bootstrap build.

- **Module name.** `shared`. JetBrains names a UI-free module `sharedLogic`
- **File I/O library in `shared`.** Okio, decided at milestone 2 because `datastore-core-okio` needs it. The draft store uses the same library
- **Serbian scripts.** Both Cyrillic and Latin assumed
- **Default save target.** `Album` assumed
- **Settings storage.** Default style, default brush and recent colours are structured values, which Preferences DataStore holds only as strings. So settings use DataStore core with Okio storage, one `Settings` data class and a kotlinx.serialization JSON serializer, which gives them the same versioned format and fixture tests as the draft. Built at milestone 2 as `settings.json` in the app's files folder. Default style, default brush and recent colours joined it in milestone 4.2 as format version 2, see [Editor results](#editor-results)

## Not verified

- The builds so far covered Kotlin 2.5.0, AGP 9.5.3, Gradle 9.6.0, Metro 1.6.1, compileSdk 37.2, Compose with Material 3 1.5.0, Navigation 3 1.2.2, DataStore 1.3.0 and kotlinx.serialization 1.13.0. The Adaptive pin is not in the version catalog yet and has not been built
- The Compose BOM mapping in the Google report was inferred from the order of rows on the mapping page
- The Sift report's KMP library names were not checked against current docs. This doc relies on the Google report for those
- The editor model, gesture split and image pipeline sections are my inference and are backed by neither report
- Decoder API levels for HEIC, AVIF and Ultra HDR were not looked up
- The save location section rests on the MediaStore reference pages, Sift's code and the bootstrap probes on API 37.0. Document picker roots other than Images, encoder support for HEIC and AVIF, and Play's `MANAGE_MEDIA` policy were not checked
- Which permissions the Play library AARs merge into the manifest. Their POMs were read, their manifests were not. The CI check above covers this
- The F-Droid metadata folder name for Serbian Latin
- The design check of 2026-12-11 read the canvas notes and the text of the Settings and Export frames, not every frame's drawing
- Roboto Flex's variable weight axis on API 33. It renders 400 to 700 as distinct weights on API 37.0 and under Robolectric. The two fonts add 1.97 MB before compression (Roboto Flex 1.79 MB, Roboto Mono 0.18 MB)
- The splash animation on API 33 to 36. On API 37.0 a screen recording shows the card swing in and the bar land as drawn

## Bootstrap results

Measured on 2026-12-11 on the API 37.0 emulator (Android 17, x86_64 Google Play image) with a throwaway probe app that is not in the repository. Emulator codecs are software codecs, so encoder results say nothing about real phones.

- **Photo picker URIs.** A picked image comes back as `content://media/picker/0/com.android.providers.media.photopicker/media/<id>`. The query returns only `PickerMediaColumns`. `RELATIVE_PATH` is null, `_data` is a synthetic `/sdcard/.transforms/synthetic/picker/...` path and the display name is `<id>.png`, not the file's name. `takePersistableUriPermission` for read works
- **Writing a picker URI.** `openOutputStream` throws `SecurityException: PhotoPicker Uris can only be accessed to read`. `MediaStore.createWriteRequest` throws `IllegalArgumentException: All requested items must be referenced by specific ID`. Same folder and Overwrite therefore cannot work for an image opened through the photo picker. So Open image uses the document picker instead (decided 2026-12-11)
- **Document picker.** `ACTION_OPEN_DOCUMENT` from the Images root returns `content://com.android.providers.media.documents/document/image%3A<id>` with the real file name and flags 0x43 (read, write, persistable). `takePersistableUriPermission` for read and write works. `MediaStore.getMediaUri` maps it to `content://media/external/images/media/<id>`, whose `RELATIVE_PATH` reads as `Pictures/`. Writing with mode `wt` works on both the document URI and the mapped MediaStore URI, with no consent dialog and no permissions declared, and still works after a force stop. So a document picker supports both Same folder and Overwrite, for an image another app owns too. Measured on API 37.0 from the Images root with one file. Other roots, such as Downloads or a cloud provider, may not map through `getMediaUri`, and Same folder then falls back to the album with a reason
- **Album and same folder inserts.** With no permissions declared, inserting into `Pictures/Censorka/` with `IS_PENDING` works, and so does inserting into another app's folder such as `Pictures/SiftTest/Screens/` when the relative path is known
- **Shared images.** An image shared from the Files app arrives as a `com.android.externalstorage.documents` URI. Reading works, and persisting the grant fails. After the process is killed in the background, restoring the task from Recents still reads the URI. After a force stop, reading the stored URI fails. So the grant follows the task, not the process
- **Pasted images.** Reading the clip before the window has focus returns null. After focus, a content URI from another app reads, and persisting the grant fails. After a force stop, reading the stored URI fails
- **Encoding.** `Bitmap.compress` writes JPEG, PNG, WEBP_LOSSY and WEBP_LOSSLESS. The emulator has software HEVC and AV1 encoders with constant quality mode. No HEIC or AVIF image encoder was tested
- **Decoding.** `ImageDecoder.isMimeTypeSupported` is true for HEIF, AVIF, WebP, JPEG and PNG on API 37. No sample HEIC, AVIF or Ultra HDR file was decoded, and nothing ran on API 33
- **Locale config.** `generateLocaleConfig` writes `en`, `ru`, `uk`, `sr` and `sr-Latn`, with `defaultLocale="en"`. `localeFilters` accepts `b+sr+Latn`. The system's language page for Censorka lists them as English, Русский, Українська, Српски (ћирилица) and Srpski (latinica), so both Serbian entries name their script

## Theme and shell results

From milestone 2, 2026-12-11.

- **Colour slots the tokens leave out.** `theme-tokens.json` has 28 roles and M3's `ColorScheme` has more. The app fills the rest from the nearest role: `primaryContainer` and the `primaryFixed` and `secondaryFixed` families take `secondaryContainer`, `secondary` takes `primary`, `tertiary` and `tertiaryFixedDim` take `tertiaryFixed`, `surface`, `surfaceBright` and `surfaceContainerLowest` take `background`, `surfaceVariant` takes `surfaceContainerHighest`, `surfaceDim` takes `canvas`, `surfaceTint` takes `primary`, `onError` takes `background` and `scrim` is black. No screen built so far draws one of these slots. The design side may want real values
- **Insets.** Screens pad by the real status bar inset, not `statusBarInset` (44 dp), which is the frames' drawn status bar. The bottom gap is the larger of `bottomInset` (28 dp) and the navigation bar inset. Screenshot tests draw a 44 dp status bar so they line up with the frames
- **Sizes with no token.** The About icon is 96 dp, kept in `SpecGaps` in the app's theme code until a token exists
- **Text layout.** Token styles put half the leading above and half below every line, as CSS does in the frames. Compose's default trims it from the first and last line, which made every text block a few dp shorter than its frame
- **Dialog position.** The frames draw the Settings dialogs about 50 dp above where the system centres them
- **Copy confirmation.** On Android 13 and later the system shows its own clipboard confirmation, so the Commit copied snackbar of frame 44b appears beside it. Kept as drawn until the design decides
- **Inert controls.** Default style and Default brush draw as in the frames and do nothing yet. Paste image and Open image work since milestone 4
- **Adaptive icon folder.** The launcher icon XML lives in `res/mipmap`. In `mipmap-anydpi` AGP 9.5.3 dropped it from the build, and `mipmap-anydpi-v26` fails lint's `ObsoleteSdkInt` at `minSdk` 33
- **Screenshots.** `./gradlew :androidApp:testDebugUnitTest -Proborazzi.test.record=true` records 138 images into `androidApp/src/test/screenshots`, forty-six screens and dialogs in light, dark and Russian. `verifyRoborazzi` is not part of `check`, because images recorded on Windows may differ from a Linux CI run

## Document model results

From milestone 3, 2026-12-11. These are calls the doc and the frames left open. Each names the alternative, and the user may overturn any of them before the first release fixes the formats.

- **Coordinates and angles.** Geometry is in source image pixels, x right and y down. Rotations of rectangles, ellipses and straighten are degrees clockwise on screen, which matches the crop frame's slider (-2.5 turns the image counterclockwise). The ruler's angle is view state and reads counterclockwise from 0 to 179, as frame 6 labels it. The alternative was one convention for both, which would make either the ruler chip or the straighten slider show the opposite sign of what the frames draw
- **Strokes.** One stroke type for brush and ruler. A ruler stroke has two points, a brush stroke many. Width is in image pixels. Tip is Round or Square and end caps Round or Flat, as frame 4 draws them. The alternative was a separate straight bar type for the ruler
- **Regions.** A region is an ordered list of primitives, each added or subtracted, so Add and Subtract on a live selection keep rectangles and ellipses as shapes rather than a flattened path. The first part names the region in history ("Rectangle, solid"). Rectangles and ellipses carry a rotation, because frame 9 draws an axis-aligned selection on a turned view. The alternative was flattening every region into one polygon at Fill
- **Default names.** Strokes and regions are numbered separately, as frame 11 draws Region 1 beside Stroke 4. The number is stored on the layer and the next numbers on the document, so a number is never reused while a layer holds it and undo puts the counters back. The alternative was numbering by position, which renames layers when one is deleted
- **Strength.** Blur and pixelate store a slider position from 0 to 1, where 0 is the strength floor and 1 is 4 times the floor. A new layer starts at 1/3, which is 2 times the floor. The floor constants are in `StrengthFloor` in `shared/domain/render`, used by the preview and export alike. Frame 3 draws "60%", which is only a sample value. The alternative was absolute pixels, which would drop below the floor when a layer shrinks
- **Smart fill colour.** Worked out at render time from the source pixels under the layer, not stored. A moved smart fill layer takes the colour under its new place
- **Solid colour.** Opaque 0xRRGGBB, since the custom colour picker has no alpha
- **Image transform.** Flips first, then clockwise quarter turns, then straighten about the centre, then an axis-aligned crop in oriented image pixels. The aspect preset is kept with the transform so history can name it ("4:3, straightened 2°")
- **History.** Step 0 is the image as opened and has no row in the list. Every change to document state is a step: add, delete, duplicate, change style, rename, hide, lock, reorder, move, resize, preview opacity, one crop session, a template apply and Done on the template chip. Frame 31 draws only some of these. A change that leaves the document equal records nothing. History has no length limit, since it ends when the image closes. The alternative was keeping hide, lock and opacity out of history, which would let undo jump past them
- **Layer count on the restore card.** The layers at the current history step, hidden ones included, as the editor badge counts them
- **Restore card thumbnail and Restore.** Closed in milestone 4. The card shows the current step of the draft rendered through the shared renderer at 512 px, cropped to the tile from its top left, and Restore opens the editor. While the thumbnail renders, or if the source no longer decodes, the card shows the 52 dp tile from `components.startCard`
- **Templates.** A template keeps each layer's kind, so strokes stay strokes with width, tip and caps. Frame 21 says "4 regions" for a template saved from 3 strokes and 1 region, so the app says "layers" instead. Names are trimmed and must not be empty. Duplicate names are allowed. Template layers have no stored names and get new numbers when applied
- **Fill rule.** Lasso and polygon parts fill by nonzero winding, the default of Android and Compose paths. Hit testing, snap and the renderer in milestone 4 must all use it. The alternative was even-odd, which leaves holes where a freehand lasso crosses itself
- **Grow and shrink.** Grow never uncovers a pixel the layer covered and shrink never covers a new one. Where an outline cannot move the full amount without breaking that, it moves less. A shrink also stops before any part of an outline gets thinner than 1 px, and a part already thinner than that holds the whole outline, since every edge moves by the same amount. Rectangles, ellipses and convex outlines move exactly the amount asked, down to that floor. Sub-pixel accuracy is not a goal: a result may land a fraction of a pixel off, and the guarantee that matters is that a shrink never covers a new pixel
- **Damaged files.** `draft.json` or `templates.json` counts as damaged when it was read in full and fails to decode: broken JSON, an unknown type or enum value, a non-finite number, or a missing `formatVersion` or one newer than this build writes. An older version reads with defaults for what it lacks. Unknown keys are ignored. A save that would read back as damaged is refused, so the previous file stays. The alternative was coercing unknown values to defaults, which would quietly change a redaction
- **Unreadable drafts.** A read error is not damage and moves nothing. The start screen still shows the damaged card for it, and Dismiss reads the folder again, so a draft that reads the second time comes back as Restore. The alternative was a third card for a draft that could not be read, which no frame draws
- **Draft layer revisions.** A layer revision key is `id:revision`, numbered from 1 per layer id in the order the steps first show each distinct content. The id lives only in the key
- **Store instances.** The draft store, the autosaver and the template store are app-wide single instances, bound in `AppGraph`, because each holds its own write lock
- **Ruler angle frame.** The ruler's angle is measured on the image after flips, quarter turns and straighten, as the user sees it with the view unrotated. Only the two-finger view rotation is ignored, so a ruler at 0 stays level with the straightened text lines. Decided in milestone 4. The alternative was the source image's own axes, which would make 0 read as 90 after a quarter turn
- **One encoding for shapes and styles.** `draft.json` and `templates.json` write shapes, region parts, primitives, styles, points and the image size the same way: a `"type"` field on each shape, primitive and style, a solid colour as `"color": "#RRGGBB"`, a point as `[x, y]` and the image size as `"imageSize": { "width", "height" }`. Templates keep their relative geometry and the 0 to 1 strength check, and the draft keeps pixels. A client that reads one file reads the shapes of the other. The alternative was two encodings, `"rgb"` as a number, points as `{ "x", "y" }` and separate `imageWidth` and `imageHeight` in templates, which other clients would have to parse twice

## Editor results

From milestone 4, 2026-12-11. Calls the doc and the frames left open, each with its alternative.

- **Tools.** Frame 5 draws Brush and Ruler pressed at once, and Crop has no pressed state. So `EditorTool` holds only the exclusive tools, Brush and Select. The ruler is a toggle that works beside either one, and crop and straighten is a session with its own state that records one step on Apply. The alternative was one enum of four tools, which cannot draw frames 5 to 7
- **Ruler angle.** The angle lives in the editor's `UiState` in `shared`, because the angle dialog, match angle and the snap step all set it. It is still view state, so it is not in the draft and does not survive process death. The ruler's position and a twist in progress stay Compose state in the app, which reports the angle once on gesture end. The alternative was keeping the angle in the app, which would put frame 37's dialog outside the `dialog` field
- **Angle snap Off.** Off in the snap step menu turns angle snapping off for the open image only, since Settings has no Off. Picking a step writes Settings, as frame 45 says. The alternative was an Off value in Settings, which would change the settings format and the Snap step dialog of frame 42
- **Sheets, dialogs and menus.** The open bottom sheet and the open dialog are two fields, because frames 33, 39 and 40 draw a dialog over a sheet. Dropdown menus (snap step, layer row, template row) are Compose state in the app, since they hold nothing that needs to survive and every item calls a ViewModel method. The alternative was a menu field per menu in `UiState`
- **Text dialogs.** The app owns the `TextFieldState` and reports each change to the ViewModel, which checks the text and says why Confirm is unavailable (ruler angle not 0 to 179, empty template name, bad hex). The alternative was checking in the app, which would split the refusal reasons between `shared` and the app
- **Closing.** Closing the image always deletes the draft, after waiting for any autosave in flight, since a late write would bring the draft back. Undo, redo and history jumps do nothing while the delete runs. With changes that were not exported it asks first (frame 36), and a new image has none until its first edit. A failed delete keeps the editor open and says so. The alternative was keeping the draft after a close without changes, which would bring back a restore card for an image the user chose to leave
- **Locked layers.** A locked layer refuses move, resize, nudge, grow, shrink, Change style and Delete with a reason. Hide, unlock, rename, reorder and preview opacity still work. The alternative was locking only canvas gestures
- **Template offer.** The chip offers the first template that fits the image, until it is dismissed, a template is saved from this image, or any template has been applied in this image's history. A dismiss and a save set `templateOfferClosed` in the draft, so the offer stays closed after a restore. A save whose write fails opens it again if that save closed it. That is not an edit, so it adds no history step and leaves the unexported flag alone. The alternative was offering every fitting template in turn, which frame 22 does not draw
- **Draft v2.** `draft.json` version 2 adds `templateOfferClosed`, false when missing, so a version 1 draft reads with the offer open. The fixture `draft-v2-encoded.json` is the version 1 bytes plus that key. The alternatives were matching templates against the document's layers, which an edit after the save would break, and keeping the flag in memory, which a process kill would lose
- **Layers panel.** Its state is filled whenever the editor is ready, because wide layouts keep the panel open. Each row carries whether Change style and Delete are available, and Delete on checked rows is refused while any of them is locked. The alternative was filling the panel only while its sheet is open
- **Source pixels.** Source image pixels are the decoded pixels with the EXIF orientation applied, as every viewer shows the image. `Document.imageSize`, layer geometry, templates and the preview all use that frame, and the draft keeps the original bytes. The alternative was the stored pixel grid with orientation as part of the image transform, which would make a template saved from a portrait phone photo fail to fit the same photo opened elsewhere
- **Opening an image.** Open image, Paste and a share all go through one path. It opens the image's stream first, so a URI that no longer reads leaves the old draft restorable. Then it waits for any autosave in flight, deletes the draft that was there, copies the source into the draft folder, reads its size from the copy and saves a fresh draft at step 0. The editor then loads the draft as it does after a restore, under a new navigation key per opening, so it never reuses the last image's ViewModel. The old draft goes before the copy, so a kill in between never pairs old layers with the new image, and an image that fails to open leaves no copy behind. A copy or decode that fails after the delete still loses the old draft. A draft that cannot be deleted stays, and the start screen says so. While one image is opening, Open image and Paste are unavailable with a reason under them, and a share that arrives says it was not opened. A restorable draft is replaced without asking, since the start screen shows its card beside Open image. The alternative was asking before replacing it, which no frame draws
- **Unexported changes.** A new image starts with none. Every committed step, undo, redo and history jump sets the flag, and only a successful export will clear it, so going back to the opened image by undo still asks before closing. The alternative was comparing the current step with step 0, which would skip the question after an export followed by undo
- **Failed autosave.** A failed write shows the sticky "Changes could not be saved" once. It shows again only after a later write has succeeded and a new one fails. The alternative was a message on every failed write, which would stack sticky snackbars while storage stays full
- **Renderer frame.** Redactions render in the source frame, at any scale, before the image transform. Preview and export apply crop, straighten, turns and flips to the result, so pixelate blocks turn with the image. The alternative was rendering after the transform, which would move blocks and blur whenever the crop changed
- **What each style samples.** Blur and pixelate sample the image as drawn so far, so a blur over a solid layer stays solid. Smart fill takes its median from the source before any layer, at full resolution, in the preview and the export alike, as "Editor model and gestures" asks. A `SourceSampler` per open image reads the source in tiles of 1024 by 1024 and adds each tile to the same histograms, so a layer over a whole 50 MP photo never needs one large buffer. Medians are kept per shape, up to 256, so undo, redo and redraws do not read the source again. Done in milestone 4.2. The alternative was the median of the downsampled preview, which on fine text or dithering can differ from the export by far more than a level or two
- **Full resolution reads.** `SourceRegionReader` in `shared` reads a rectangle of source pixels, orientation applied. On Android it uses `BitmapRegionDecoder`, which ignores the EXIF orientation, so rectangles and pixels map through the eight orientations, with the orientation from the platform `ExifInterface`. The reference page lists JPEG, PNG, WebP, HEIF and AVIF with no API levels, so only JPEG, PNG, WebP and HEIF take that path. PNG and WebP take it only with a normal orientation, because the size check below catches only a missed quarter turn on a non square image, and whether `ImageDecoder` applies a PNG eXIf or WebP EXIF orientation on API 33 is unconfirmed. AVIF, any other type, a PNG or WebP with any other orientation, a file the region decoder refuses and one whose oriented size disagrees with the document fall back to one `ImageDecoder` decode, kept while the image is open: full size up to 16 MP and sampled down past that, where smart fill then reads the sampled pixels. The full resolution reader opens on first use, a smart fill render or an eyedropper read, so a draft with no smart fill layer never decodes an AVIF whole for its restore card or before its first preview. A source that opens in neither way fails the editor as an unreadable image. The platform `ExifInterface` is used with lint's warning suppressed, since its known bugs are on versions below `minSdk` 33. The alternative was the androidx `exifinterface` library, a new dependency. The alternative was a full decode for every read, which would decode a whole HEIC on each eyedropper move
- **Eyedropper.** It samples what the user sees at full resolution: `RedactionRenderer.renderRegion` reads the source around the finger, grown to every visible blur or pixelate layer that reaches it and to those under them, and draws every visible layer at its preview opacity. Solid and smart fill need no growth, since they are one colour wherever they are cut. A read past 4 MP is taken at a coarser step, since a read holds four or five copies of that size at once, and a region read that runs out of memory retries at a coarser step rather than failing the editor. Each eyedropper session keeps its last read that grew over a blur or pixelate layer, rendered with a 32 pixel margin so a patch at the layer's edge still fits, and while the document stays the same instance a later aim inside that area is cut from it, so a finger moving over a large blur renders it once. The kept read goes when picking ends. A new aim drops a lift still waiting for its read, so only the last lift picks. A reader closed while a read runs frees its memory after that read, and a region that fails to decode fails the render instead of leaving a smart fill layer undrawn. The ViewModel only gets the picked colour through `onColourPicked`. The alternative was the source alone, which frame 34's note rules out
- **Brush.** Width runs from 1 to 400, in image pixels, or in dp while Fixed size on screen is on. A stroke takes the width in image pixels at the view scale of the gesture's end, and turning the switch keeps the number. The width slider of frames 4 and 35 is logarithmic, from `Brush.sliderPosition` and `Brush.widthAt`, so frame 4's 24 px sits near the middle rather than at 36%. A tap leaves a one point stroke. A touch stream the system cancels, such as a back gesture or palm rejection, commits nothing and picks nothing. The alternative was a linear slider to 64, which matches frame 4's handle but cannot cover a wide photo
- **Style sheets.** One set of actions serves frames 3, 32 and 35, and acts on the open sheet's target. The new layer style is not history. A Change style sheet records one step when it closes, another sheet opens, or an undo, redo, history jump or new stroke comes first, so its changes always sit below that step. The custom colour dialog and the eyedropper continue the same step. Switching kinds keeps the last colour and strength the sheet had. Picking a colour makes the target solid. Strength on solid or smart fill does nothing. A locked layer refuses to open the sheet, and an open sheet whose layer gets locked shows the reason and refuses changes. The alternative was a step per change, which frame 35's note rules out
- **Recent colours.** Frame 32's row holds three fixed swatches, black, white and grey #6E6B62, then two recent colours. A custom colour confirmed in frame 33 and a picked colour join at the front. A recent colour picked again moves to the front rather than repeating, so the colour used last is never the next one dropped, and a fixed swatch colour is never added. The row keeps two. Tapping a swatch adds nothing. The file stores colours only, so the app cannot say which were picked and which custom. The alternative was a longer list scrolled in the row, which no frame draws
- **Writing Settings back.** The new layer style goes to Settings when the style sheet closes, and the brush when the brush sheet closes, so a slider drag writes once. A brush change made outside its sheet writes at once. A recent colour writes when it is added. A failed write shows "Settings could not be saved" and keeps the change for the open image. The alternative was a write on every change, which a slider sends many times a second
- **Settings v2.** `settings.json` version 2 adds `defaultStyle`, `defaultBrush` and `recentColors`, written as `draft.json` writes styles and colours. Each reads alone and falls back to its default, and out of range values are clamped, so one value this build cannot read never resets the theme or the rest of the file. A version 1 file reads with the defaults. The alternative was failing the whole file, which DataStore's corruption handler would replace with defaults
- **Blur shape.** The Gaussian is three box blur passes each way, sized so their variance is at least sigma squared and under 1.2 times it, which keeps the cost the same for any sigma. Only pixels the layer covers contribute, and antialiased edge pixels blend by their coverage. The alternative was an exact Gaussian kernel, which at a 200 px brush's sigma would take minutes on a full size photo
- **Hidden layers and preview opacity.** Hidden layers draw in neither the preview nor the export. The preview draws each layer at its preview opacity and export ignores it, through one render mode flag
- **Icons.** The editor's icons are vectors traced from the frame drawings, on a 24 viewport with 2 px strokes. Material Symbols would need a download. The alternative was the Material Symbols set, which the design side may still swap in
- **Back.** System back and the close button both go through the close step, so a back press with unexported changes asks first (frame 36) and every way out deletes the draft. The alternative was letting back pop the screen and keep the draft, which would bring back a restore card for an image the user left
- **Undo long press.** A long press on Undo opens the history sheet whenever history has rows, even when Undo itself is unavailable after undoing to step 0. Otherwise it shows the reason tooltip like a tap. The alternative was opening history only while Undo is available, which would hide redo steps after undoing everything
- **Unavailable buttons.** Undo, Redo and other refusable buttons stay tappable. A tap or long press on an unavailable one shows its reason in a plain tooltip below it, as frame 2 draws "Nothing to redo"
- **Preview size.** The editor decodes the source at 1.5 times the window's longer side, capped at 4096 px, and renders the preview from that. Zooming in past that shows upscaled preview pixels. The alternative was tiling at full resolution, which belongs with the export work
- **Image position.** The image is centred in the area between the zoom chip and the brush options row and fitted to it. Frame 2 draws it from the top of that area, which only matches for one aspect ratio
- **View gestures.** Pan, pinch zoom and two-finger rotate act only while two or more fingers are down. One finger stays free for the brush and the selection tools. Zoom is clamped from 25% to 4000%, and a tap on the zoom chip resets the view
- **Shares.** The activity is `singleTask`, so a share while the app is open reaches the running stack. Screens above the editor close, and an open editor leaves through its close step, so unexported changes ask first (frame 36). Discard returns to the start screen, which opens the shared image. Keeping the image, or a draft that cannot be deleted, drops the share. Only `content:` URIs are accepted, by the share intent and by the importer. A share is taken once, so recreating the activity does not open it again, and a Recents relaunch of a killed task, which carries the first share intent again, opens none. The alternative was replacing the open image without asking, which would lose unexported layers with no prompt
- **Paste.** Paste reads the clipboard image URI at the tap. If the clipboard no longer holds a `content:` one, the start screen shows the sticky "The image could not be opened" message and the draft stays
- **Open image grant.** Open image asks for a persistable read and write grant, and keeps a read grant when the provider refuses write. The editor reads only the copy in the draft folder, so a lost grant does not break a restore
- **Failed editor.** A draft whose source no longer decodes, or that fails to load, shows a failure screen with the reason and a Back button. Back from it leaves without the close step, because there is nothing to export
- **Live stroke.** A stroke in progress is drawn in Compose over the preview, in source pixels mapped through the image transform and the view, with the tip's join and the caps the export rasterizer uses. Solid shows its colour. Blur and pixelate show the preview under that blur or pixelate inside the path, from an effect image of the whole preview made off the main thread for the style and the width rounded to quarter octaves. Until it is ready, and for smart fill without a preview, the path shows the translucent ink overlay, and smart fill shows the median of the preview under up to 64 of its points. The committed path stays drawn until the new preview arrives, or for 5 seconds. A second finger drops the stroke, and the rest of that gesture moves the view. The alternative was rendering each move through the shared renderer, which a 50 MP photo cannot keep up with
- **Loupe.** It shows while drawing when the Settings loupe flag is on, and always while the eyedropper aims. It is 128 dp across, 104 dp above the finger for the brush and 120 dp for the eyedropper, and flips below the finger near the top of the screen. The brush loupe shows the scene at 2.5 times with the brush's outline. The eyedropper loupe shows the 24 by 24 source pixels around the aim at 8 dp each, turned with the view, read at full resolution through `renderRegion` with the latest aim winning. A pick on lift waits for that pixel's read. The alternative was sampling the downsampled preview, which frame 34's note rules out
- **Eyedropper mode.** The sheet it came from leaves the screen without closing, so the style step stays open, and returns after a pick or Cancel. System back while aiming cancels the pick, as Cancel does
- **Text hint.** "Got it" on frame 3's hint hides it for as long as the editor screen lives, including rotation, and it shows again on the next image. The alternative was a Settings flag, which would change the settings format
- **Long segment labels.** A segmented row whose labels do not fit on one line becomes two rows of two, as Change style does in Russian. The alternative was cutting the labels short
- **Brush size label.** The size chip and the brush sheet say px even while Fixed size on screen is on, as frame 4 does, though the number is then dp
- **Sheet height.** Each sheet is as tall as its content, so frame 32's solid sheet is shorter than frame 3's blur sheet. Frame 32 keeps frame 3's height
- **Stroke width and colour sheet.** Frame 35's sheet opens from `EditorSheet.LayerStyle`, which the style button in frame 10's options row and Change style in frame 20's menu set since milestone 4.4
- **Ruler angle actions.** A twist or handle drag reports its angle on gesture end, and the ViewModel snaps it again to the active step, so only multiples of the step are reachable by turning. A touch that turns less than 1 degree, like a tap on the handle or two fingers resting on the band, reports nothing and shows the angle unsnapped, so it cannot snap away a typed or matched angle. A typed angle (frame 37) and match angle (frame 38) set the exact angle and never snap, since typing is how frame 42 says an exact angle gets set and a text line is rarely on a step. Picking a step in frame 45 turns snap back on, writes Settings, keeps the step for the open image if the write fails, and leaves the ruler where it is. The alternative was snapping typed and matched angles too, which would make match angle useless on a line tilted 3 degrees
- **Locked stroke.** With the ruler on, a stroke becomes two points: where the finger landed, and the last finger position projected onto the ruler's line through it (frame 7). The ruler angle is mapped through the image transform onto the source, so a flipped or turned image locks the way the user sees it. A tap stays one point. `rulerStroke` in `shared` does this for the app's live bar and again in `onStrokeDrawn`, so the app may pass raw finger points. The alternative was a bar covering the whole range the finger swept, which would keep a stroke the finger drew back over
- **Snap to layers.** It applies to ruler bars, frame 18's case, and to regions and bars drawn, moved and resized, see **Region snap**. Ruler bars snap in the ruler's frame. `rulerStroke` measures each end along the ruler direction (`rulerDirection`, so flips, quarter turns and straighten are covered) and across it, against the features of other visible layers: stroke ends, and the box corners of layers that are not strokes. A stroke's box is left out, because on a tilted bar its corners sit where nothing on screen marks them. The start snaps along and across, each on its own, to the nearest feature coordinate within reach, and draws no guide, because frames 7 and 18 draw none and a bar started in a column of bar starts would get one on almost every stroke. The end only slides along the ruler line, so snapping never bends the bar off the ruler. Of the features within reach along the ruler, it takes the one nearest the bar's line across it, then the nearest along, and a feature the end already sits on wins, so a finished bar relocks to itself. In frame 18 the finger at paper x 135 is 7 units from the end of the bar above at 128 and 5 from the first bar's end at 140, two rows up, and the end meets the bar above, with one guide through both ends, tilted with the paper. The alternative was the nearest feature along the ruler, which picks 140 there. The cost is that a finger 1 unit from one end can snap to another end up to 8 dp away, if that one sits nearer the bar's line. On a tilted receipt this keeps snaps to ends that really line up, where snapping to source x and y caught most bar ends. Freehand brush strokes do not snap, because moving one end point would kink the line, and frame 18's note names bars and regions. The reach is 8 dp on screen (`SNAP_DISTANCE_DP`). The Layers toggle in the Snap pair changes the open image only, and Settings holds its default, as frame 18's note says. The alternative was the toggle writing Settings, as the snap step does
- **Snap guides and ticks.** Guides and the snapped flag come back from `rulerStroke` and live in the app with the gesture, not in `UiState`. A guide is a segment in source pixels from the snapped end of the bar through every feature lined up with it along the ruler, so on screen it runs across the ruler and tilts with it. A snapped start has no guide, so it draws nothing and does not tick. The snapped end comes from the start and the feature alone, so its guide stays equal while the finger moves within reach. The app ticks when a live bar gains a guide it did not have, so an end landing on a target ticks and an end leaving one does not, and while twisting when the shown angle, snapped at `RulerState.activeSnapStep`, moves to another step, if `hapticTickOnSnap` is on. The app does not call `crossedSnap`. The alternative was reporting every move to the ViewModel, which the gesture split rules out
- **Match angle.** The finger goes down on the first point and lifts on the second, both reported in source pixels with the view scale. Points closer than 16 dp on screen, and never less than 1 source pixel, set nothing, keep the mode open and put the reason in `RulerState.matchAngleLift`. The live readout uses the same `matchMinDistance`, so it never promises an angle the lift refuses. Cancel only leaves the mode, because the angle changes only on a lift. Strokes and twists are ignored while matching. The alternative was ending the mode on a lift too short to measure, which would leave the user unsure whether it took
- **Ruler placement.** The ruler's centre is app view state in output pixels, so it stays on the same part of the image through zoom and pan, and starts at the image centre each time the editor opens. Only the angle lives in `RulerState`. The band is 64 dp high and twice the screen diagonal long, so it always crosses the screen. The grip moves it, the handle turns it about its centre, and two fingers that land with the first one on the band move and turn it together and never move the view. A stroke may start on the band. The alternative was keeping the centre in `UiState`, which would send every move of the grip to the ViewModel
- **Twist feedback.** While turning, the band's controls hide and frame 6's protractor shows about the ruler centre, a quarter circle from 0 to 90 degrees or a half circle past it, with a tick every snap step and at least every 5 degrees (every 15 with snap off). The band shows the snapped angle during the gesture, and the same angle is reported on lift, so the ruler does not jump when the ViewModel snaps it again
- **Haptic constants.** A tick is `HapticFeedbackType.SegmentTick`, and `SegmentFrequentTick` for the 1 degree step, where a step change can come every few pixels. It plays when the twist's shown angle moves to another step and when a live bar gains a new guide, read from state with `LocalHapticFeedback`. Several steps crossed within one frame give one tick
- **Ruler visibility.** The ruler hides while comparing, while the eyedropper aims, during crop and during match angle, and its options row (frame 5) replaces the tip chip with the snap step chip and Match angle. The loupe still shows during a ruler stroke when the Settings flag is on. Frames 7 and 18 draw without it, so their screenshot fixtures turn it off
- **Region snap.** Regions snap in the frame the user sees them in, never on the source axes, so a straightened or turned image does not catch edges that only line up in source pixels. A region's frame is the rotation of its first rectangle or ellipse, which the app sets so a new shape is upright on the image as shown (`SnapFrame.shown`, the two-finger view rotation ignored as for the ruler angle) or along the ruler with the ruler on (`SnapFrame.ruler`, frame 8's note). A region that starts with a lasso or polygon uses the image as shown. In that frame other layers offer only what is marked on screen: box edges of rectangles, ellipses and bars that lie along the frame within half a degree, corners of rectangles that do not, polygon corners and stroke ends. A bar's box reaches half its width across it, and along it only past round caps. A turned ellipse, a lasso and a tilted stroke offer nothing more, because their box edges sit where nothing is drawn. A corner or stroke end catches an edge only when it lies beside that edge, within the snap reach of its span, so an end far above a box does not pull its side. On six bars along paper turned 30 degrees, an upright box moved across the photo snaps at about 11 percent of positions, all near a bar end, where source axes snapped at about 69 percent. Rectangles and ellipses are dragged out with every edge snapping on its own, polygon corners snap on each axis, moves snap with `snapMove` and handle drags with `snapResize`, in the frame's coordinates. A bar moved snaps its ends along itself and its sides across, and a dragged bar end slides along the bar to a feature within reach along it, the one nearest the bar's line across, as a ruler bar's end does in frame 18. A freehand stroke never snaps. A new Add or Subtract part also snaps to the live selection. These are pure functions in `shared` that return guides and the snapped flag like `rulerStroke`, and the app calls them live while `snapToLayers` is on. The ViewModel stores what the app passes on gesture end and does not snap again, so the shape never jumps on lift. The alternative was snapping source boxes, which on a tilted receipt caught most bar ends in 4.3
- **Turned shapes in a resize.** A handle drag stretches every part along the region's frame. A rectangle or ellipse turned against that frame, such as a second part drawn at another view angle, keeps its rotation and stretches along its own axes by the frame's stretch measured on them, so it stays a rectangle or ellipse. The alternative was turning it into a polygon, which would lose its shape in history names and in grow and shrink
- **Live selection.** Frame 9's combine row shows New whenever nothing is selected, and Subtract is unavailable then with the no selection reason. A shape with no area, such as a drag that never moved or a lasso of two points, leaves the selection as it was. Fill records one Add region step in the new layer style, then clears the selection and sets the combine back to New, and selects nothing. Brush clears the live selection, since only Select draws it. A live selection and a selected layer never exist at once: drawing a selection drops the layer, and selecting a layer drops the selection. The alternative was keeping both, which frames 9 and 10 cannot draw in one options row
- **Selecting layers on the image.** A tap with Select or a long press with any tool selects the topmost visible layer within 12 dp of the finger (`HIT_SLOP_DP`), locked layers included, whose actions then show the lock reason. A tap that hits nothing clears the layer and the live selection, and a long press that hits nothing changes nothing. While the Polygon shape is chosen, taps place corners and only a long press selects. Drawing a stroke clears the selected layer, so the brush's options row comes back. Duplicate selects the copy when the source was selected. A selected layer that an undo or a delete removes stays unselected when a redo brings it back, and a checked row comes back unchecked. The alternative was selecting on tap with any tool, which would take the brush's dots
- **Layer gestures.** `onLayerChanged` records Move when the new shape is the old one moved, within 0.01 px, and Resize otherwise. A shape of the other kind, a region whose first part is not Add and a shape with no area are ignored
- **Adjust panel.** X, Y, W and H are the layer's box in the image as shown, after flips, turns, straighten and crop, in pixels from the crop's top left, so they match what the user sees. Nudge arrows move in the same frame, so Left moves the layer left on screen while the view is not turned, and each tap or long press is its own step. Grow and shrink step by 2 px and keep milestone 3's floor and reasons. The alternative was source pixels, which after a quarter turn would make Left move the layer up
- **Layer names.** Rename trims the name, and an empty name puts the default back. A name longer than 64 characters is refused with a reason, so a pasted paragraph does not become a row. The alternative was no limit, which no row layout survives
- **Preview opacity.** It was in `draft.json` version 1 from the start, with 1 as the default, so the panel and menu sliders needed no format change. A slider records one step on release, clamped to 0 to 1, locked layers included
- **Selection gestures.** Frame 9's options row shows the combine chips, then Fill, then the shape chips, and scrolls when they do not fit. With New, a drag inside the live selection moves it, and with Add or Subtract it draws a new part. A handle wins only when the finger is on its knob, or within half the 48 dp touch target outside the shape, so a thin bar stays draggable by its body. Rectangles and ellipses are dragged out, a lasso adds a point every 2 dp and never snaps, and a polygon places a corner on each tap or lift and closes when a corner lands within 24 dp of the first one, once it has 3. While a polygon has corners every touch goes to it. Changing the tool, shape or combine drops an open polygon
- **Layer gestures in the app.** A long press with any tool selects the layer under the finger, and with no hit the stroke goes on. A finger that grabbed the selected layer, one of its handles, or the live selection or its handles never turns into a long press, so a pause to aim before a drag keeps the drag and the live selection. The alternative was letting the long press win, which dropped the live selection with no undo. A region resize stops where its narrowest part keeps 1 px each way, so the ViewModel never refuses the result and the outline never springs back after 5 s. A move or resize draws the layer live over a preview rendered without it, and calls `onLayerChanged` once on lift. The live layer stays drawn until the next preview arrives, or for 5 s at most, so the image does not flash. Freehand strokes move but have no handles. A locked layer starts no drag, shows no handles, and its buttons show the lock reason. Region layers take frame 10's outline with frame 9's handles, since frame 10 draws only a bar. Snap ticks fire when a drag gains a new snapped line, as **Snap guides and ticks** says. The touch marker shows during edits, and the loupe does not
- **Layers sheet rows.** A row's subtitle says Hidden, then the editor opacity such as "40% in editor", then the style, as frames 11 and 20 do. The options row pill shows only the style. A thumbnail is the original image around the layer's box with that layer alone drawn on it, so a row never shows another layer. Frame 11 draws a bar on a plain paper tile, and the app shows the photo there instead, since a plain tile tells two bars apart only by angle. A subtitle that does not fit wraps and the row grows past 56 dp, as Russian "Заливка, 24 px" does, so no text is cut. Rows reorder by dragging the handle, and Move up and Move down are not built
- **Saving a template.** Frame 40 opens with an empty name and counts the visible layers. A name is trimmed, must not be empty and keeps to 64 characters like a layer name (`Template.MAX_NAME_LENGTH`), each refusal with its reason under Save. The dialog says the source image size, oriented as **Source pixels** says, not the cropped size, because layers and templates are in source pixels and a template applies only to an image of that size. Save closes the dialog at once and a failed write shows the sticky "The template could not be saved", so the typed name is lost on a failure. A saved template is not offered back to the image it came from, after a restore too, as **Template offer** says. Ids are random UUIDs from an injected `IdGenerator`. The alternatives were keeping the dialog open until the write returns, and no length limit
- **Applying a template.** Apply on a picker row or the offer chip adds the layers on top, marked for review, as one step, closes the picker and drops any selection. Only an image of the exact saved size takes it, as the spec says, and other sizes show the size reason, as **Template picker in the app** says. Layers stay in source pixels, so a template applies the same under any crop, turn or flip
- **Template chip, frame 23.** Done clears the review mark on every layer that has it, as one step. Undo on the chip goes back to just below the latest template apply, so it takes the whole template away even after later edits, which stay reachable by redo. With the apply as the current step it is plain Undo. The alternative was plain Undo, which after any later edit would undo that edit instead of the template
- **Template menu, frame 41.** Rename opens a name dialog with the same checks as Save. Delete asks nothing and shows a transient "Shipping label deleted" message with Undo, which puts the template back at its old place in the list. Undo is gone once the message goes. A failed rename, delete or undo shows its own sticky message. `UserMessage` gained an optional `action` for this, handled by `onUserMessageActionClicked`, and a `subject` that is never shown. A delete sets it to the template id, so deleting a second template of the same name shows a new snackbar with its own full time. A rename dialog whose template is deleted closes
- **Crop session.** Frame 12's buttons act on the image as shown: a turn turns the crop frame with the image, and a flip mirrors the frame, turns the straighten angle the other way and, after an odd number of quarter turns, flips the source's other axis. `CropEdit` in `shared` holds the frame the user asked for, and the crop it records is that frame shrunk about its centre until it fits inside the straightened image, so the output never has empty corners and straightening back to 0 gives the frame back. A frame whose centre lies in an empty corner of the straightened image crops about the nearest point 1 px inside its edge, so a frame dragged there stops at the edge instead of jumping to the middle. Straighten is clamped to 45 degrees either way. Apply records one Crop step and touches only the transform. Both flips become a half turn and a crop of the whole unstraightened image becomes no crop, so an Apply that changed nothing records nothing, and a crop that already fits is never shrunk again. Cancel drops the session, and system back during crop should call it. The close step still closes the image during crop, so a share waiting for the close is not stuck. The alternative was letting a straighten leave empty corners, which `outputSize` would export
- **Crop reset and aspect.** Reset goes back to the image as opened: no crop, straighten, turns or flips, and Free. Cancel is the way back to the transform the session started from. 4:3 and 16:9 lie the way the current frame lies, so a portrait photo gets 3:4 until the frame is dragged wider than tall, and a square frame takes the way the image lies. Original is the image as shown after quarter turns. Picking a ratio cuts the largest frame of it out of the middle of the current one, and a drag with a ratio is cut about its centre to that ratio. The alternative was a separate portrait and landscape choice, which frame 12 does not draw
- **While cropping.** Undo, redo and history jumps wait with the "Apply or cancel the crop first" reason, sheets do not open, and strokes, taps and long presses on the image do nothing. Opening crop closes the open sheet and ends the live selection, the selected layer, match angle and the eyedropper
- **Template picker in the app.** Frame 21 has no Apply on a row from another size, so a tap on that row shows the size reason in a tooltip and the row carries it as its state description. Each row's tile draws the template's layers where they would land on an image of its size, solid layers in their colour and effects in the overlay's soft ink, since a template stores no pixels. Frame 21 draws plain bars there. With no templates left the sheet says how to save one. The only way into the picker is the name on frame 22's chip, as the frame draws it. Once the offer is dismissed or used, or a template is saved from the image, the picker cannot be opened for that image, also after a restore. An image with no fitting template never gets an offer, so templates from other sizes can never be seen, renamed or deleted. No frame draws another entry, so that gap is reported and waits for a decision
- **Template messages in a sheet.** The picker and the layers sheet are their own windows, so while one is open it hosts the snackbar. A delete's Undo stays tappable over the picker, and a failed template save shows over the layers sheet at once. Undo on a message calls only `onUserMessageActionClicked`, which clears the message itself. Calling `onUserMessageShown` as well would mark a save failure as seen and could wipe the restore failure that Undo may raise
- **Template chips, frames 22 and 23.** The chip sits 6 dp above the options row, as both frames place it, and hides while compare is held. When the text does not fit on one line beside the buttons, as Russian "Шаблон «Shipping label» применён" does not, the buttons move to a line under it and the chip grows, so nothing is cut. Layers in review get frame 23's dashed lime outline 4 dp outside the layer with an ink keyline, through the same outline geometry as a selected layer, and the selected layer shows its own outline instead. The dashes are 6 dp with 5 dp gaps, the match line's, since frame 23 draws a CSS dashed border with no lengths
- **Crop in the app.** Frame 12 replaces the canvas and chrome while the session is open, and dialogs still show over it. The image is rendered once per session with its layers and no transform, and the turns, flips and straighten of the session map it on screen, so the buttons need no new render. The crop frame stays upright with the image turned under it. A drag on a handle or inside the frame draws `CropEdit.constrained` live in Compose state and calls `onCropRectChanged` once on lift, a move slides the frame and stops at the image edge, and a second finger or a cancelled stream reports nothing. View zoom does not apply during crop. The straighten ruler is Material's slider with frame 12's ticks and marker, in half degree steps, and it reports while it moves since nothing is recorded until Apply. System back calls Cancel. When the bar's labels do not fit on one line, as in Russian, Reset and Apply move under the title
- **Inert controls.** Export draws as its frame does and does nothing yet. Crop opens frame 12 and Save as template opens frame 40 since milestone 4.5. The brush size and tip chips open frame 4 and the style button opens frame 3 since milestone 4.2, Ruler toggles the ruler since milestone 4.3, and Select and the Layers button work since milestone 4.4. Default style and Default brush in Settings still do nothing

## Build order

One milestone at a time, each ending in local commits on `main` and a short report to the user of what works and what was not checked. A milestone is done when its checks pass. A green build alone is not a check of anything visual or on a device.

1. **Bootstrap.** `build-logic`, the version catalog, `shared` with one ViewModel and one `commonTest`, and `androidApp` showing that ViewModel's state on screen. Lint, ktlint with compose-rules and the CI workflow run. The manifest check for `INTERNET` fails when the permission is added on purpose. Run the bootstrap checks from [Image pipeline](#image-pipeline), [Save location](#save-location) and [Not verified](#not-verified), and report any that disagree with this doc before going on.
   Done when `./gradlew check` passes locally and the app installs and shows its state.
2. **Theme and shell.** `CensorkaTheme` from the tokens, bundled fonts, launcher icon from `branding/`, splash animation, edge to edge, Navigation 3 with the start screen (frames 1, 46), Settings (14 to 14d, 42, 43) and About (44, 44b). Real DataStore settings, the Language row and the theme switch.
   Done when the token drift test passes, and Roborazzi screenshots of these screens in light, dark and Russian match their frames by eye.
3. **Document model, draft and templates.** The domain model, history, snap and geometry functions, `draft.json` v1 with the undo history and `templates.json` v1, each with its first fixture. Autosave, the restore card (15) and the damaged draft card (29).
   Done when the `commonTest` suites for history, geometry, draft and templates pass, including torn writes and the fixtures.
4. **Editor.** Opening by picker, paste and share, the image pipeline for preview, the canvas with pan, zoom and rotate, then the tools in frame order: brush and styles (2 to 4, 32 to 35), ruler (5 to 7, 37, 38, 45), selection (8, 9), layers (10, 11, 19, 20, 39), templates (21 to 23, 40, 41), loupe, compare and snap (16 to 18), crop (12), history (31) and close confirm (36).
   Done when every listed frame has a screenshot test and a manual pass on a phone works through each tool once.
5. **Export and saving.** Export (13, 47), metadata stripping, formats, the strength floor, Share and Copy, `PhotoSaver` with all three targets and the per-image override (24 to 27), save failures (30) and the crash report card (28).
   Done when the metadata fixture test, the strength floor test and the `FakePhotoSaver` cases pass, and a manual save to each target works on a phone, including Overwrite's consent dialog.
6. **Wide layouts and release.** Chromebook and tablet layouts, keyboard and mouse, Baseline Profile, the release workflow, fastlane metadata in all languages, and the reproducibility check.
   Done when the release workflow builds a signed bundle and APK from a tag locally or in CI, and a tablet or Chromebook emulator pass works through the editor.
