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
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.CropGrab
import moe.nikableh.censorka.domain.geometry.CropSide
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.PageGrab
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.geometry.assertClose
import moe.nikableh.censorka.domain.geometry.hitTest
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.render.FakeTextPainter
import moe.nikableh.censorka.domain.settings.Settings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EditorCropTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1080, 1440)
    private val bar = LayerShape.Stroke.single(listOf(Point(100f, 200f), Point(500f, 200f)), 24f, EndCaps.Round)
    private val box = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(300f, 600f, 700f, 900f))))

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
    ) {
        fun ready(): EditorUiState.Ready = assertIs<EditorUiState.Ready>(viewModel.uiState.value)

        fun crop(): CropState = assertNotNull(ready().crop)
    }

    private suspend fun TestScope.editor(transform: ImageTransform = ImageTransform()): Editor {
        var document = Document(size, transform)
        document = document.addLayer(bar).first
        document = document.addLayer(box.withStyle(RedactionStyle.Blur())).first
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), History.start(document), hasUnexportedChanges = false))
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                FakeSettingsRepository(Settings()),
                FakeExportCache(),
                fakeImageAdder(drafts),
                FakeTextPainter,
                fakeFontShelf(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel)
    }

    @Test
    fun openingCropClosesTheSheetAndHoldsHistory() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onToolSelected(EditorTool.Select)
            editor.viewModel.onLayerSelected(LayerId(1))
            editor.viewModel.onLayersClicked()
            editor.viewModel.onCropClicked()
            advanceUntilIdle()

            val ready = editor.ready()
            assertNull(ready.sheet)
            assertNull(ready.selection.layer)
            assertEquals(ImageTransform(), ready.crop?.transform)
            assertEquals(Rect(0f, 0f, 1080f, 1440f), ready.crop?.rect)
            assertEquals(Availability.Unavailable(UnavailableReason.CropOpen), ready.history.undo)
            assertEquals(Availability.Unavailable(UnavailableReason.CropOpen), ready.history.redo)

            editor.viewModel.onUndoClicked()
            editor.viewModel.onLayersClicked()
            advanceUntilIdle()
            assertEquals(2, editor.ready().layerCount)
            assertNull(editor.ready().sheet)
        }

    @Test
    fun applyRecordsOneCropStepAndKeepsTheLayers() =
        runTest(dispatcher) {
            val editor = editor()
            val layers = editor.ready().document.layers
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropTurnRightClicked()
            editor.viewModel.onCropFlipHorizontalClicked()
            editor.viewModel.onCropStraightenChanged(-2.5f)
            editor.viewModel.onCropAspectSelected(AspectPreset.FourThree)
            advanceUntilIdle()
            val shown = editor.crop().transform
            assertEquals(4f / 3f, editor.crop().aspectRatio)
            editor.viewModel.onCropApplyClicked()
            advanceUntilIdle()

            val ready = editor.ready()
            assertNull(ready.crop)
            assertEquals(shown, ready.document.transform)
            assertEquals(1, ready.document.transform.quarterTurns)
            assertTrue(ready.document.transform.flipVertical)
            assertEquals(-2.5f, ready.document.transform.straightenDegrees)
            assertEquals(AspectPreset.FourThree, ready.document.transform.aspect)
            assertEquals(layers, ready.document.layers)
            assertEquals(listOf(HistoryLabel.Crop), ready.history.rows.map { it.label })

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(ImageTransform(), editor.ready().document.transform)
        }

    @Test
    fun layersMoveWithTheImage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropDragged(CropGrab.TopLeft, Point(100f, 100f))
            editor.viewModel.onCropDragged(CropGrab.BottomRight, Point(-180f, -340f))
            editor.viewModel.onCropTurnRightClicked()
            editor.viewModel.onCropApplyClicked()
            advanceUntilIdle()

            val transform = editor.ready().document.transform
            // The bar's left end, 100 px right of the crop's left and 100 px below its top, ends up at the right
            assertClose(Point(900f, 0f), sourceToOutput(Point(100f, 200f), size, transform), 0.01f)
        }

    @Test
    fun cornersFlattenThePageAsOneCropStepWithTheLayersOverTheSamePlaces() =
        runTest(dispatcher) {
            val editor = editor(ImageTransform(quarterTurns = 1, straightenDegrees = 2f, aspect = AspectPreset.Square))
            val opened = editor.ready().document
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropCornersClicked()
            advanceUntilIdle()
            assertEquals(PageCorners.whole(size), editor.crop().placing)

            editor.viewModel.onCropCornersDragged(PageGrab.TopLeft, Point(80f, 100f))
            editor.viewModel.onCropCornersDragged(PageGrab.Bottom, Point(0f, -200f))
            // Apply is not on screen in the step, and must not record a half placed page
            editor.viewModel.onCropApplyClicked()
            advanceUntilIdle()
            assertNull(editor.crop().edit.corners)
            editor.viewModel.onCropCornersDoneClicked()
            advanceUntilIdle()

            val corners = PageCorners(Point(80f, 100f), Point(1080f, 0f), Point(1080f, 1240f), Point(0f, 1240f))
            val crop = editor.crop()
            assertNull(crop.placing)
            assertEquals(corners, crop.edit.corners)
            assertEquals(ImageTransform(quarterTurns = 1), crop.transform)
            editor.viewModel.onCropApplyClicked()
            advanceUntilIdle()

            val flat = editor.ready()
            assertEquals(corners, flat.document.corners)
            assertEquals(corners.flatSize(size), flat.document.imageSize)
            assertEquals(size, flat.document.photoSize)
            assertEquals(listOf(HistoryLabel.Crop), flat.history.rows.map { it.label })
            assertTrue(
                flat.history.rows
                    .single()
                    .flattened,
            )
            assertEquals(LayerId(1), hitTest(flat.document, corners.toFlat(size).map(Point(300f, 200f)), 0f))
            assertEquals(LayerId(2), hitTest(flat.document, corners.toFlat(size).map(Point(310f, 610f)), 0f))

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(opened, editor.ready().document)
        }

    @Test
    fun cornersThatWereOnlyLookedAtLeaveCropAsItWas() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropStraightenChanged(3f)
            advanceUntilIdle()
            val before = editor.crop()

            editor.viewModel.onCropCornersClicked()
            editor.viewModel.onCropCornersDoneClicked()
            advanceUntilIdle()
            assertEquals(before, editor.crop())

            // Close and system back leave the step first and crop second
            editor.viewModel.onCropCornersClicked()
            editor.viewModel.onCropCornersDragged(PageGrab.TopLeft, Point(80f, 100f))
            editor.viewModel.onCropCancelled()
            advanceUntilIdle()
            assertEquals(before, editor.crop())
            editor.viewModel.onCropCancelled()
            advanceUntilIdle()
            assertNull(editor.ready().crop)
        }

    @Test
    fun resetInTheStepIsTheWholePhotoAndResetInCropDropsThePage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropCornersClicked()
            editor.viewModel.onCropCornersDragged(PageGrab.TopLeft, Point(80f, 100f))
            editor.viewModel.onCropCornersDoneClicked()
            editor.viewModel.onCropCornersClicked()
            advanceUntilIdle()
            assertEquals(Point(80f, 100f), editor.crop().placing?.topLeft)

            editor.viewModel.onCropResetClicked()
            advanceUntilIdle()
            assertEquals(PageCorners.whole(size), editor.crop().placing)
            assertNotNull(editor.crop().edit.corners)
            editor.viewModel.onCropCornersDoneClicked()
            advanceUntilIdle()
            assertNull(editor.crop().edit.corners)

            editor.viewModel.onCropCornersClicked()
            editor.viewModel.onCropCornersDragged(PageGrab.TopLeft, Point(80f, 100f))
            editor.viewModel.onCropCornersDoneClicked()
            editor.viewModel.onCropResetClicked()
            advanceUntilIdle()
            assertEquals(CropState(CropEdit(size)), editor.crop())
        }

    @Test
    fun cancelAndAnUnchangedApplyRecordNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropTurnLeftClicked()
            editor.viewModel.onCropCancelled()
            advanceUntilIdle()
            assertNull(editor.ready().crop)
            assertTrue(
                editor
                    .ready()
                    .history.rows
                    .isEmpty(),
            )

            editor.viewModel.onCropClicked()
            editor.viewModel.onCropTurnLeftClicked()
            editor.viewModel.onCropTurnRightClicked()
            editor.viewModel.onCropApplyClicked()
            advanceUntilIdle()
            assertNull(editor.ready().crop)
            assertTrue(
                editor
                    .ready()
                    .history.rows
                    .isEmpty(),
            )
        }

    @Test
    fun closingWhileCroppingStillClosesTheImage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCloseClicked()
            advanceUntilIdle()
            assertTrue(editor.ready().closed)
        }

    @Test
    fun reopeningAStraightenedCropAndApplyingRecordsNothing() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropStraightenChanged(-2.5f)
            editor.viewModel.onCropApplyClicked()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropApplyClicked()
            advanceUntilIdle()
            assertEquals(
                1,
                editor
                    .ready()
                    .history.rows.size,
            )
        }

    @Test
    fun resetGoesBackToTheImageAsOpened() =
        runTest(dispatcher) {
            val editor = editor(ImageTransform(quarterTurns = 1, straightenDegrees = 4f, crop = Rect(200f, 200f, 800f, 700f)))
            editor.viewModel.onCropClicked()
            advanceUntilIdle()
            assertEquals(Rect(200f, 200f, 800f, 700f), editor.crop().rect)

            editor.viewModel.onCropResetClicked()
            editor.viewModel.onCropApplyClicked()
            advanceUntilIdle()
            assertTrue(
                editor
                    .ready()
                    .document.transform.isIdentity,
            )
            assertEquals(
                HistoryLabel.Crop,
                editor
                    .ready()
                    .history.rows
                    .single()
                    .label,
            )
        }

    @Test
    fun straightenKeepsTheCropInsideTheImage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropStraightenChanged(90f)
            advanceUntilIdle()
            assertEquals(45f, editor.crop().transform.straightenDegrees)
            val rect = editor.crop().rect
            assertTrue(rect.width < 1080f && rect.height < 1440f)
            assertEquals(rect, editor.crop().transform.crop)
        }

    @Test
    fun draggingAStraightenedCropKeepsTheOtherSidesAndApplies() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropTurnRightClicked()
            editor.viewModel.onCropStraightenChanged(10f)
            editor.viewModel.onCropDragged(CropGrab.Left, Point(200f, 0f))
            advanceUntilIdle()
            val start = editor.crop().rect

            editor.viewModel.onCropDragged(CropGrab.Right, Point(500f, 0f))
            advanceUntilIdle()
            val widened = editor.crop().rect
            assertEquals(Rect(start.left, start.top, widened.right, start.bottom), widened)

            editor.viewModel.onCropDragged(CropGrab.Move, Point(-500f, 0f))
            advanceUntilIdle()
            val moved = editor.crop().rect
            assertTrue(moved.left < widened.left)
            assertClose(widened.width, moved.width, 0.01f)
            assertClose(widened.height, moved.height, 0.01f)

            editor.viewModel.onCropApplyClicked()
            advanceUntilIdle()
            assertEquals(
                moved,
                editor
                    .ready()
                    .document.transform.crop,
            )
        }

    @Test
    fun strokesAndTapsWaitWhileCropping() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onToolSelected(EditorTool.Pointer)
            editor.viewModel.onCropClicked()
            editor.viewModel.onStrokeDrawn(listOf(Point(10f, 10f), Point(90f, 10f)), ruler = null)
            editor.viewModel.onImageTapped(Point(300f, 200f), viewScale = 1f)
            advanceUntilIdle()
            assertEquals(2, editor.ready().layerCount)
            assertNull(editor.ready().selection.layer)
        }

    private fun Editor.sizeDialog(): EditorDialog.CropSize = assertIs<EditorDialog.CropSize>(ready().dialog)

    @Test
    fun aTypedSizeBecomesTheCropOnSet() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropSizeClicked()
            advanceUntilIdle()
            assertEquals("1080" to "1440", editor.sizeDialog().run { width to height })
            assertNull(editor.sizeDialog().ratio)
            assertEquals(Availability.Available, editor.sizeDialog().confirm)

            editor.viewModel.onCropSizeTyped(CropSide.Width, "700")
            editor.viewModel.onCropSizeTyped(CropSide.Height, "300")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertNull(editor.ready().dialog)
            assertEquals(ImageSize(700, 300), editor.crop().edit.outputSize)
            assertEquals(ImageTransform(), editor.ready().document.transform, "Nothing is recorded until Apply")
        }

    @Test
    fun aTypedSizeIsAPartOfTheFlatPage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropCornersClicked()
            editor.viewModel.onCropSizeClicked()
            advanceUntilIdle()
            assertNull(editor.ready().dialog, "The corners give the size in their step")

            editor.viewModel.onCropCornersDragged(PageGrab.TopLeft, Point(80f, 100f))
            editor.viewModel.onCropCornersDoneClicked()
            editor.viewModel.onCropSizeClicked()
            advanceUntilIdle()
            val corners = assertNotNull(editor.crop().edit.corners)
            val page = corners.flatSize(size)
            assertEquals(1..page.width, editor.sizeDialog().ranges[CropSide.Width])
            assertEquals(1..page.height, editor.sizeDialog().ranges[CropSide.Height])

            editor.viewModel.onCropSizeTyped(CropSide.Width, "700")
            editor.viewModel.onCropSizeTyped(CropSide.Height, "300")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertEquals(ImageSize(700, 300), editor.crop().edit.outputSize)
            assertEquals(corners, editor.crop().edit.corners)
        }

    @Test
    fun aSizeThatDoesNotFitIsRefused() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropSizeClicked()
            for (text in listOf("1081", "0", "", "99999999999")) {
                editor.viewModel.onCropSizeTyped(CropSide.Width, text)
                editor.viewModel.onDialogConfirmed()
                advanceUntilIdle()
                val dialog = editor.sizeDialog()
                assertEquals(Availability.Unavailable(UnavailableReason.PixelsOutOfRange), dialog.confirm, text)
                assertEquals(setOf(CropSide.Width), dialog.refused, text)
                assertEquals(1..1080, dialog.ranges[CropSide.Width], text)
                assertEquals(1..1440, dialog.ranges[CropSide.Height], text)
            }
            assertEquals(ImageSize(1080, 1440), editor.crop().edit.outputSize)
        }

    @Test
    fun theOtherSideFollowsWhileTheRatioIsKept() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropAspectSelected(AspectPreset.FourThree)
            editor.viewModel.onCropAspectSelected(AspectPreset.FourThree)
            editor.viewModel.onCropSizeClicked()
            advanceUntilIdle()
            assertEquals(4f / 3f, editor.sizeDialog().ratio)
            assertEquals(1..810, editor.sizeDialog().ranges[CropSide.Height])

            editor.viewModel.onCropSizeTyped(CropSide.Height, "333")
            advanceUntilIdle()
            assertEquals("444", editor.sizeDialog().width)
            editor.viewModel.onCropSizeTyped(CropSide.Height, "900")
            advanceUntilIdle()
            assertEquals(setOf(CropSide.Height), editor.sizeDialog().refused)

            editor.viewModel.onCropRatioKept(false)
            editor.viewModel.onCropSizeTyped(CropSide.Width, "600")
            advanceUntilIdle()
            assertEquals("900", editor.sizeDialog().height)
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertEquals(ImageSize(600, 900), editor.crop().edit.outputSize)
            assertEquals(AspectPreset.Free, editor.crop().edit.aspect)
        }

    @Test
    fun keepRatioTurnedOnKeepsTheShapeTyped() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onCropClicked()
            editor.viewModel.onCropSizeClicked()
            editor.viewModel.onCropSizeTyped(CropSide.Width, "600")
            editor.viewModel.onCropSizeTyped(CropSide.Height, "300")
            editor.viewModel.onCropRatioKept(true)
            editor.viewModel.onCropSizeTyped(CropSide.Width, "500")
            advanceUntilIdle()
            assertEquals("250", editor.sizeDialog().height)

            editor.viewModel.onCropRatioKept(false)
            editor.viewModel.onCropSizeTyped(CropSide.Width, "")
            editor.viewModel.onCropSizeTyped(CropSide.Height, "720")
            editor.viewModel.onCropRatioKept(true)
            advanceUntilIdle()
            assertEquals("540", editor.sizeDialog().width, "An empty side takes the shape of the crop")
        }
}
