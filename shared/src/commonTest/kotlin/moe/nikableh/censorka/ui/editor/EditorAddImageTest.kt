package moe.nikableh.censorka.ui.editor

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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
import moe.nikableh.censorka.data.image.FakePhotoDecoder
import moe.nikableh.censorka.data.image.FakeSourceImporter
import moe.nikableh.censorka.data.image.fakeImageAdder
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.history.HistoryLabel
import moe.nikableh.censorka.domain.render.FakeTextPainter
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.ui.message.MessageKey
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** An image from the New layer menu, from the tap to the layer. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorAddImageTest {
    private val dispatcher = StandardTestDispatcher()
    private val drafts = FakeDraftRepository()
    private val importer = FakeSourceImporter()
    private val decoder = FakePhotoDecoder(ImageSize(600, 200))

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Two strokes on a photo of 400 by 300, the lower one current and the layers sheet open. */
    private suspend fun TestScope.editor(): EditorViewModel {
        var document = Document(ImageSize(400, 300))
        for (y in listOf(100f, 200f)) {
            val line = listOf(Point(50f, y), Point(350f, y))
            document = document.addLayer(LayerShape.Stroke.single(line, 20f, EndCaps.Round)).first
        }
        drafts.save(Draft(SourceInfo("image/png"), History.start(document), hasUnexportedChanges = false))
        val viewModel = open()
        advanceUntilIdle()
        viewModel.onLayerSelected(LayerId(1))
        viewModel.onToolSelected(EditorTool.Brush)
        viewModel.onLayersClicked()
        advanceUntilIdle()
        return viewModel
    }

    private fun TestScope.open(): EditorViewModel {
        val images = fakeImageAdder(drafts, importer, decoder)
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                FakeSettingsRepository(Settings()),
                FakeExportCache(),
                images,
                FakeTextPainter,
                fakeFontShelf(),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        return viewModel
    }

    private fun EditorViewModel.ready() = assertIs<EditorUiState.Ready>(uiState.value)

    @Test
    fun aPickedImageBecomesTheCurrentLayerJustAboveTheLastOneInOneStep() =
        runTest(dispatcher) {
            val viewModel = editor()
            val steps =
                viewModel
                    .ready()
                    .history.rows.size
            viewModel.onOpenImageClicked()
            advanceUntilIdle()
            assertEquals(ImageRequest.Pick, viewModel.ready().addImage.request)
            assertEquals(EditorSheet.Layers, viewModel.ready().sheet, "The sheet stays for a user who backs out of the picker")
            viewModel.onImageRequestHandled()
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()

            val ready = viewModel.ready()
            assertNull(ready.addImage.request)
            assertEquals(listOf(LayerKind.Stroke, LayerKind.Image, LayerKind.Stroke), ready.document.layers.map { it.kind })
            val layer = ready.document.layers[1]
            val frame = RegionPrimitive.Rectangle(Point(200f, 150f), 600f, 200f)
            assertEquals(LayerShape.Image(ImageId("image-1"), ImageSize(600, 200), frame), layer.shape)
            assertEquals(layer.id, ready.selection.layer?.id)
            assertEquals(EditorTool.Pointer, ready.tool)
            assertNull(ready.sheet)
            assertEquals(steps + 1, ready.history.rows.size)
            assertEquals(
                HistoryLabel.AddImage(layer.ref),
                ready.history.rows
                    .first()
                    .label,
            )
            assertEquals("/draft/images/image-1", ready.layersPanel.rows[1].imagePath)
            assertNull(ready.layersPanel.rows[0].imagePath)

            viewModel.onUndoClicked()
            advanceUntilIdle()
            assertEquals(
                2,
                viewModel
                    .ready()
                    .document.layers.size,
            )
            assertEquals(setOf(ImageId("image-1")), drafts.images.keys, "Redo still needs the file")
        }

    @Test
    fun anImageHasNoStyleToChange() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(
                LayerKind.Image,
                viewModel
                    .ready()
                    .selection.layer
                    ?.layer
                    ?.kind,
            )
            assertNull(
                viewModel
                    .ready()
                    .selection.layer
                    ?.restyle,
            )
            viewModel.onLayerStyleClicked()
            advanceUntilIdle()
            assertNull(viewModel.ready().sheet)
            assertNull(viewModel.ready().styleSheet)
        }

    @Test
    fun whileOneIsCopiedAnotherIsRefusedWithTheReason() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.onClipboardChanged(hasImage = true)
            val gate = CompletableDeferred<Unit>()
            drafts.imageGate = gate
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            val opening = Availability.Unavailable(UnavailableReason.ImageOpening)
            assertEquals(AddImageState(opening, opening), viewModel.ready().addImage)
            viewModel.onOpenImageClicked()
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertNull(viewModel.ready().addImage.request)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                3,
                viewModel
                    .ready()
                    .document.layers.size,
            )
            assertEquals(AddImageState(Availability.Available, Availability.Available), viewModel.ready().addImage)
        }

    @Test
    fun pasteFollowsTheClipboard() =
        runTest(dispatcher) {
            val viewModel = editor()
            assertEquals(Availability.Unavailable(UnavailableReason.ClipboardHasNoImage), viewModel.ready().addImage.paste)
            viewModel.onClipboardChanged(hasImage = true)
            advanceUntilIdle()
            assertEquals(Availability.Available, viewModel.ready().addImage.paste)
            viewModel.onPasteImageClicked()
            advanceUntilIdle()
            assertEquals(ImageRequest.Paste, viewModel.ready().addImage.request)
            assertNull(viewModel.ready().sheet, "The clipboard reads only with the editor's own window in front")
        }

    @Test
    fun anImageThatDoesNotOpenSaysSoAndAddsNothing() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.onImageChosen("content://gone")
            advanceUntilIdle()
            assertEquals(MessageKey.ImageNotOpened, viewModel.ready().userMessage?.key)
            decoder.size = null
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(MessageKey.ImageNotSupported, viewModel.ready().userMessage?.key)
            viewModel.onClipboardImageMissing()
            advanceUntilIdle()
            assertEquals(MessageKey.ImageNotOpened, viewModel.ready().userMessage?.key)
            assertEquals(
                2,
                viewModel
                    .ready()
                    .document.layers.size,
            )
            assertEquals(emptyMap(), drafts.images)
        }

    @Test
    fun anImageChosenBeforeTheDraftHasLoadedWaitsForIt() =
        runTest(dispatcher) {
            editor().viewModelScope.cancel()
            val viewModel = open()
            viewModel.onImageChosen(FakeSourceImporter.URI)
            assertIs<EditorUiState.Loading>(viewModel.uiState.value)
            advanceUntilIdle()
            assertEquals(
                3,
                viewModel
                    .ready()
                    .document.layers.size,
            )
        }

    @Test
    fun leavingTheEditorMeanwhileLeavesNoFile() =
        runTest(dispatcher) {
            val viewModel = editor()
            decoder.gate = CompletableDeferred()
            viewModel.onImageChosen(FakeSourceImporter.URI)
            advanceUntilIdle()
            assertEquals(1, drafts.images.size)
            viewModel.viewModelScope.cancel()
            advanceUntilIdle()
            assertEquals(emptyMap(), drafts.images)
        }
}
