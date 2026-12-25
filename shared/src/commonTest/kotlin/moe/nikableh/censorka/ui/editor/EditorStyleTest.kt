package moe.nikableh.censorka.ui.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.draft.FakeDraftRepository
import moe.nikableh.censorka.data.export.FakeExportCache
import moe.nikableh.censorka.data.font.fakeFontShelf
import moe.nikableh.censorka.data.image.fakeImageAdder
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.Strength
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.document.style
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.lines
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.render.FakeTextPainter
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.MessageKey
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EditorStyleTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1080, 1440)
    private val stroke = LayerShape.Stroke.single(listOf(Point(10f, 10f), Point(200f, 10f)), 24f, EndCaps.Round)
    private val region =
        LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(300f, 300f), 100f, 40f))))
    private val strokeId = LayerId(1)
    private val regionId = LayerId(2)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class Editor(
        val viewModel: EditorViewModel,
        val drafts: FakeDraftRepository,
        val settings: FakeSettingsRepository,
    ) {
        fun ready(): EditorUiState.Ready = assertIs<EditorUiState.Ready>(viewModel.uiState.value)
    }

    private fun history(lockedStroke: Boolean = false): History {
        var history = History.start(Document(size))
        val (withStroke, strokeLayer) = history.document.addLayer(stroke)
        history = history.record(HistoryLabel.AddStroke(strokeLayer.ref), withStroke)
        val (withRegion, regionLayer) = history.document.addLayer(region.withStyle(RedactionStyle.Blur(0.5f)))
        history = history.record(HistoryLabel.AddRegion(regionLayer.ref, region.firstShape), withRegion)
        if (lockedStroke) {
            history =
                history.record(
                    HistoryLabel.SetLocked(strokeLayer.ref, true),
                    history.document.updateLayer(strokeId) { it.copy(locked = true) },
                )
        }
        return history
    }

    private suspend fun TestScope.editor(
        settings: Settings = Settings(),
        history: History = history(),
        settingsRepository: FakeSettingsRepository = FakeSettingsRepository(settings),
    ): Editor {
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = false))
        drafts.saved.clear()
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                settingsRepository,
                FakeExportCache(),
                fakeImageAdder(drafts),
                FakeTextPainter,
                fakeFontShelf(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel, drafts, settingsRepository)
    }

    private val line = listOf(Point(20f, 400f), Point(300f, 410f))

    @Test
    fun aStrokeCommitsOneLayerAsOneStepWithTheBrushAndTheNewLayerStyle() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultStyle = RedactionStyle.Pixelate(0.2f)))
            editor.viewModel.onBrushSizeChanged(30f)
            editor.viewModel.onBrushCapsSelected(EndCaps.Flat)
            advanceUntilIdle()

            editor.viewModel.onStrokeDrawn(line, ruler = null)
            advanceUntilIdle()

            val ready = editor.ready()
            val layer = ready.document.layers.last()
            assertEquals(LayerShape.Stroke.single(line, 324f, EndCaps.Flat, style = RedactionStyle.Pixelate(0.2f)), layer.shape)
            assertEquals(3, ready.history.current)
            assertIs<HistoryLabel.AddStroke>(
                ready.history.rows
                    .first()
                    .label,
            )
            assertEquals(1, editor.drafts.saved.size)
            assertTrue(ready.hasUnexportedChanges)
        }

    @Test
    fun emptyOrBrokenStrokesCommitNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStrokeDrawn(emptyList(), ruler = null)
            editor.viewModel.onStrokeDrawn(listOf(Point(1f, 1f), Point(Float.NaN, 2f)), ruler = null)
            advanceUntilIdle()

            assertEquals(2, editor.ready().layerCount)
            assertTrue(editor.drafts.saved.isEmpty())
        }

    @Test
    fun aTapLeavesAOnePointStroke() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStrokeDrawn(listOf(Point(5f, 5f)), ruler = null)
            advanceUntilIdle()

            assertEquals(
                listOf(Point(5f, 5f)),
                (
                    editor
                        .ready()
                        .document.layers
                        .last()
                        .shape as LayerShape.Stroke
                ).lines.single(),
            )
        }

    @Test
    fun brushSizeStaysInsideItsLimits() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onBrushSizeChanged(0f)
            advanceUntilIdle()
            assertEquals(Brush.sizeScale.min, editor.ready().brush.sizePercent)
            editor.viewModel.onBrushSizeChanged(1e6f)
            advanceUntilIdle()
            assertEquals(Brush.sizeScale.max, editor.ready().brush.sizePercent)
            editor.viewModel.onBrushSizeChanged(Float.NaN)
            advanceUntilIdle()
            assertEquals(Brush.DEFAULT_SIZE, editor.ready().brush.sizePercent)
        }

    @Test
    fun theEditorStartsFromTheSettingsDefaults() =
        runTest(dispatcher) {
            val brush = Brush(sizePercent = 20f, caps = EndCaps.Flat)
            val editor =
                editor(settings = Settings(defaultStyle = RedactionStyle.SmartFill, defaultBrush = brush, recentColours = listOf(0x112233)))

            val ready = editor.ready()
            assertEquals(RedactionStyle.SmartFill, ready.newLayerStyle)
            assertEquals(brush, ready.brush)
            assertEquals(listOf(0x112233), ready.recentColours)
        }

    @Test
    fun theBrushGoesToSettingsWhenTheStyleSheetCloses() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onBrushSizeChanged(30f)
            advanceUntilIdle()
            assertEquals(Brush(), editor.settings.state.value.defaultBrush)

            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            assertEquals(Brush(sizePercent = 30f), editor.settings.state.value.defaultBrush)
        }

    @Test
    fun aBrushChangeOutsideItsSheetGoesToSettingsAtOnce() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onBrushCapsSelected(EndCaps.Flat)
            advanceUntilIdle()

            assertEquals(EndCaps.Flat, editor.settings.state.value.defaultBrush.caps)
        }

    @Test
    fun aFailedSettingsWriteSaysSo() =
        runTest(dispatcher) {
            val editor = editor()
            editor.settings.failWrites = true
            editor.viewModel.onBrushCapsSelected(EndCaps.Flat)
            advanceUntilIdle()

            assertEquals(MessageKey.SettingsNotSaved, editor.ready().userMessage?.key)
            assertEquals(EndCaps.Flat, editor.ready().brush.caps)
        }

    @Test
    fun dismissingTheStyleHintHidesItOnTheNextImage() =
        runTest(dispatcher) {
            val editor = editor()
            assertTrue(editor.ready().showStyleHint)

            editor.viewModel.onStyleHintDismissed()
            advanceUntilIdle()
            assertFalse(editor.ready().showStyleHint)
            assertTrue(editor.settings.state.value.styleHintDismissed)

            val nextImage = editor(settingsRepository = editor.settings)
            assertFalse(nextImage.ready().showStyleHint)
        }

    @Test
    fun aStyleHintThatFailsToSaveStillHidesInTheOpenEditor() =
        runTest(dispatcher) {
            val editor = editor()
            editor.settings.failWrites = true
            editor.viewModel.onStyleHintDismissed()
            advanceUntilIdle()
            assertFalse(editor.ready().showStyleHint)
            assertEquals(MessageKey.SettingsNotSaved, editor.ready().userMessage?.key)
            assertFalse(editor.settings.state.value.styleHintDismissed)
        }

    @Test
    fun theNewLayerStyleChangesWithoutHistoryAndGoesToSettingsOnClose() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            editor.viewModel.onStyleStrengthChanged(0.8f)
            advanceUntilIdle()

            val ready = editor.ready()
            assertEquals(RedactionStyle.Blur(0.8f), ready.newLayerStyle)
            assertEquals(
                StyleSheetState(RedactionStyle.Blur(0.8f), Brush(), StyleTarget.Brush),
                ready.styleSheet,
            )
            assertEquals(2, ready.history.current)
            assertTrue(editor.drafts.saved.isEmpty())
            assertEquals(RedactionStyle.Solid(), editor.settings.state.value.defaultStyle)

            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            assertEquals(RedactionStyle.Blur(0.8f), editor.settings.state.value.defaultStyle)
            assertNull(editor.ready().styleSheet)
        }

    @Test
    fun switchingKindsKeepsTheColourAndEachStrength() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultStyle = RedactionStyle.Solid(0x123456)))
            editor.viewModel.onStyleClicked()
            advanceUntilIdle()
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onStyleStrengthChanged(0.9f)
            editor.viewModel.onStyleKindSelected(StyleKind.Solid)
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Blur(Strength.DEFAULT), editor.ready().newLayerStyle)

            editor.viewModel.onStyleStrengthChanged(0.3f)
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Pixelate(0.9f), editor.ready().newLayerStyle)

            editor.viewModel.onStyleKindSelected(StyleKind.Solid)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(0x123456), editor.ready().newLayerStyle)
        }

    @Test
    fun theColourAndTheStrengthsOutliveAClosedSheet() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultStyle = RedactionStyle.Solid(0x123456)))
            editor.viewModel.onStyleClicked()
            advanceUntilIdle()
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onStyleStrengthChanged(0.9f)
            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()

            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Solid)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(0x123456), editor.ready().newLayerStyle)
            editor.viewModel.onSheetDismissed()

            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Pixelate(0.9f), editor.ready().newLayerStyle)
        }

    @Test
    fun theStyleSheetStartsFromWhatSettingsKept() =
        runTest(dispatcher) {
            val kept =
                Settings(defaultStyle = RedactionStyle.SmartFill, lastColour = 0xABCDEF, blurStrength = 0.2f, pixelateStrength = 0.8f)
            val editor = editor(settings = kept)
            editor.viewModel.onStyleClicked()
            val shown =
                listOf(StyleKind.Solid, StyleKind.Blur, StyleKind.Pixelate).map {
                    editor.viewModel.onStyleKindSelected(it)
                    advanceUntilIdle()
                    editor.ready().newLayerStyle
                }
            assertEquals(listOf(RedactionStyle.Solid(0xABCDEF), RedactionStyle.Blur(0.2f), RedactionStyle.Pixelate(0.8f)), shown)
        }

    @Test
    fun closingTheStyleSheetWritesTheStyleTheColourAndBothStrengths() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleColourSelected(0x445566)
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            editor.viewModel.onStyleStrengthChanged(0.3f)
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onStyleStrengthChanged(0.7f)
            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()

            val settings = editor.settings.state.value
            assertEquals(RedactionStyle.Pixelate(0.7f), settings.defaultStyle)
            assertEquals(0x445566, settings.lastColour)
            assertEquals(0.3f, settings.blurStrength)
            assertEquals(0.7f, settings.pixelateStrength)
        }

    @Test
    fun strengthOutsideTheSliderIsClampedAndIgnoredForSolid() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleStrengthChanged(0.5f)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(), editor.ready().newLayerStyle)

            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onStyleStrengthChanged(7f)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Pixelate(1f), editor.ready().newLayerStyle)
        }

    @Test
    fun theSheetFollowsTheToolsThatDrawAndClosesForTheOthers() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            advanceUntilIdle()
            assertEquals(StyleTarget.Brush, editor.ready().styleSheet?.target)

            editor.viewModel.onToolSelected(EditorTool.Brush)
            advanceUntilIdle()
            assertEquals(StyleTarget.Eraser, editor.ready().styleSheet?.target)

            editor.viewModel.onToolSelected(EditorTool.Select)
            advanceUntilIdle()
            assertEquals(StyleTarget.Shapes, editor.ready().styleSheet?.target)
            assertEquals(RedactionStyle.Solid(), editor.settings.state.value.defaultStyle)

            editor.viewModel.onToolSelected(EditorTool.Hand)
            advanceUntilIdle()
            assertNull(editor.ready().sheet)
            assertEquals(StyleKind.Blur, editor.settings.state.value.defaultStyle.kind)

            editor.viewModel.onStyleClicked()
            advanceUntilIdle()
            assertNull(editor.ready().sheet)
        }

    @Test
    fun aDrawnShapeClosesTheStyleSheet() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onToolSelected(EditorTool.Select)
            editor.viewModel.onStyleClicked()
            editor.viewModel.onRegionDrawn(RegionPrimitive.Rectangle(Point(400f, 400f), 100f, 50f))
            advanceUntilIdle()
            assertEquals(EditorTool.Pointer, editor.ready().tool)
            assertNull(editor.ready().sheet)
        }

    @Test
    fun styleChangesNeedAnOpenStyleSheet() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            editor.viewModel.onEyedropperClicked()
            editor.viewModel.onCustomColourClicked()
            advanceUntilIdle()

            val ready = editor.ready()
            assertEquals(RedactionStyle.Solid(), ready.newLayerStyle)
            assertNull(ready.pick)
            assertNull(ready.dialog)
        }

    @Test
    fun customColourConfirmAppliesTheColourAndAddsItToTheRecentOnes() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onCustomColourClicked()
            advanceUntilIdle()
            assertEquals(EditorDialog.CustomColour(0x000000, "000000", Availability.Available), editor.ready().dialog)

            editor.viewModel.onDialogTextChanged("1c2b3")
            advanceUntilIdle()
            val dialog = assertIs<EditorDialog.CustomColour>(editor.ready().dialog)
            assertEquals(Availability.Unavailable(UnavailableReason.ColourHexInvalid), dialog.confirm)
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertIs<EditorDialog.CustomColour>(editor.ready().dialog)

            editor.viewModel.onDialogTextChanged("1c2b3a")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            val ready = editor.ready()
            assertNull(ready.dialog)
            assertEquals(EditorSheet.Style, ready.sheet)
            assertEquals(RedactionStyle.Solid(0x1C2B3A), ready.newLayerStyle)
            assertEquals(listOf(0x1C2B3A), ready.recentColours)
            assertEquals(listOf(0x1C2B3A), editor.settings.state.value.recentColours)
        }

    @Test
    fun theCustomColourDialogStartsFromTheSheetsColour() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleColourSelected(0x6E6B62)
            editor.viewModel.onCustomColourClicked()
            advanceUntilIdle()

            assertEquals(0x6E6B62, assertIs<EditorDialog.CustomColour>(editor.ready().dialog).currentRgb)
            // A fixed swatch is no recent colour
            assertEquals(emptyList(), editor.ready().recentColours)
        }

    @Test
    fun theEyedropperAppliesThePickedColourAndReturnsToTheSheet() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onEyedropperClicked()
            advanceUntilIdle()
            assertEquals(StylePick.Colour, editor.ready().pick)
            assertEquals(EditorSheet.Style, editor.ready().sheet)

            editor.viewModel.onColourPicked(0xFFEDEBE3.toInt())
            advanceUntilIdle()
            val ready = editor.ready()
            assertNull(ready.pick)
            assertEquals(EditorSheet.Style, ready.sheet)
            assertEquals(RedactionStyle.Solid(0xEDEBE3), ready.newLayerStyle)
            assertEquals(listOf(0xEDEBE3), ready.recentColours)
            assertEquals(2, ready.history.current)
        }

    @Test
    fun cancellingTheEyedropperChangesNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onEyedropperClicked()
            editor.viewModel.onPickCancelled()
            editor.viewModel.onColourPicked(0x123456)
            advanceUntilIdle()

            val ready = editor.ready()
            assertNull(ready.pick)
            assertEquals(EditorSheet.Style, ready.sheet)
            assertEquals(RedactionStyle.Solid(), ready.newLayerStyle)
            assertEquals(emptyList(), ready.recentColours)
        }

    // The history's region is a Blur(0.5f)
    private val onRegion = region.bounds()!!.center

    @Test
    fun aTapOnABlurGivesTheNextMarkItsKindAndStrength() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultStyle = RedactionStyle.Pixelate(0.2f)))
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStrengthPickClicked()
            advanceUntilIdle()
            assertEquals(StylePick.Strength(), editor.ready().pick)
            assertEquals(EditorSheet.Style, editor.ready().sheet)
            val before = editor.ready()

            editor.viewModel.onStrengthTapped(onRegion, viewScale = 1f)
            advanceUntilIdle()
            val ready = editor.ready()
            assertNull(ready.pick)
            assertEquals(EditorSheet.Style, ready.sheet)
            assertEquals(RedactionStyle.Blur(0.5f), ready.newLayerStyle)
            assertEquals(before.document, ready.document)
            assertEquals(before.history, ready.history)
            assertEquals(before.current, ready.current)

            // Pixelate keeps the strength it had
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Pixelate(0.2f), editor.ready().newLayerStyle)
        }

    @Test
    fun aTapOnNoBlurSaysSoAndKeepsWaiting() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultStyle = RedactionStyle.Pixelate(0.2f)))
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStrengthPickClicked()
            editor.viewModel.onStrengthTapped(Point(1f, 1f), viewScale = 1f)
            advanceUntilIdle()
            assertEquals(StylePick.Strength(Availability.Unavailable(UnavailableReason.NoStrengthThere)), editor.ready().pick)
            assertEquals(RedactionStyle.Pixelate(0.2f), editor.ready().newLayerStyle)

            editor.viewModel.onPickCancelled()
            editor.viewModel.onStrengthTapped(onRegion, viewScale = 1f)
            advanceUntilIdle()
            assertNull(editor.ready().pick)
            assertEquals(EditorSheet.Style, editor.ready().sheet)
            assertEquals(RedactionStyle.Pixelate(0.2f), editor.ready().newLayerStyle)
        }

    @Test
    fun aStrengthIsPickedOnlyWhileABlurOrPixelateShows() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            advanceUntilIdle()
            assertEquals(Availability.Available, editor.ready().styleSheet?.strengthPick)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.NoStrengthOnImage), editor.ready().styleSheet?.strengthPick)
            editor.viewModel.onStrengthPickClicked()
            advanceUntilIdle()
            assertNull(editor.ready().pick)
        }

    @Test
    fun recentColoursKeepTheNewestTwo() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(recentColours = listOf(0x111111)))
            editor.viewModel.onStyleClicked()
            for (colour in listOf(0x222222, 0x333333, 0x222222)) {
                editor.viewModel.onEyedropperClicked()
                editor.viewModel.onColourPicked(colour)
            }
            advanceUntilIdle()

            assertEquals(listOf(0x222222, 0x333333), editor.ready().recentColours)
            assertEquals(listOf(0x222222, 0x333333), editor.settings.state.value.recentColours)
        }

    @Test
    fun closingKeepsTheNewLayerStyleFromAnOpenSheet() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleColourSelected(0xFFFFFF)
            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
            assertEquals(RedactionStyle.Solid(0xFFFFFF), editor.settings.state.value.defaultStyle)
        }

    // Change style on a shape

    private suspend fun TestScope.restyling(
        settings: Settings = Settings(),
        history: History = history(),
    ): Editor {
        val editor = editor(settings, history)
        editor.viewModel.onToolSelected(EditorTool.Pointer)
        editor.viewModel.onLayerSelected(regionId)
        editor.viewModel.onLayerStyleClicked()
        advanceUntilIdle()
        return editor
    }

    private fun Editor.regionStyle() = (ready().document.layer(regionId)?.shape as LayerShape.Region).style

    @Test
    fun changeStyleShowsAtOnceAndIsOneStepOnClose() =
        runTest(dispatcher) {
            val editor = restyling()
            assertEquals(EditorSheet.LayerStyle, editor.ready().sheet)
            assertEquals(StyleSheetState(RedactionStyle.Blur(0.5f), Brush(), StyleTarget.Shapes), editor.ready().styleSheet)

            editor.viewModel.onStyleStrengthChanged(0.7f)
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onStyleStrengthChanged(0.9f)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Pixelate(0.9f), editor.regionStyle())
            assertEquals(regionId, editor.ready().slidingLayer)
            assertEquals(2, editor.ready().history.current)
            assertTrue(editor.drafts.saved.isEmpty())

            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            val ready = editor.ready()
            assertNull(ready.styleSheet)
            assertNull(ready.slidingLayer)
            assertEquals(3, ready.history.current)
            assertIs<HistoryLabel.ChangeStyle>(
                ready.history.rows
                    .first()
                    .label,
            )
            assertEquals(RedactionStyle.Pixelate(0.9f), editor.regionStyle())
            assertTrue(ready.hasUnexportedChanges)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(RedactionStyle.Blur(0.5f), editor.regionStyle())
        }

    @Test
    fun aVisitThatEndsOnTheOldStyleIsNoStep() =
        runTest(dispatcher) {
            val editor = restyling()
            editor.viewModel.onStyleKindSelected(StyleKind.SmartFill)
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            assertEquals(2, editor.ready().history.current)
            assertFalse(editor.ready().hasUnexportedChanges)
        }

    @Test
    fun aShapesStyleNeverReachesTheNextStrokeOrSettings() =
        runTest(dispatcher) {
            val settings = Settings(defaultStyle = RedactionStyle.Pixelate(0.2f), lastColour = 0x123456, blurStrength = 0.3f)
            val editor = restyling(settings)
            editor.viewModel.onStyleStrengthChanged(0.8f)
            editor.viewModel.onStyleColourSelected(0xFF0000)
            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            assertEquals(RedactionStyle.Pixelate(0.2f), editor.ready().newLayerStyle)
            assertEquals(settings, editor.settings.state.value)

            editor.viewModel.onToolSelected(EditorTool.Brush)
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Solid)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(0x123456), editor.ready().newLayerStyle)
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Blur(0.3f), editor.ready().newLayerStyle)
        }

    @Test
    fun aPickedColourGoesToTheShapeAndTheRecentColours() =
        runTest(dispatcher) {
            val editor = restyling()
            editor.viewModel.onEyedropperClicked()
            editor.viewModel.onColourPicked(0x445566)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(0x445566), editor.regionStyle())
            assertEquals(RedactionStyle.Solid(), editor.ready().newLayerStyle)
            assertEquals(listOf(0x445566), editor.ready().recentColours)
        }

    @Test
    fun aPickedStrengthGoesToTheShapeAlone() =
        runTest(dispatcher) {
            val pixelated =
                history().let {
                    val document =
                        it.document.updateLayer(
                            strokeId,
                        ) { l -> l.copy(shape = l.shape.withStyle(RedactionStyle.Pixelate(0.9f))) }
                    it.record(HistoryLabel.Opened, document)
                }
            val settings = Settings(defaultStyle = RedactionStyle.Pixelate(0.2f))
            val editor = restyling(settings, pixelated)
            editor.viewModel.onStrengthPickClicked()
            editor.viewModel.onStrengthTapped(Point(100f, 10f), viewScale = 1f)
            advanceUntilIdle()
            assertNull(editor.ready().pick)
            assertEquals(EditorSheet.LayerStyle, editor.ready().sheet)
            assertEquals(RedactionStyle.Pixelate(0.9f), editor.regionStyle())

            editor.viewModel.onSheetDismissed()
            editor.viewModel.onToolSelected(EditorTool.Brush)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Pixelate(0.2f), editor.ready().newLayerStyle)
            assertEquals(settings, editor.settings.state.value)
        }

    @Test
    fun onlyAnUnlockedShapeCanChangeStyle() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked()
            advanceUntilIdle()
            assertNull(editor.ready().sheet, "No layer is selected")

            editor.viewModel.onToolSelected(EditorTool.Pointer)
            editor.viewModel.onLayerSelected(strokeId)
            editor.viewModel.onLayerStyleClicked()
            advanceUntilIdle()
            assertNull(editor.ready().sheet)
            assertNull(
                editor
                    .ready()
                    .selection.layer
                    ?.restyle,
            )

            editor.viewModel.onLayerSelected(regionId)
            advanceUntilIdle()
            assertEquals(
                Availability.Available,
                editor
                    .ready()
                    .selection.layer
                    ?.restyle,
            )

            editor.viewModel.onLayerLockedToggled(regionId)
            editor.viewModel.onLayerStyleClicked()
            advanceUntilIdle()
            assertNull(editor.ready().sheet)
            assertEquals(
                Availability.Unavailable(UnavailableReason.LayerLocked),
                editor
                    .ready()
                    .selection.layer
                    ?.restyle,
            )
        }

    /** A wide window's panel leaves the image and the toolbar in reach. */
    @Test
    fun leavingTheShapeClosesItsSheetAndRecordsIt() =
        runTest(dispatcher) {
            val leave =
                mapOf<String, (EditorViewModel) -> Unit>(
                    "tool" to { it.onToolSelected(EditorTool.Brush) },
                    "another layer" to { it.onImageTapped(Point(100f, 10f), 1f) },
                    "nothing" to { it.onImageTapped(Point(900f, 1300f), 1f) },
                    "lock" to { it.onLayerLockedToggled(regionId) },
                )
            for ((name, leaving) in leave) {
                val editor = restyling()
                editor.viewModel.onStyleKindSelected(StyleKind.SmartFill)
                leaving(editor.viewModel)
                advanceUntilIdle()
                assertNull(editor.ready().sheet, name)
                assertEquals(RedactionStyle.SmartFill, editor.regionStyle(), name)
                assertTrue(
                    editor
                        .ready()
                        .history.rows
                        .any { it.label is HistoryLabel.ChangeStyle },
                    name,
                )
            }
        }

    @Test
    fun undoingTheShapeAwayClosesItsSheet() =
        runTest(dispatcher) {
            val editor = restyling()
            editor.viewModel.onUndoClicked()
            editor.viewModel.onRedoClicked()
            advanceUntilIdle()
            assertNull(editor.ready().sheet)
            assertEquals(RedactionStyle.Blur(0.5f), editor.regionStyle())
        }

    @Test
    fun undoBesideTheOpenSheetTakesBackTheNewStyle() =
        runTest(dispatcher) {
            val editor = restyling()
            editor.viewModel.onStyleKindSelected(StyleKind.SmartFill)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertIs<HistoryLabel.ChangeStyle>(editor.ready().historyMove?.label)
            assertEquals(RedactionStyle.Blur(0.5f), editor.regionStyle())
            assertEquals(RedactionStyle.Blur(0.5f), editor.ready().styleSheet?.style)

            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            assertEquals(2, editor.ready().history.current)
        }

    @Test
    fun anEditBesideTheOpenSheetKeepsTheNewStyle() =
        runTest(dispatcher) {
            val editor = restyling()
            editor.viewModel.onStyleKindSelected(StyleKind.SmartFill)
            editor.viewModel.onTransformStepped(TransformControl.Size, 1)
            editor.viewModel.onStyleColourSelected(0xFFFFFF)
            editor.viewModel.onLayerTransformed(regionId, LayerTransform(degrees = 30f))
            advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(0xFFFFFF), editor.regionStyle())
            assertEquals(EditorSheet.LayerStyle, editor.ready().sheet)
            assertEquals(6, editor.ready().history.current)
        }

    @Test
    fun redoWaitsWhileTheOpenSheetHasAChangeToRecord() =
        runTest(dispatcher) {
            val hidden = history().let { it.record(HistoryLabel.Opened, it.document.updateLayer(strokeId) { l -> l.copy(hidden = true) }) }
            val editor = restyling(history = hidden.undo())
            assertEquals(Availability.Available, editor.ready().history.redo)

            editor.viewModel.onStyleKindSelected(StyleKind.SmartFill)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.NothingToRedo), editor.ready().history.redo)
        }

    @Test
    fun closingTheImageKeepsTheChangeOfAnOpenSheet() =
        runTest(dispatcher) {
            val editor = restyling()
            editor.viewModel.onStyleKindSelected(StyleKind.SmartFill)
            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            val saved =
                editor.drafts.saved
                    .last()
                    .history.document
            assertEquals(RedactionStyle.SmartFill, (saved.layer(regionId)?.shape as LayerShape.Region).style)
        }
}
