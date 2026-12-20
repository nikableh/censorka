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
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.lines
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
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
    ): Editor {
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = false))
        drafts.saved.clear()
        val settingsRepository = FakeSettingsRepository(settings)
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                settingsRepository,
                FakeExportCache(),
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

            editor.viewModel.onStrokeDrawn(line, viewScale = 3f)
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
    fun aStrokeHasTheSameWidthInTheImageAtAnyZoom() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultBrush = Brush(sizePercent = 6f)))
            for (scale in listOf(4f, 0.5f, Float.NaN)) {
                editor.viewModel.onStrokeDrawn(line, viewScale = scale)
                editor.viewModel.onNewLayerClicked()
                advanceUntilIdle()
            }

            val widths =
                editor
                    .ready()
                    .document.layers
                    .drop(2)
                    .map { (it.shape as LayerShape.Stroke).widest }
            // 6 percent of the image's shorter side, 1080 px
            assertEquals(listOf(64.8f, 64.8f, 64.8f), widths)
            assertEquals(3, editor.drafts.saved.size)
        }

    @Test
    fun emptyOrBrokenStrokesCommitNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStrokeDrawn(emptyList(), viewScale = 1f)
            editor.viewModel.onStrokeDrawn(listOf(Point(1f, 1f), Point(Float.NaN, 2f)), viewScale = 1f)
            advanceUntilIdle()

            assertEquals(2, editor.ready().layerCount)
            assertTrue(editor.drafts.saved.isEmpty())
        }

    @Test
    fun aTapLeavesAOnePointStroke() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStrokeDrawn(listOf(Point(5f, 5f)), viewScale = 1f)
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
                StyleSheetState(StyleTarget.NewLayers, RedactionStyle.Blur(0.8f), brush = BrushControls(Brush(), ready.document.imageSize)),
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
    fun aChangeStyleSheetsColourComesBackAfterARestart() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultStyle = RedactionStyle.Pixelate(0.4f), lastColour = 0x123456))
            // Layer 1 is solid black
            editor.viewModel.onLayerStyleClicked(strokeId)
            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            assertEquals(RedactionStyle.BLACK, editor.settings.state.value.lastColour)
            assertEquals(RedactionStyle.Pixelate(0.4f), editor.settings.state.value.defaultStyle)

            val restarted = editor(settings = editor.settings.state.value)
            restarted.viewModel.onStyleClicked()
            restarted.viewModel.onStyleKindSelected(StyleKind.Solid)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(RedactionStyle.BLACK), restarted.ready().newLayerStyle)
        }

    @Test
    fun aChangeStyleSheetSetsTheColourTheNextSheetKeeps() =
        runTest(dispatcher) {
            val editor = editor(settings = Settings(defaultStyle = RedactionStyle.Solid(0x123456)))
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            // Layer 1 is solid black
            editor.viewModel.onLayerStyleClicked(strokeId)
            editor.viewModel.onSheetDismissed()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onStyleKindSelected(StyleKind.Solid)
            advanceUntilIdle()
            assertEquals(RedactionStyle.Solid(), editor.ready().newLayerStyle)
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
    fun styleChangesNeedAnOpenStyleSheet() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            editor.viewModel.onEyedropperClicked()
            editor.viewModel.onCustomColourClicked()
            advanceUntilIdle()

            val ready = editor.ready()
            assertEquals(RedactionStyle.Solid(), ready.newLayerStyle)
            assertFalse(ready.pickingColour)
            assertNull(ready.dialog)
        }

    @Test
    fun aChangeStyleSheetIsOneUndoStepHoweverManyFieldsItChanged() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked(strokeId)
            advanceUntilIdle()
            assertEquals(EditorSheet.LayerStyle(strokeId), editor.ready().sheet)
            assertEquals(
                24f,
                editor
                    .ready()
                    .styleSheet
                    ?.strokeWidth
                    ?.width,
            )

            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onStyleStrengthChanged(0.6f)
            editor.viewModel.onLayerWidthChanged(48f)
            editor.viewModel.onStyleKindSelected(StyleKind.Solid)
            editor.viewModel.onStyleColourSelected(0xFFFFFF)
            advanceUntilIdle()

            val during = editor.ready()
            val layer = during.document.layer(strokeId)!!
            assertEquals(RedactionStyle.Solid(0xFFFFFF), layer.style)
            assertEquals(48f, (layer.shape as LayerShape.Stroke).widest)
            assertEquals(StyleTarget.Layer(strokeId, layer.ref), during.styleSheet?.target)
            assertEquals(2, during.history.current)
            assertTrue(editor.drafts.saved.isEmpty())
            // The new layer style is a different target and stays as it was
            assertEquals(RedactionStyle.Solid(), during.newLayerStyle)

            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()
            val after = editor.ready()
            assertEquals(3, after.history.current)
            assertEquals(
                HistoryLabel.ChangeStyle(layer.ref, StyleKind.Solid, StyleKind.Solid),
                after.history.rows
                    .first()
                    .label,
            )
            assertEquals(1, editor.drafts.saved.size)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            val undone = editor.ready().document.layer(strokeId)!!
            assertEquals(RedactionStyle.Solid(), undone.style)
            assertEquals(24f, (undone.shape as LayerShape.Stroke).widest)
        }

    @Test
    fun aChangeStyleSheetThatChangedNothingRecordsNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked(regionId)
            editor.viewModel.onStyleKindSelected(StyleKind.Blur)
            editor.viewModel.onSheetDismissed()
            advanceUntilIdle()

            assertEquals(2, editor.ready().history.current)
            assertTrue(editor.drafts.saved.isEmpty())
        }

    @Test
    fun aLayerCanBeAsWideAsTheImageIsLong() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked(strokeId)
            editor.viewModel.onLayerWidthChanged(1e6f)
            advanceUntilIdle()

            val size = editor.ready().document.imageSize
            val longSide = maxOf(size.width, size.height).toFloat()
            assertTrue(longSide > 400f)
            assertEquals(
                longSide,
                editor
                    .ready()
                    .styleSheet
                    ?.strokeWidth
                    ?.width,
            )
            assertEquals(
                longSide,
                editor
                    .ready()
                    .styleSheet
                    ?.strokeWidth
                    ?.scale
                    ?.max,
            )
        }

    @Test
    fun regionsHaveNoWidthRow() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked(regionId)
            editor.viewModel.onLayerWidthChanged(80f)
            advanceUntilIdle()

            assertNull(editor.ready().styleSheet?.strokeWidth)
            assertEquals(
                region.withStyle(RedactionStyle.Blur(0.5f)),
                editor
                    .ready()
                    .document
                    .layer(regionId)
                    ?.shape,
            )
        }

    @Test
    fun aStrokeDrawnWhileTheSheetHasChangesRecordsTheSheetFirst() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked(regionId)
            editor.viewModel.onStyleKindSelected(StyleKind.SmartFill)
            editor.viewModel.onStrokeDrawn(line, viewScale = 1f)
            advanceUntilIdle()

            val labels =
                editor
                    .ready()
                    .history.rows
                    .map { it.label }
            assertIs<HistoryLabel.AddStroke>(labels[0])
            assertIs<HistoryLabel.ChangeStyle>(labels[1])
            assertEquals(
                RedactionStyle.SmartFill,
                editor
                    .ready()
                    .document
                    .layer(regionId)
                    ?.style,
            )
        }

    @Test
    fun redoIsUnavailableOnceTheOpenSheetHasChangesItWillRecord() =
        runTest(dispatcher) {
            val editor = editor(history = history().undo())
            editor.viewModel.onLayerStyleClicked(strokeId)
            advanceUntilIdle()
            assertEquals(Availability.Available, editor.ready().history.redo, "An unchanged sheet records nothing")

            editor.viewModel.onStyleColourSelected(0xFFFFFF)
            advanceUntilIdle()
            assertEquals(Availability.Unavailable(UnavailableReason.NothingToRedo), editor.ready().history.redo)
        }

    @Test
    fun undoWithTheSheetOpenRecordsTheSheetAndUndoesIt() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked(regionId)
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onUndoClicked()
            advanceUntilIdle()

            assertEquals(
                RedactionStyle.Blur(0.5f),
                editor
                    .ready()
                    .document
                    .layer(regionId)
                    ?.style,
            )
            assertEquals(Availability.Available, editor.ready().history.redo)
        }

    @Test
    fun aLockedLayerRefusesChangeStyle() =
        runTest(dispatcher) {
            val editor = editor(history = history(lockedStroke = true))
            val row =
                editor
                    .ready()
                    .layersPanel.rows
                    .first { it.layer.id == strokeId }
            assertEquals(Availability.Unavailable(UnavailableReason.LayerLocked), row.changeStyle)

            editor.viewModel.onLayerStyleClicked(strokeId)
            advanceUntilIdle()
            assertNull(editor.ready().sheet)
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
    fun theCustomColourDialogStartsFromTheLayersColour() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked(strokeId)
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
            editor.viewModel.onLayerStyleClicked(regionId)
            editor.viewModel.onEyedropperClicked()
            advanceUntilIdle()
            assertTrue(editor.ready().pickingColour)
            assertEquals(EditorSheet.LayerStyle(regionId), editor.ready().sheet)

            editor.viewModel.onColourPicked(0xFFEDEBE3.toInt())
            advanceUntilIdle()
            val ready = editor.ready()
            assertFalse(ready.pickingColour)
            assertEquals(EditorSheet.LayerStyle(regionId), ready.sheet)
            assertEquals(RedactionStyle.Solid(0xEDEBE3), ready.document.layer(regionId)?.style)
            assertEquals(listOf(0xEDEBE3), ready.recentColours)
            // Still one session, recorded when the sheet closes
            assertEquals(2, ready.history.current)
        }

    @Test
    fun cancellingTheEyedropperChangesNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onStyleClicked()
            editor.viewModel.onEyedropperClicked()
            editor.viewModel.onColourPickCancelled()
            editor.viewModel.onColourPicked(0x123456)
            advanceUntilIdle()

            val ready = editor.ready()
            assertFalse(ready.pickingColour)
            assertEquals(EditorSheet.Style, ready.sheet)
            assertEquals(RedactionStyle.Solid(), ready.newLayerStyle)
            assertEquals(emptyList(), ready.recentColours)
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
    fun backKeepsAStyleChangeStillInItsSheet() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerStyleClicked(strokeId)
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
            assertEquals(
                3,
                editor.drafts
                    .load()!!
                    .history.current,
            )
            assertNull(editor.ready().sheet)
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

    @Test
    fun selectingAnotherLayerRecordsAndClosesTheOpenChangeStyleSheet() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onLayerSelected(strokeId)
            editor.viewModel.onLayerStyleClicked(strokeId)
            editor.viewModel.onStyleKindSelected(StyleKind.Pixelate)
            editor.viewModel.onLayerSelected(strokeId)
            advanceUntilIdle()
            assertEquals(EditorSheet.LayerStyle(strokeId), editor.ready().sheet)
            editor.viewModel.onLayerSelected(regionId)
            advanceUntilIdle()
            assertNull(editor.ready().sheet)
            assertEquals(3, editor.ready().history.current)
        }
}
