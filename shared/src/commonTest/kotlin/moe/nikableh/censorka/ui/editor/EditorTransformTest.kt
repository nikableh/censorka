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
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StyleKind
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.TransformControl
import moe.nikableh.censorka.domain.geometry.assertClose
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.geometry.translated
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

/** The transform menu: its keys, its angle, Reset and the locks. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorTransformTest {
    private val dispatcher = StandardTestDispatcher()
    private val box = region(rectangle(200f, 120f, 260f, 160f))
    private val lasso = region(RegionPrimitive.Lasso(listOf(Point(20f, 20f), Point(90f, 30f), Point(110f, 90f), Point(30f, 100f))))
    private val boxId = LayerId(1)
    private val lassoId = LayerId(2)
    private val nothingToReset = Availability.Unavailable(UnavailableReason.NothingToReset)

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

        fun layer(id: LayerId): Layer = assertNotNull(ready().document.layer(id))

        fun selected(): LayerSelection = assertNotNull(ready().selection.layer)

        fun menu(): TransformMenu = assertNotNull(selected().transform)

        fun labels(): List<HistoryLabel> = ready().history.rows.map { it.label }
    }

    /** The menu open on [id]. */
    private suspend fun TestScope.editor(
        id: LayerId,
        transform: ImageTransform = ImageTransform(),
        change: (Document) -> Document = { it },
    ): Editor {
        var document = Document(ImageSize(1000, 800), transform)
        for (shape in listOf(box, lasso)) document = document.addLayer(shape).first
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), History.start(change(document)), hasUnexportedChanges = false))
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
        viewModel.onToolSelected(EditorTool.Pointer)
        viewModel.onLayerSelected(id)
        viewModel.onTransformClicked()
        advanceUntilIdle()
        return Editor(viewModel)
    }

    private suspend fun TestScope.on(
        editor: Editor,
        act: EditorViewModel.() -> Unit,
    ) {
        editor.viewModel.act()
        advanceUntilIdle()
    }

    private fun rectangle(editor: Editor) =
        assertIs<RegionPrimitive.Rectangle>((editor.layer(boxId).shape as LayerShape.Region).parts.single().primitive)

    @Test
    fun theButtonOpensAndClosesTheMenuOnItsLastTab() =
        runTest(dispatcher) {
            val editor = editor(boxId)
            assertEquals(TransformControl.X, editor.menu().tab)
            on(editor) { onTransformTabSelected(TransformControl.Angle) }
            on(editor) { onTransformClicked() }
            assertNull(editor.selected().transform)
            on(editor) { onTransformClicked() }
            assertEquals(TransformControl.Angle, editor.menu().tab)
        }

    @Test
    fun aKeyChangesItsOwnControlByOneStepOrTen() =
        runTest(dispatcher) {
            // A clockwise quarter turn shows the source's y axis growing to the left
            val editor = editor(boxId, ImageTransform(quarterTurns = 1))
            on(editor) { onTransformStepped(TransformControl.X, -1) }
            assertEquals(box.translated(Point(0f, 1f)), editor.layer(boxId).shape)
            on(editor) { onTransformStepped(TransformControl.Y, 10) }
            assertEquals(box.translated(Point(10f, 1f)), editor.layer(boxId).shape)
            on(editor) { onTransformStepped(TransformControl.Size, 1) }
            assertEquals(62f to 42f, rectangle(editor).let { it.width to it.height })
            on(editor) { onTransformStepped(TransformControl.Size, -10) }
            assertEquals(42f to 22f, rectangle(editor).let { it.width to it.height })
            on(editor) { onTransformStepped(TransformControl.Angle, 1) }
            assertClose(0.1f, rectangle(editor).rotationDegrees)
            on(editor) { onTransformStepped(TransformControl.Angle, -10) }
            assertClose(-0.9f, rectangle(editor).rotationDegrees)
            // Each press is its own step
            assertEquals(6, editor.labels().size)
        }

    @Test
    fun anAngleKeyLandsOnATenth() =
        runTest(dispatcher) {
            val editor = editor(boxId)
            on(editor) { onLayerTransformed(boxId, LayerTransform(degrees = 12.34f)) }
            on(editor) { onTransformStepped(TransformControl.Angle, 1) }
            assertClose(12.4f, editor.menu().degrees)
        }

    @Test
    fun aLayerWithNoAngleOfItsOwnCountsFromWhenTheMenuOpened() =
        runTest(dispatcher) {
            // The mirrored image turns the other way round in source pixels
            val editor = editor(lassoId, ImageTransform(flipHorizontal = true))
            on(editor) { onTransformStepped(TransformControl.Angle, 10) }
            on(editor) { onLayerTransformed(lassoId, LayerTransform(Point(4f, 0f), 1.5f, -20f)) }
            on(editor) { onTransformStepped(TransformControl.Size, 1) }
            assertClose(21f, editor.menu().degrees)
            on(editor) { onUndoClicked() }
            on(editor) { onUndoClicked() }
            assertClose(1f, editor.menu().degrees)
            on(editor) { onTransformClicked() }
            on(editor) { onTransformClicked() }
            assertEquals(0f, editor.menu().degrees)
        }

    /** A wide window shows Change style beside the open menu. */
    @Test
    fun resetKeepsAStylePickedBesideTheMenu() =
        runTest(dispatcher) {
            val editor = editor(boxId)
            on(editor) { onLayerStyleClicked() }
            on(editor) { onStyleKindSelected(StyleKind.SmartFill) }
            assertEquals(nothingToReset, editor.menu().reset)
            on(editor) { onTransformStepped(TransformControl.X, 1) }
            assertEquals(Availability.Available, editor.menu().reset)
            on(editor) { onTransformResetClicked() }
            assertEquals((box as LayerShape.Region).copy(style = RedactionStyle.SmartFill), editor.layer(boxId).shape)
            assertEquals(nothingToReset, editor.menu().reset)
        }

    @Test
    fun aChangeIsNamedAfterWhatItChanged() =
        runTest(dispatcher) {
            val editor = editor(boxId)
            on(editor) { onLayerTransformed(boxId, LayerTransform(delta = Point(3f, 0f))) }
            on(editor) { onLayerTransformed(boxId, LayerTransform(scale = 1.2f)) }
            on(editor) { onLayerTransformed(boxId, LayerTransform(degrees = 8f)) }
            on(editor) { onLayerTransformed(boxId, LayerTransform(Point(3f, 0f), 1.2f, 8f)) }
            on(editor) { onLayerTransformed(boxId, LayerTransform()) }
            val ref = editor.layer(boxId).ref
            assertEquals(
                listOf(
                    HistoryLabel.Transform(ref, 8f),
                    HistoryLabel.Rotate(ref, 8f),
                    HistoryLabel.Resize(ref),
                    HistoryLabel.Move(listOf(ref)),
                ),
                editor.labels(),
            )
        }

    @Test
    fun resetPutsBackWhatTheMenuOpenedOnAsOneStep() =
        runTest(dispatcher) {
            val editor = editor(lassoId)
            assertEquals(nothingToReset, editor.menu().reset)
            on(editor) { onTransformLockToggled(TransformControl.X) }
            on(editor) { onTransformStepped(TransformControl.X, 10) }
            on(editor) { onTransformStepped(TransformControl.Size, 3) }
            on(editor) { onTransformStepped(TransformControl.Angle, 10) }
            val changed = editor.layer(lassoId).shape
            assertEquals(Availability.Available, editor.menu().reset)

            on(editor) { onTransformResetClicked() }
            assertEquals(lasso, editor.layer(lassoId).shape)
            assertEquals(4, editor.labels().size)
            assertEquals(nothingToReset, editor.menu().reset)
            assertClose(0f, editor.menu().degrees)
            assertEquals(setOf(TransformControl.X), editor.selected().locks)
            on(editor) { onTransformResetClicked() }
            assertEquals(4, editor.labels().size)

            on(editor) { onUndoClicked() }
            assertEquals(changed, editor.layer(lassoId).shape)
            assertEquals(Availability.Available, editor.menu().reset)
        }

    @Test
    fun resetGoesBackNoFurtherThanTheStepAnUndoLeft() =
        runTest(dispatcher) {
            val editor = editor(boxId)
            on(editor) { onTransformClicked() }
            on(editor) { onTransformStepped(TransformControl.X, 1) }
            on(editor) { onTransformStepped(TransformControl.X, 1) }
            on(editor) { onTransformClicked() }
            // Undone past where the menu opened, there is nothing it changed
            on(editor) { onUndoClicked() }
            assertEquals(nothingToReset, editor.menu().reset)
            on(editor) { onTransformStepped(TransformControl.Y, 1) }
            assertEquals(Availability.Available, editor.menu().reset)
            on(editor) { onTransformResetClicked() }
            assertEquals(box.translated(Point(1f, 0f)), editor.layer(boxId).shape)
        }

    @Test
    fun locksHoldForEveryLayerAndStayWithTheMenuClosed() =
        runTest(dispatcher) {
            val editor = editor(boxId)
            assertEquals(emptySet(), editor.selected().locks)
            on(editor) { onTransformLockToggled(TransformControl.Angle) }
            on(editor) { onTransformLockToggled(TransformControl.Y) }
            on(editor) { onTransformClicked() }
            on(editor) { onLayerSelected(lassoId) }
            assertEquals(setOf(TransformControl.Angle, TransformControl.Y), editor.selected().locks)
            on(editor) { onTransformLockToggled(TransformControl.Y) }
            assertEquals(setOf(TransformControl.Angle), editor.selected().locks)
            // The keys still change what is locked
            on(editor) { onTransformStepped(TransformControl.Angle, 10) }
            assertEquals(1, editor.labels().size)
        }

    @Test
    fun aLockedLayerRefusesEveryKeyAndResetWithItsReason() =
        runTest(dispatcher) {
            val editor = editor(boxId) { it.updateLayer(boxId) { layer -> layer.copy(locked = true) } }
            val locked = Availability.Unavailable(UnavailableReason.LayerLocked)
            for (control in TransformControl.entries) {
                on(editor) { onTransformTabSelected(control) }
                assertEquals(listOf(locked, locked, locked), editor.menu().let { listOf(it.less, it.more, it.reset) })
                on(editor) { onTransformStepped(control, 1) }
            }
            on(editor) { onTransformResetClicked() }
            assertEquals(box, editor.layer(boxId).shape)
        }

    private fun region(primitive: RegionPrimitive) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive)))
}
