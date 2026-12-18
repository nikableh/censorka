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
import moe.nikableh.censorka.data.template.FakeTemplateRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.assertClose
import moe.nikableh.censorka.domain.geometry.rectangle
import moe.nikableh.censorka.domain.geometry.shownBounds
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.id.CountingIds
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.template.Template
import moe.nikableh.censorka.domain.template.TemplateLayer
import moe.nikableh.censorka.ui.message.MessageAction
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.MessageKind
import moe.nikableh.censorka.ui.message.UserMessage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class EditorTemplatesTest {
    private val dispatcher = StandardTestDispatcher()
    private val size = ImageSize(1080, 1440)
    private val bar = LayerShape.Stroke(listOf(Point(108f, 144f), Point(540f, 144f)), 36f, EndCaps.Flat)
    private val box = LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(108f, 720f, 540f, 1080f))))

    /** Two relative layers for 1080 by 1440 images: a bar and a box, as [bar] and [box] are in pixels. */
    private val shipping =
        Template(
            id = "ship",
            name = "Shipping label",
            imageSize = size,
            layers =
                listOf(
                    TemplateLayer(
                        LayerShape.Stroke(listOf(Point(0.1f, 0.1f), Point(0.5f, 0.1f)), 36f / 1080f, EndCaps.Flat),
                        RedactionStyle.Solid(),
                    ),
                    TemplateLayer(
                        LayerShape.Region(listOf(RegionPart(CombineOp.Add, rectangle(0.1f, 0.5f, 0.5f, 0.75f)))),
                        RedactionStyle.SmartFill,
                    ),
                ),
        )
    private val chat = Template("chat", "Chat screenshot", ImageSize(1080, 2400), shipping.layers)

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
        val templates: FakeTemplateRepository,
        val drafts: FakeDraftRepository,
    ) {
        fun ready(): EditorUiState.Ready = assertIs<EditorUiState.Ready>(viewModel.uiState.value)
    }

    private suspend fun TestScope.editor(
        templates: List<Template> = listOf(chat, shipping),
        document: Document = Document(size),
    ): Editor {
        val drafts = FakeDraftRepository()
        drafts.save(Draft(SourceInfo("image/png"), History.start(document), hasUnexportedChanges = false))
        val repository = FakeTemplateRepository(templates)
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                repository,
                FakeSettingsRepository(Settings()),
                CountingIds(),
                FakeExportCache(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel, repository, drafts)
    }

    /** A new ViewModel on the same draft and templates, as after the process was killed. */
    private suspend fun TestScope.restored(editor: Editor): Editor {
        val viewModel =
            EditorViewModel(
                editor.drafts,
                Autosaver(editor.drafts, backgroundScope),
                editor.templates,
                FakeSettingsRepository(Settings()),
                CountingIds(),
                FakeExportCache(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return Editor(viewModel, editor.templates, editor.drafts)
    }

    private fun threeLayers(): Document {
        var document = Document(size)
        document = document.addLayer(bar, RedactionStyle.Solid(0x112233)).first
        document = document.addLayer(box, RedactionStyle.Blur(0.5f)).first
        document = document.addLayer(bar, RedactionStyle.Solid()).first
        return document.updateLayer(LayerId(3)) { it.copy(hidden = true) }
    }

    @Test
    fun saveAsTemplateCountsVisibleLayersAndChecksTheName() =
        runTest(dispatcher) {
            val editor = editor(templates = emptyList(), document = threeLayers())
            editor.viewModel.onLayersClicked()
            editor.viewModel.onSaveTemplateClicked()
            advanceUntilIdle()

            val dialog = assertIs<EditorDialog.SaveTemplate>(editor.ready().dialog)
            assertEquals(size, dialog.imageSize)
            assertEquals(2, dialog.layerCount)
            assertEquals(Availability.Unavailable(UnavailableReason.TemplateNameEmpty), dialog.confirm)
            assertEquals(EditorSheet.Layers, editor.ready().sheet)

            editor.viewModel.onDialogTextChanged("   ")
            advanceUntilIdle()
            assertEquals(
                Availability.Unavailable(UnavailableReason.TemplateNameEmpty),
                editor
                    .ready()
                    .dialog
                    .let {
                        it as EditorDialog.SaveTemplate
                    }.confirm,
            )
            editor.viewModel.onDialogTextChanged("x".repeat(Template.MAX_NAME_LENGTH + 1))
            advanceUntilIdle()
            assertEquals(
                Availability.Unavailable(UnavailableReason.TemplateNameTooLong),
                (editor.ready().dialog as EditorDialog.SaveTemplate).confirm,
            )
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertTrue(
                editor.templates.state.value
                    .isEmpty(),
            )
        }

    @Test
    fun saveStoresVisibleLayersRelativeToTheImageSize() =
        runTest(dispatcher) {
            val editor = editor(templates = emptyList(), document = threeLayers())
            editor.viewModel.onSaveTemplateClicked()
            editor.viewModel.onDialogTextChanged("  Shipping label ")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()

            assertNull(editor.ready().dialog)
            val saved =
                editor.templates.state.value
                    .single()
            assertEquals("id1", saved.id)
            assertEquals("Shipping label", saved.name)
            assertEquals(size, saved.imageSize)
            assertEquals(listOf(RedactionStyle.Solid(0x112233), RedactionStyle.Blur(0.5f)), saved.layers.map { it.style })
            val stroke = saved.layers.first().shape as LayerShape.Stroke
            assertEquals(listOf(Point(0.1f, 0.1f), Point(0.5f, 0.1f)), stroke.points)
            assertEquals(36f / 1080f, stroke.width)
            // A template made from this image is not offered back to it
            assertNull(editor.ready().templates.offer)
            assertEquals(
                listOf("id1"),
                editor
                    .ready()
                    .templates.fitting
                    .map { it.id },
            )
            // Saving is not an edit
            assertTrue(
                editor
                    .ready()
                    .history.rows
                    .isEmpty(),
            )
        }

    @Test
    fun aTemplateSavedFromThisImageIsNotOfferedBackAfterARestore() =
        runTest(dispatcher) {
            val editor = editor(templates = emptyList(), document = threeLayers())
            editor.viewModel.onSaveTemplateClicked()
            editor.viewModel.onDialogTextChanged("Shipping label")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()

            val restored = restored(editor)
            assertNull(restored.ready().templates.offer)
            assertEquals(
                listOf("id1"),
                restored
                    .ready()
                    .templates.fitting
                    .map { it.id },
            )
            assertFalse(restored.ready().hasUnexportedChanges)
            assertTrue(
                restored
                    .ready()
                    .history.rows
                    .isEmpty(),
            )
        }

    @Test
    fun aFailedSaveLeavesTheOfferOpen() =
        runTest(dispatcher) {
            val editor = editor(document = threeLayers())
            editor.templates.failWrites = true
            editor.viewModel.onSaveTemplateClicked()
            editor.viewModel.onDialogTextChanged("Parcel")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()

            assertEquals(UserMessage(MessageKey.TemplateNotSaved, kind = MessageKind.Sticky), editor.ready().userMessage)
            assertEquals(TemplateOffer("ship", "Shipping label"), editor.ready().templates.offer)
            assertEquals(TemplateOffer("ship", "Shipping label"), restored(editor).ready().templates.offer)
        }

    @Test
    fun aDismissedOfferStaysDismissedAfterARestore() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onTemplateOfferDismissed()
            advanceUntilIdle()
            assertNull(editor.ready().templates.offer)
            assertFalse(editor.ready().hasUnexportedChanges)

            assertNull(restored(editor).ready().templates.offer)
        }

    @Test
    fun aFailedSaveShowsAStickyMessage() =
        runTest(dispatcher) {
            val editor = editor(templates = emptyList(), document = threeLayers())
            editor.templates.failWrites = true
            editor.viewModel.onSaveTemplateClicked()
            editor.viewModel.onDialogTextChanged("Receipt")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()

            assertEquals(UserMessage(MessageKey.TemplateNotSaved, kind = MessageKind.Sticky), editor.ready().userMessage)
            assertNull(editor.ready().dialog)
        }

    @Test
    fun saveIsRefusedWithNoVisibleLayer() =
        runTest(dispatcher) {
            val editor = editor(templates = emptyList())
            assertEquals(Availability.Unavailable(UnavailableReason.TemplateHasNoLayers), editor.ready().layersPanel.saveAsTemplate)
            editor.viewModel.onSaveTemplateClicked()
            advanceUntilIdle()
            assertNull(editor.ready().dialog)
        }

    @Test
    fun applyAddsEveryLayerForReviewAsOneStep() =
        runTest(dispatcher) {
            val editor = editor()
            assertEquals(TemplateOffer("ship", "Shipping label"), editor.ready().templates.offer)
            editor.viewModel.onTemplatesClicked()
            editor.viewModel.onTemplateApplyClicked("ship")
            advanceUntilIdle()

            val ready = editor.ready()
            assertNull(ready.sheet)
            val (stroke, region) = ready.document.layers.map { it.shape }
            assertIs<LayerShape.Region>(region)
            assertEquals(bar.points.size, (stroke as LayerShape.Stroke).points.size)
            bar.points.zip(stroke.points).forEach { (expected, actual) -> assertClose(expected, actual, 0.01f) }
            assertClose(bar.width, stroke.width, 0.01f)
            assertClose(
                assertNotNull(box.shownBounds(size, ImageTransform())),
                assertNotNull(region.shownBounds(size, ImageTransform())),
                0.01f,
            )
            assertTrue(ready.document.layers.all { it.inReview })
            assertEquals(listOf(HistoryLabel.ApplyTemplate("Shipping label", 2)), ready.history.rows.map { it.label })
            assertEquals(TemplateReview("Shipping label", 2), ready.templates.review)
            assertNull(ready.templates.offer)

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertTrue(
                editor
                    .ready()
                    .document.layers
                    .isEmpty(),
            )
            assertNull(editor.ready().templates.review)
        }

    @Test
    fun applyDropsTheLiveSelectionInTheSameStep() =
        runTest(dispatcher) {
            val editor = editor()
            val selection = listOf(RegionPart(CombineOp.Add, rectangle(10f, 10f, 60f, 40f)))
            editor.viewModel.onToolSelected(EditorTool.Select)
            editor.viewModel.onSelectionDrawn(selection.single().primitive)
            editor.viewModel.onTemplateApplyClicked("ship")
            advanceUntilIdle()
            assertEquals(emptyList(), editor.ready().selection.parts)
            assertEquals(
                HistoryLabel.ApplyTemplate("Shipping label", 2),
                editor
                    .ready()
                    .history.rows
                    .first()
                    .label,
            )

            editor.viewModel.onUndoClicked()
            advanceUntilIdle()
            assertTrue(
                editor
                    .ready()
                    .document.layers
                    .isEmpty(),
            )
            assertEquals(selection, editor.ready().selection.parts)
        }

    @Test
    fun aTemplateFromAnotherSizeIsNotApplied() =
        runTest(dispatcher) {
            val editor = editor()
            assertEquals(
                Availability.Unavailable(UnavailableReason.TemplateSizeMismatch),
                editor
                    .ready()
                    .templates.otherSizes
                    .single()
                    .apply,
            )
            editor.viewModel.onTemplateApplyClicked("chat")
            advanceUntilIdle()
            assertTrue(
                editor
                    .ready()
                    .document.layers
                    .isEmpty(),
            )
        }

    @Test
    fun doneClearsTheReviewAsOneStep() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onTemplateApplyClicked("ship")
            editor.viewModel.onTemplateReviewDoneClicked()
            advanceUntilIdle()

            val ready = editor.ready()
            assertTrue(ready.document.layers.none { it.inReview })
            assertNull(ready.templates.review)
            assertEquals(
                HistoryLabel.ReviewTemplateLayers(2),
                ready.history.rows
                    .first()
                    .label,
            )
        }

    @Test
    fun chipUndoTakesTheTemplateAwayEvenAfterLaterEdits() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onTemplateApplyClicked("ship")
            editor.viewModel.onStrokeDrawn(listOf(Point(10f, 10f), Point(50f, 10f)), viewScale = 1f)
            advanceUntilIdle()
            assertEquals(3, editor.ready().layerCount)

            editor.viewModel.onTemplateReviewUndoClicked()
            advanceUntilIdle()
            val ready = editor.ready()
            assertTrue(ready.document.layers.isEmpty())
            assertEquals(0, ready.history.current)
            // The stroke drawn after the apply stays reachable by redo
            assertEquals(Availability.Available, ready.history.redo)
        }

    @Test
    fun renameChecksTheNameAndWritesItTrimmed() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onTemplateRenameClicked("ship")
            advanceUntilIdle()
            assertEquals(EditorDialog.RenameTemplate("ship", "Shipping label", Availability.Available), editor.ready().dialog)

            editor.viewModel.onDialogTextChanged("")
            advanceUntilIdle()
            assertEquals(
                Availability.Unavailable(UnavailableReason.TemplateNameEmpty),
                (editor.ready().dialog as EditorDialog.RenameTemplate).confirm,
            )
            editor.viewModel.onDialogTextChanged(" Parcel ")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()

            assertNull(editor.ready().dialog)
            assertEquals(
                "Parcel",
                editor.templates.state.value
                    .first { it.id == "ship" }
                    .name,
            )
            assertEquals(TemplateOffer("ship", "Parcel"), editor.ready().templates.offer)
        }

    @Test
    fun aFailedRenameShowsAStickyMessage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.templates.failWrites = true
            editor.viewModel.onTemplateRenameClicked("ship")
            editor.viewModel.onDialogTextChanged("Parcel")
            editor.viewModel.onDialogConfirmed()
            advanceUntilIdle()
            assertEquals(UserMessage(MessageKey.TemplateNotRenamed, kind = MessageKind.Sticky), editor.ready().userMessage)
        }

    @Test
    fun deleteOffersUndoThatPutsTheTemplateBackInPlace() =
        runTest(dispatcher) {
            val editor = editor(templates = listOf(chat, shipping, shipping.copy(id = "third", name = "Third")))
            editor.viewModel.onTemplateDeleteClicked("ship")
            advanceUntilIdle()

            assertEquals(
                listOf("chat", "third"),
                editor.templates.state.value
                    .map { it.id },
            )
            assertEquals(
                UserMessage(MessageKey.TemplateDeleted, listOf("Shipping label"), action = MessageAction.Undo, subject = "ship"),
                editor.ready().userMessage,
            )
            editor.viewModel.onUserMessageActionClicked()
            editor.viewModel.onUserMessageShown()
            advanceUntilIdle()
            assertEquals(
                listOf("chat", "ship", "third"),
                editor.templates.state.value
                    .map { it.id },
            )
            assertNull(editor.ready().userMessage)
        }

    @Test
    fun deletesOfTwoTemplatesOfOneNameGiveDifferentMessages() =
        runTest(dispatcher) {
            val editor = editor(templates = listOf(shipping, shipping.copy(id = "twin")))
            editor.viewModel.onTemplateDeleteClicked("ship")
            advanceUntilIdle()
            val first = editor.ready().userMessage
            editor.viewModel.onTemplateDeleteClicked("twin")
            advanceUntilIdle()
            val second = editor.ready().userMessage
            assertNotNull(second)
            assertTrue(first != second)

            editor.viewModel.onUserMessageActionClicked()
            advanceUntilIdle()
            assertEquals(
                listOf("twin"),
                editor.templates.state.value
                    .map { it.id },
            )
        }

    @Test
    fun undoIsGoneOnceTheMessageIsGone() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onTemplateDeleteClicked("ship")
            advanceUntilIdle()
            editor.viewModel.onUserMessageShown()
            editor.viewModel.onUserMessageActionClicked()
            advanceUntilIdle()
            assertEquals(
                listOf("chat"),
                editor.templates.state.value
                    .map { it.id },
            )
        }

    @Test
    fun aFailedDeleteOrRestoreShowsAStickyMessage() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onTemplateDeleteClicked("ship")
            advanceUntilIdle()
            editor.templates.failWrites = true
            editor.viewModel.onUserMessageActionClicked()
            advanceUntilIdle()
            assertEquals(UserMessage(MessageKey.TemplateNotRestored, kind = MessageKind.Sticky), editor.ready().userMessage)

            editor.viewModel.onUserMessageShown()
            editor.viewModel.onTemplateDeleteClicked("chat")
            advanceUntilIdle()
            assertEquals(UserMessage(MessageKey.TemplateNotDeleted, kind = MessageKind.Sticky), editor.ready().userMessage)
            assertEquals(
                listOf("chat"),
                editor.templates.state.value
                    .map { it.id },
            )
        }

    @Test
    fun aRenameDialogGoesWhenItsTemplateIsDeleted() =
        runTest(dispatcher) {
            val editor = editor()
            editor.viewModel.onTemplateRenameClicked("chat")
            advanceUntilIdle()
            editor.templates.delete("chat")
            advanceUntilIdle()
            assertNull(editor.ready().dialog)
            assertFalse(
                editor
                    .ready()
                    .templates.otherSizes
                    .any { it.id == "chat" },
            )
        }
}
