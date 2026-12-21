# Code map

Where things are and how a change goes through the code. The reasons are in [architecture.md](architecture.md).

## How it fits together

- `shared` holds everything that is not drawing or Android. `domain/` has plain values and pure functions, `data/` has files and repositories, `ui/<feature>/` has one ViewModel and its `UiState` per screen, and `di/AppGraph.kt` connects them
- `shared/src/androidMain/` has the Android side of shared interfaces. `platform/` has decode, encode, save, import, region reads and exit records, and `render/` has the mask rasterizer, the stroke geometry it shares with the brush size preview, and bitmap work. `CensorkaApplication` creates them and hands them to the graph
- `androidApp` draws. Each screen has a Route and a Screen. The Route collects the ViewModel's state, owns Android work such as the photo picker and the share sheet, and passes state and callbacks down. The Screen gets plain values, so previews and tests can call it
- `MainActivity` hosts every screen. `settings/SettingsActivity.kt` shows Settings alone when the system's App info page opens it, and both set their theme through `shell/ThemedContent.kt`. Its Up restarts `MainActivity` on Settings above Start, which `opensSettings()` in `shell/OutsideRequest.kt` reads
- `shell/CensorkaNavigation.kt` holds the back stack, and `shell/ScreenTransitions.kt` how screens open and close, including `ScreenFrame`, which wraps every entry and draws the back gesture, with the timings in `theme/ScreenMotion.kt`. The splash exit timings are in `theme/SplashMotion.kt`. `theme/` holds every token. `ui/` holds components that more than one screen uses
- Some shared components still live in `editor/`. Settings opens the editor's `StyleSheet` and `CustomColourDialog`, and Export uses `SegmentedRow`, `SheetSlider` and `ValueLabel`. Export's preview uses `OriginalButton`, and its back gesture is `OverlayBackFrame` in `shell/ScreenTransitions.kt`, which draws it with the screens' back poses. Export's file card and Metadata removed card are `ListRow`s from `ui/ListRows.kt`, so a change to the Settings rows shows there too. The start screen's shared image sheet in `start/SharedImageSheet.kt` is an `EditorBottomSheet` with a `SheetTitle`, and it takes `ImageThumbnail` and the card buttons from `start/DraftCards.kt`. A change to one of them shows on both screens. The start screen and About draw the same `AppIcon` from `ui/AppIcon.kt`. Export's action row and the start screen's Paste image show a refusal with `ReasonToast` from `ui/ReasonToast.kt`, and Paste image and Open image are `LargeButton`s whose refused look Save copy shares through `refusedIf`

## One edit, from finger to file

1. A gesture runs in Compose state in the app (`CanvasEdits`, `CanvasToolState`, `RulerViewState`). `CanvasEdits` draws areas with Select and takes the layer gestures with Pointer, the only tool that edits layers, and which also makes a tapped layer current. It calls `domain/geometry` itself for snapping and limits, so the finger sees the result. Nothing reaches the ViewModel while it moves. The canvas shows the document the lift would record, through a patch the renderer makes. Sliders are the exception and report every move
2. When it ends, the screen calls one callback in `EditorActions`, and `EditorRoute` passes it to one `EditorViewModel.onXxx()` method
3. The ViewModel checks the result, without snapping it again, or calls a pure function for a button such as Grow. It records the new `Document` in `History` with a typed `HistoryLabel`. One user action is one step. An area drawn with Select becomes a region layer on lift, one Add region step through `onRegionDrawn`, which picks the pointer. View and tool state, such as the current layer, the tool, the ruler and the new layer style, stays in the ViewModel's `Controls` and never records. `addLayer` in `EditorViewModel` puts every new layer just above the current one and makes it current
4. `Autosaver` holds the one live `Draft` and writes it. The editor and Export both read and change it there
5. `uiState` is built again from the draft, the editor's controls and Settings. The Route renders the new document through `PreviewRendering`, one render at a time through `latestRenders`
6. Export renders the same document at full size through the same `RedactionRenderer`, so the preview and the file cannot disagree

## Where a change goes

