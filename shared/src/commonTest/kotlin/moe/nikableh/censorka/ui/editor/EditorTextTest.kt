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
import moe.nikableh.censorka.data.font.FakeFontLibrary
import moe.nikableh.censorka.data.font.fakeFontShelf
import moe.nikableh.censorka.data.image.FakeSourceImporter
import moe.nikableh.censorka.data.image.fakeImageAdder
import moe.nikableh.censorka.data.settings.FakeSettingsRepository
import moe.nikableh.censorka.domain.Availability
import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerKind
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TextFont
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.placedText
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.render.FakeTextPainter
import moe.nikableh.censorka.domain.settings.Settings
import moe.nikableh.censorka.domain.text.namedFont
import moe.nikableh.censorka.ui.message.MessageKey
import moe.nikableh.censorka.ui.message.UserMessage
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Text tool and typing on the image. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorTextTest {
    private val dispatcher = StandardTestDispatcher()
    private val drafts = FakeDraftRepository()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** Two strokes on a photo of 400 by 300, the lower one current and Text picked. */
    private val fileSystem = FakeFileSystem()
    private val library = FakeFontLibrary(fileSystem)
    private val importer = FakeSourceImporter(mutableMapOf(FakeSourceImporter.URI to namedFont("Mine").toByteString()))

    private suspend fun TestScope.editor(font: TextFont? = null): EditorViewModel {
        var document = Document(ImageSize(400, 300))
        for (y in listOf(100f, 200f)) {
            document = document.addLayer(LayerShape.Stroke.single(listOf(Point(50f, y), Point(350f, y)), 20f, EndCaps.Round)).first
        }
        if (font != null) {
            val look = TextLook(font = font)
            document =
                document.addLayer(document.placedText("Old", look, 20f, FakeTextPainter.measure("Old", look), Point(200f, 150f))).first
        }
        drafts.save(Draft(SourceInfo("image/png"), History.start(document), hasUnexportedChanges = false))
        val viewModel =
            EditorViewModel(
                drafts,
                Autosaver(drafts, backgroundScope),
                FakeSettingsRepository(Settings()),
                FakeExportCache(),
                fakeImageAdder(drafts),
                library.painter,
                fakeFontShelf(fileSystem, library, importer),
            )
        backgroundScope.launch { viewModel.uiState.collect {} }
        advanceUntilIdle()
        viewModel.onLayerSelected(LayerId(1))
        viewModel.onToolSelected(EditorTool.Text)
        advanceUntilIdle()
        return viewModel
    }

    private fun TestScope.ready(viewModel: EditorViewModel): EditorUiState.Ready {
        advanceUntilIdle()
        return assertIs<EditorUiState.Ready>(viewModel.uiState.value)
    }

    private fun EditorUiState.Ready.texts() = document.layers.mapNotNull { it.shape as? LayerShape.Text }

    private fun EditorUiState.Ready.steps() = history.rows.size

    private fun EditorViewModel.type(
        words: String,
        at: Point = MIDDLE,
    ) {
        onImageTapped(at, 1f)
        onWordsTyped(words)
    }

    @Test
    fun aTapStartsATextWhereItIsJustAboveTheCurrentLayerInOneStep() =
        runTest(dispatcher) {
            val viewModel = editor()
            val steps = ready(viewModel).steps()
            viewModel.onImageTapped(MIDDLE, 1f)
            val opened = ready(viewModel)
            assertNotNull(opened.typing)
            assertEquals(2, opened.document.layers.size, "No layer until it has a letter")
            assertEquals(Availability.Unavailable(UnavailableReason.TypingOpen), opened.history.undo)

            viewModel.onWordsTyped("H")
            viewModel.onWordsTyped("Hi")
            val typing = ready(viewModel)
            assertEquals(steps, typing.steps())
            assertEquals(listOf(LayerKind.Stroke, LayerKind.Text, LayerKind.Stroke), typing.document.layers.map { it.kind })
            assertNull(typing.selection.layer)

            viewModel.onTypingDone()
            val done = ready(viewModel)
            assertNull(done.typing)
            assertEquals(steps + 1, done.steps())
            assertEquals("Hi", done.texts().single().words)
            assertEquals(
                MIDDLE,
                done
                    .texts()
                    .single()
                    .frame.center,
            )
            assertEquals(EditorTool.Pointer, done.tool)
            assertEquals(done.document.layers[1].id, assertNotNull(done.selection.layer).id)
        }

    @Test
    fun aNewTextLeftEmptyLeavesNothing() =
        runTest(dispatcher) {
            val viewModel = editor()
            val steps = ready(viewModel).steps()
            viewModel.type("H")
            viewModel.onWordsTyped(" \n")
            viewModel.onTypingDone()
            val done = ready(viewModel)
            assertEquals(steps, done.steps())
            assertTrue(done.texts().isEmpty())
            assertEquals(EditorTool.Text, done.tool)
        }

    @Test
    fun aTapOutsideEndsTypingAndStartsNoOtherText() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hi")
            viewModel.onImageTapped(Point(30f, 30f), 1f)
            val done = ready(viewModel)
            assertNull(done.typing)
            assertEquals(1, done.texts().size)
        }

    @Test
    fun aTapOnATextOpensItsWords() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hello")
            viewModel.onTypingDone()
            viewModel.onToolSelected(EditorTool.Text)
            viewModel.onImageTapped(MIDDLE, 1f)
            assertEquals("Hello", ready(viewModel).typing?.text?.words)
            viewModel.onTypingDone()
            val steps = ready(viewModel).steps()

            // The pointer selected it, so one tap opens it
            viewModel.onImageTapped(MIDDLE, 1f)
            viewModel.onWordsTyped("Hello you")
            viewModel.onTypingDone()
            val done = ready(viewModel)
            assertEquals("Hello you", done.texts().single().words)
            assertEquals(steps + 1, done.steps())
        }

    @Test
    fun wordsLeftAsTheyWereAreNoStep() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hello")
            viewModel.onTypingDone()
            val steps = ready(viewModel).steps()
            viewModel.onImageTapped(MIDDLE, 1f)
            viewModel.onTypingDone()
            assertEquals(steps, ready(viewModel).steps())
        }

    @Test
    fun anOldTextEmptiedGoesAndUndoBringsItBack() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hello")
            viewModel.onTypingDone()
            viewModel.onImageTapped(MIDDLE, 1f)
            viewModel.onWordsTyped("")
            viewModel.onTypingDone()
            assertTrue(ready(viewModel).texts().isEmpty())
            viewModel.onUndoClicked()
            assertEquals("Hello", ready(viewModel).texts().single().words)
        }

    @Test
    fun aLockedTextSaysSo() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hello")
            viewModel.onTypingDone()
            viewModel.onLayerLockedToggled(assertNotNull(ready(viewModel).selection.layer).id)
            viewModel.onToolSelected(EditorTool.Text)
            viewModel.onImageTapped(MIDDLE, 1f)
            val refused = ready(viewModel)
            assertNull(refused.typing)
            assertEquals(MessageKey.TextLocked, refused.userMessage?.key)
        }

    @Test
    fun exportKeepsTheLastLetterAndUndoWaits() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hi")
            viewModel.onExportClicked()
            val exporting = ready(viewModel)
            assertTrue(exporting.openExport)
            assertEquals("Hi", exporting.texts().single().words)
            viewModel.onImageTapped(MIDDLE, 1f)
            viewModel.onWordsTyped("High")
            viewModel.onUndoClicked()
            assertEquals("High", ready(viewModel).typing?.text?.words)
        }

    @Test
    fun anotherToolKeepsTheWordsAndIsPicked() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hi")
            viewModel.onToolSelected(EditorTool.Brush)
            val brush = ready(viewModel)
            assertEquals(EditorTool.Brush, brush.tool)
            assertEquals(1, brush.texts().size)
            assertEquals(Availability.Unavailable(UnavailableReason.LayerIsAText), brush.draw)
            assertFalse(brush.erasing)
        }

    @Test
    fun settingsWhileTypingBelongToTheSameStep() =
        runTest(dispatcher) {
            val viewModel = editor()
            val steps = ready(viewModel).steps()
            viewModel.onImageTapped(MIDDLE, 1f)
            viewModel.onTextSettingsClicked()
            val sheet = assertNotNull(ready(viewModel).textSheet)
            viewModel.onTextLookChanged(sheet.text.look.copy(weight = 900))
            viewModel.onTextTabSelected(TextTab.Outline)
            viewModel.onStyleColourSelected(0x112233)
            viewModel.onSheetDismissed()
            val typing = ready(viewModel)
            assertNull(typing.sheet)
            assertNotNull(typing.typing)
            viewModel.onWordsTyped("Hi")
            viewModel.onTypingDone()
            val done = ready(viewModel)
            assertEquals(steps + 1, done.steps())
            val look = done.texts().single().look
            assertEquals(900, look.weight)
            assertEquals(0x112233, look.outline.rgb)
        }

    @Test
    fun aVisitToTheSheetIsOneStepAndTheNextTextStartsWithItsLook() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hi")
            viewModel.onTypingDone()
            val before = ready(viewModel)
            viewModel.onTextSettingsClicked()
            viewModel.onTextSizeChanged(10f)
            viewModel.onTextTabSelected(TextTab.Colour)
            viewModel.onEyedropperClicked()
            viewModel.onColourPicked(0xFF0000)
            val open = ready(viewModel)
            assertEquals(before.steps(), open.steps())
            assertEquals(listOf(0xFF0000), open.recentColours)
            assertEquals(30f, open.texts().single().size)
            assertEquals(
                MIDDLE,
                open
                    .texts()
                    .single()
                    .frame.center,
            )
            viewModel.onSheetDismissed()
            assertEquals(before.steps() + 1, ready(viewModel).steps())

            viewModel.onToolSelected(EditorTool.Text)
            viewModel.type("New", at = Point(200f, 250f))
            viewModel.onTypingDone()
            val next = ready(viewModel).texts().single { it.words == "New" }
            assertEquals(30f, next.size)
            assertEquals(0xFF0000, next.look.rgb)
        }

    @Test
    fun anotherLayerClosesTheSheet() =
        runTest(dispatcher) {
            val viewModel = editor()
            viewModel.type("Hi")
            viewModel.onTypingDone()
            viewModel.onTextSettingsClicked()
            viewModel.onImageTapped(Point(100f, 100f), 1f)
            assertNull(ready(viewModel).sheet)
        }

    private companion object {
        val MIDDLE = Point(200f, 150f)
    }

    private suspend fun TestScope.fontList(): EditorViewModel {
        val viewModel = editor()
        viewModel.onImageTapped(MIDDLE, 1f)
        viewModel.onWordsTyped("Hi")
        viewModel.onTypingDone()
        viewModel.onTextSettingsClicked()
        viewModel.onFontsClicked()
        return viewModel
    }

    private fun EditorUiState.Ready.fonts() = assertNotNull(assertNotNull(textSheet).fonts)

    @Test
    fun theListOfFontsOpensOnTheTextsOwnAndPutsThoseWithItsLettersFirst() =
        runTest(dispatcher) {
            val viewModel = fontList()
            assertEquals(FontSource.BuiltIn, ready(viewModel).fonts().source)
            assertEquals(listOf(TextFont.Phone("Latin"), TextFont.Phone("Symbols")), ready(viewModel).fonts().phone?.map { it.font })
            viewModel.onFontSelected(TextFont.Phone("Latin"))
            viewModel.onFontsClosed()
            assertNull(ready(viewModel).textSheet?.fonts)
            viewModel.onFontsClicked()
            assertEquals(FontSource.Phone, ready(viewModel).fonts().source)
            viewModel.onSheetDismissed()
            viewModel.onTextSettingsClicked()
            assertNull(ready(viewModel).textSheet?.fonts, "The sheet opens on its tabs")
        }

    @Test
    fun condensedBlackIsRobotoFlexAndItsSettingsGoWithIt() =
        runTest(dispatcher) {
            val viewModel = fontList()

            fun look() = assertNotNull(ready(viewModel).textSheet).text.look
            viewModel.onCondensedBlackSelected()
            assertTrue(look().isCondensedBlack)
            assertEquals(TextFont.StandIn, look().font)
            viewModel.onFontSelected(TextFont.StandIn)
            assertEquals(TextLook.REGULAR_WEIGHT to TextLook.NORMAL_WIDTH, look().weight to look().width)
            viewModel.onTextLookChanged(look().copy(weight = 700, width = 60))
            viewModel.onFontSelected(TextFont.Phone("Latin"))
            assertEquals(700 to TextLook.NORMAL_WIDTH, look().weight to look().width, "A font of one width has no other")
        }

    @Test
    fun anAddedFontIsTakenAtOnceAndAsksBeforeItGoes() =
        runTest(dispatcher) {
            val viewModel = fontList()
            val mine = TextFont.Added("Mine")
            viewModel.onFontSourceSelected(FontSource.Added)
            viewModel.onAddFontClicked()
            assertTrue(ready(viewModel).fonts().fileRequest)
            viewModel.onFontFileRequestHandled()
            viewModel.onFontFileChosen(FakeSourceImporter.URI)
            assertEquals(listOf<TextFont>(mine), ready(viewModel).fonts().added?.map { it.font })
            assertFalse(ready(viewModel).fonts().adding)
            assertEquals(
                mine,
                ready(viewModel)
                    .textSheet
                    ?.text
                    ?.look
                    ?.font,
            )
            assertEquals(1, ready(viewModel).fontsRevision)

            viewModel.onRemoveFontClicked(mine)
            assertEquals(EditorDialog.RemoveFont(mine), ready(viewModel).dialog)
            assertFalse(assertNotNull(ready(viewModel).textSheet).fontGone)
            viewModel.onDialogConfirmed()
            assertEquals(emptyList(), ready(viewModel).fonts().added)
            assertTrue(assertNotNull(ready(viewModel).textSheet).fontGone)
            assertEquals(
                mine,
                ready(viewModel)
                    .textSheet
                    ?.text
                    ?.look
                    ?.font,
                "It comes back with its file",
            )
        }

    @Test
    fun aFileThatIsNoFontIsRefusedWithAReason() =
        runTest(dispatcher) {
            importer.images["content://text"] = "Not a font at all".encodeUtf8()
            val viewModel = fontList()
            viewModel.onFontFileChosen("content://text")
            assertEquals(MessageKey.NotAFont, ready(viewModel).userMessage?.key)
            assertEquals(
                TextFont.StandIn,
                ready(viewModel)
                    .textSheet
                    ?.text
                    ?.look
                    ?.font,
            )
            viewModel.onFontFileChosen(FakeSourceImporter.URI)
            assertNull(ready(viewModel).userMessage, "The next file is fine")
        }

    @Test
    fun openingAnImageSaysOnceWhichFontIsGone() =
        runTest(dispatcher) {
            val viewModel = editor(TextFont.Added("Mine"))
            assertEquals(UserMessage(MessageKey.FontGone, listOf("Mine")), ready(viewModel).userMessage)
            viewModel.onUserMessageShown()
            assertNull(ready(viewModel).userMessage)
        }
}