| Change | Start here | Also needs |
|---|---|---|
| What an edit does to a layer | A pure function in `domain/geometry` with a `commonTest` | The ViewModel method that records it |
| A new editor action | `EditorViewModel`, in the section for its tool, with an `Availability` in `UiState` if it can be refused | The matching actions class in the app, `editorActions` in `EditorRoute`, and a history label with its text in `EditorText.kt` |
| What a drag snaps to | `domain/geometry/RegionSnap.kt` for shapes and layers, `Snap.kt` for ruler strokes, `AngleDetent.kt` for the view rotation and the straighten ruler | `RegionSnapTest`, and `CanvasEdits.kt` only if the gesture itself changes |
| A gesture or handle | `CanvasEdits.kt` and the overlay of that tool | A test like `SelectionGestureTest` |
| Moving the view onto a layer | `onLayerLocateClicked` in `EditorViewModel` sets `locateLayer`, `LocateEffect` in `editor/EditorScreen.kt` takes it, and `focusTarget` and `glideTo` in `CanvasViewState.kt` move the view | `EditorLayersTest`, `CanvasFocusTest` |
| A polygon's corner handles, after a second tap on it | `domain/geometry/PolygonCorners.kt` moves, adds and removes corners, `EditHandle.Corner` and `Middle` in `CanvasEdits.kt` take them, `drawCornerOutline` in `SelectionDrawing.kt` draws them and the marked one, `onImageTapped` switches the mode, and `onCornerMarked` and `onCornerRemoveClicked` drive Remove corner in `LayerOptionsRow` | `PolygonCornersTest`, `SelectionGestureTest`, `EditorLayersTest` |
| Turning a layer | `rotationPivot`, `rotated` and `rotate` in `domain/geometry/LayerEdits.kt`, `EditHandle.Rotate` and `TurnDrag` in `CanvasEdits.kt`, the knob in `drawLayerOutline`, and `onLayerRotated` | `LayerRotationTest`, `EditOutlineTest`, `SelectionGestureTest` |
| A menu in the editor | `EditorMenu` in `editor/EditorMenu.kt`, which leaves room for the shadow while the menu opens and closes | `EditorMenuTest` |
| Which options row a tool shows, and the ruler button pinned at its end | The `when` in `ReadyChrome` in `editor/EditorScreen.kt`, and `OptionsRow` in `editor/SelectionChrome.kt` | `OptionsRowFitTest` |
| The toolbar, how it scrolls, shades its ends and brings a picked tool into view | `EditorToolbar` in `editor/EditorChrome.kt`, and `SideToolbarLength` there for a wide window | `ToolbarScrollTest` |
| Compare, the Original button with the Hand and Space | `OriginalButton` in `editor/EditorChrome.kt`, `editorKeys` in `editor/EditorKeys.kt`, `comparing` in `EditorRoute` | `OriginalButtonTest`, `EditorKeysTest` |
| The brush row's Snap and Loupe buttons, its refusal note with New layer, which the eraser leaves out, and the ruler menu with its Step row | `BrushOptionsRow`, `ToggleChip`, `RefusalNote`, `NewLayerChip` and `RulerMenuButton` in `editor/EditorChrome.kt`. The Loupe button writes Settings through `onLoupeToggled` | `BrushOptionsRowTest`, `SnapMenuTest`, `EditorMenuTest`, `EditorViewModelTest` |
| Crop frame drags | `dragCrop` in `domain/geometry/CropDrag.kt`, through `CropEdit.dragged`. In `CropHandles.kt` beside it `cropGrab` says which part a finger holds and `cropSideHandle` where a side's handle lies | `CropEditTest`, `CropHandlesTest`, `EditorCropTest` |
| Crop zoom, its gestures and what the crop canvas draws | `CropCanvas` in `editor/CropCanvas.kt`, over a `CanvasViewState` that `CropContent` holds. `cropPanLimit` there says how far it pans | `CropZoomTest`, `CropMotionTest`, `BackGestureExclusionTest` |
| Crop motion | `editor/CropMotion.kt` for the turn and flip, `StraightenDial` in `CropContent.kt` for the ruler | `CropTurnDrawingTest`, `StraightenDialTest` |
| A chip with two forms | `FormSwitch` in `editor/FormSwitch.kt` draws the form dots and the slide for Rectangle, Ellipse, 4:3 and 16:9 | `ShapeChipTest`, `AspectChipTest` |
| Export's full screen preview | `ExportPreviewViewModel` in `shared/ui/export` encodes both sides through `data/export/ExportEncoding.kt`, which Export's own exports share. `export/ExportPreviewRoute.kt` decodes the files through `render/ViewerPicture.kt`, and `export/ViewerImage.kt` and `ViewerZoomState.kt` hold the gestures, with the numbers in `theme/ViewerMotion.kt` | `ExportPreviewViewModelTest`, `ViewerGestureTest`, `ExportPreviewScreenshotTest` |
| How a redaction looks | `domain/render`, never the canvas or Export alone | The export coverage test and `RedactionStrengthTest` |
| Which blur or pixelate layers draw as one group, and what a group holds in memory | `DrawSteps.kt` turns each layer into paints of one shape and one style, a stroke layer one per run of paths in one style, and groups them, `Coverage.kt` unions their masks a tile at a time, and `blurPlan` in `RedactionEffects.kt` sets the blur's tiles | `DrawStepsTest`, `BlurPlanTest`, `EffectSourceTest` |
| How a stroke, an area or a layer looks while a finger moves it | `Document.drawStroke` in `domain/document/StrokeTool.kt` makes the stroke, locked to the ruler when it is on, and `Document.draw` in `PaintTarget.kt` puts it or an area where it goes. `renderChange` in `RedactionRenderer`, with `RenderedChange.kt`, renders what differs from the preview on screen. `editor/LivePatch.kt` asks for it and draws it, `EditorCanvas` clips it to the image, and `render/LiveSource.kt` holds the shrunk preview it reads | `RenderedChangeTest`, `LiveLookTest`, `LivePatchTest`, `ImageClipTest` |
| The brush size preview | `editor/BrushSizePreview.kt` places and draws the mark, `editor/BrushPreviewPaint.kt` picks its paint, and `brushPatch` in `render/PreviewRendering.kt` makes its blur or pixelate | `BrushEffectTest`, `BrushPatchTest`, `BrushSizePreviewTest` |
| Which strokes and new areas count as on the image | `showsOnImage` in `domain/geometry/ShapeOnImage.kt`, which `Document.draw` calls for the finger and the ViewModel alike | `ShapeOnImageTest`, `EditorPaintingTest`, `EditorSelectionTest`, `EditorRulerTest` |
| The current layer, which layer a brush stroke goes into, checking rows and New layer | `CurrentLayer`, `resolve`, `paintTarget` and `draw` in `domain/document/PaintTarget.kt`, which `EditorViewModel` and the canvas both call. `onLayerSelected`, `addDrawn` and `onNewLayerClicked` in `EditorViewModel`. `BrushOptionsRow` in `editor/EditorChrome.kt`, `LayerPanelRow`, `PendingLayerRow` and `LayersHeader` in `editor/LayersSheet.kt` | `PaintTargetTest`, `EditorPaintingTest`, `EditorLayersCropTest` |
| The eraser | `eraseTarget` and `erase` in `domain/document/PaintTarget.kt` say where an erase goes and `drawStroke` in `StrokeTool.kt` makes it. `onToolSelected` in `EditorViewModel` switches it, and `EditorToolbar` and `BrushOptionsRow` in `editor/EditorChrome.kt` show it. `domain/geometry/StrokeRemains.kt` finds what is left of a layer, `partsBy` in `Layer.kt` gives each run and width its erases, and `Coverage.kt` keeps what the effect samples apart from what it shows in | `EraseTest`, `StrokeRemainsTest`, `EditorEraserTest`, `EraseMaskTest`, `RenderedChangeTest`, `LiveLookTest` |
| The shape of a stroke | `domain/geometry/SquareSweep.kt` for flat caps, their stamp angle and their jitter fill, and `render/StrokeGeometry.kt` in `shared/androidMain`, which the mask and the brush size preview both draw | `SquareSweepTest`, `StrokeShapeTest`, and hit testing, `strokeBox` and `bounds` when the covered area changes |
| A way in from another app or the launcher | `shell/OutsideRequest.kt` reads the intent, `MainActivity` holds the request, `CensorkaNavigation` clears the way to Start and `StartRoute` takes it. Launcher shortcuts are in `res/xml/shortcuts.xml` | `OutsideRequestTest`, and `StartViewModelTest` for what Start does with the image |
| A setting | `domain/settings/Settings.kt`, then `data/settings/SettingsFormat.kt` | `SettingsViewModel`, `SettingsScreen`, and a format version bump when a field is added or its meaning changes, with a fixture from v1.0.0 on. A new default value needs neither |
| A field in the draft | `data/draft/DraftFormat.kt` | A format version bump and the fixtures in `shared/src/commonTest/fixtures` rewritten for it |
| Text the user sees | `strings.xml` in all five languages | A `MessageKey` or `UnavailableReason` if shared code causes it, resolved in `ui/Messages.kt` |
| A colour, size or text style | Add the token to `theme-tokens.json`, then `theme.md` | The Kotlin value in `theme/`, which `ThemeTokensTest` compares |
| A new platform need | An interface in `commonMain`, with a fake for tests | The Android class in `androidMain/platform` and a graph input in `AppGraph.Factory` |
| A new screen | A ViewModel and `UiState` in `shared`, a key in `shell/Routes.kt` | Route, Screen, graph binding, screenshots |
| Wide windows | `ui/WindowLayout.kt` decides, screens take `WindowLayout` | `WideScreenshotTest` |

## What the build checks

- `ProjectRulesTest` reads the source and fails on raw sizes and colours in screens, a ViewModel outside a Route, Android or Compose imports in `commonMain`, event streams and hardcoded dispatchers
- `ThemeTokensTest` compares the Kotlin theme with `theme-tokens.json`
- `AccessibilityTest` checks labels and touch targets on the main screens
- `MetadataStripTest` parses exported files and fails on any metadata
- The draft fixture tests read the current format only. Before v1.0.0 neither the draft nor the settings keep older fixtures
- Lint, ktlint with compose-rules and the `INTERNET` check run in `./gradlew check`

Nothing checks how a screen looks. Record the screenshots and look at the ones that changed.

## The long editor files

`EditorViewModel.kt` and `EditorScreen.kt` are each over 1,000 lines, because the editor is one screen with many tools. The ViewModel has a section per tool over one shared state. When a change adds a lot to one tool, look first at moving that tool into a file of its own. Length alone is no reason to split.
