package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import moe.nikableh.censorka.R
import moe.nikableh.censorka.data.draft.Autosaver
import moe.nikableh.censorka.data.export.ExportCache
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.draft.Draft
import moe.nikableh.censorka.domain.draft.SourceInfo
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Rect
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.template.Template
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Sizes
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.EditorViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.geometry.Rect as ScreenRect

/** Templates and crop driven through the real ViewModel, as the route wires them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class EditorTemplateCropTest {
    @get:Rule
    val compose = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var viewModel: EditorViewModel
    private lateinit var templates: MemoryTemplateRepository
    private val rectChanges = mutableListOf<Rect>()
    private val view = CanvasViewState()

    @After
    fun tearDown() = scope.cancel()

    private fun show(
        history: History,
        saved: List<Template> = emptyList(),
    ) {
        val drafts = MemoryDraftRepository(Draft(SourceInfo("image/png"), history, hasUnexportedChanges = true))
        templates = MemoryTemplateRepository(saved)
        viewModel =
            EditorViewModel(drafts, Autosaver(drafts, scope), templates, MemorySettingsRepository(), { "new-template" }, NoExportCache)
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                val state by viewModel.uiState.collectAsState()
                val actions =
                    remember {
                        editorActions(viewModel, {}, {}).let { bound ->
                            bound.copy(
                                crop =
                                    bound.crop.copy(onRectChange = {
                                        rectChanges += it
                                        viewModel.onCropRectChanged(it)
                                    }),
                            )
                        }
                    }
                EditorScreen(state = state, images = null, comparing = false, viewState = view, actions = actions)
            }
        }
        compose.waitForIdle()
    }

    private val ready get() = viewModel.uiState.value as EditorUiState.Ready

    private fun string(id: Int) = context.getString(id)

    @Test
    fun savingATemplateFromTheLayersSheetStoresItsVisibleLayers() {
        show(EditorFixtures.fourLayers)
        viewModel.onLayersClicked()
        compose.onNodeWithText(string(R.string.layers_save_template)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Shipping label")
        compose.onNodeWithText(string(R.string.template_save)).performClick()
        compose.waitForIdle()

        val template = templates.state.value.single()
        assertEquals("Shipping label", template.name)
        assertEquals(EditorFixtures.imageSize, template.imageSize)
        assertEquals(4, template.layers.size)
        assertNull(ready.dialog)
    }

    @Test
    fun applyingATemplateAddsAllItsLayersInOneStep() {
        show(EditorFixtures.empty, saved = listOf(EditorFixtures.shippingLabel))
        val stepsBefore = ready.history.rows.size
        compose.onNodeWithText(string(R.string.template_apply)).performClick()
        compose.waitForIdle()

        assertEquals(4, ready.document.layers.size)
        assertTrue(ready.document.layers.all { it.inReview })
        assertEquals(stepsBefore + 1, ready.history.rows.size)
        assertEquals("Shipping label", ready.templates.review?.templateName)

        compose.onNodeWithText(string(R.string.editor_undo)).performClick()
        compose.waitForIdle()
        assertTrue(ready.document.layers.isEmpty())
    }

    @Test
    fun deletingATemplateOffersUndoInsideTheOpenSheet() {
        show(EditorFixtures.empty, saved = listOf(EditorFixtures.shippingLabel))
        compose.onNodeWithText("Shipping label").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(context.getString(R.string.layers_row_more, "Shipping label")).performClick()
        compose.onNodeWithText(string(R.string.layers_delete)).performClick()
        compose.waitForIdle()
        assertTrue(templates.state.value.isEmpty())
        assertMessageClearsTheSheet(string(R.string.templates_empty))

        compose.onNodeWithText(string(R.string.editor_undo)).performClick()
        compose.waitForIdle()
        assertEquals(listOf(EditorFixtures.shippingLabel), templates.state.value)
    }

    @Test
    fun theDeleteMessageClearsTheOneRowLeft() {
        val other = EditorFixtures.shippingLabel.copy(id = "other", name = "Bank letter")
        show(EditorFixtures.empty, saved = listOf(EditorFixtures.shippingLabel, other))
        compose.onNodeWithText("Shipping label").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(context.getString(R.string.layers_row_more, "Shipping label")).performClick()
        compose.onNodeWithText(string(R.string.layers_delete)).performClick()
        compose.waitForIdle()
        assertMessageClearsTheSheet(string(R.string.template_apply))
    }

    /** The snackbar sits below the sheet's title and below [last], its last line of content. */
    private fun assertMessageClearsTheSheet(last: String) {
        val message = compose.onNodeWithText(context.getString(R.string.message_template_deleted, "Shipping label"))
        val top = message.fetchSemanticsNode().boundsInRoot.top
        for (text in listOf(string(R.string.templates_title), last)) {
            assertTrue(
                compose
                    .onAllNodesWithText(text)
                    .onLast()
                    .fetchSemanticsNode()
                    .boundsInRoot.bottom < top,
            )
        }
    }

    @Test
    fun locateInARowMenuSelectsTheLayerAndZoomsTheViewOntoIt() {
        show(EditorFixtures.fourLayers)
        viewModel.onLayersClicked()
        compose.waitForIdle()
        val name = context.getString(R.string.layer_stroke, 1)
        compose.onNodeWithContentDescription(context.getString(R.string.layers_row_more, name)).performClick()
        compose.onNodeWithText(string(R.string.layer_locate)).performClick()
        compose.waitForIdle()

        assertNull(ready.sheet)
        val first = ready.document.layers.first()
        assertEquals(first.id, ready.selection.layer?.id)
        assertNull(ready.locateLayer)
        assertTrue("The view did not zoom in: ${view.zoom}", view.zoom > 1f)
        assertEquals(0, view.rotationShown)
    }

    @Test
    fun checkingALayerMovesNoRow() {
        show(EditorFixtures.fourLayers)
        viewModel.onLayersClicked()
        compose.waitForIdle()
        val rows = (1..3).map { compose.onNodeWithText(context.getString(R.string.layer_stroke, it)) }
        val before = rows.map { it.getBoundsInRoot() }
        // The middle of a row is its Hide button
        rows.last().performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        compose.waitForIdle()
        assertEquals(1, ready.layersPanel.checked.size)
        assertEquals(before, rows.map { it.getBoundsInRoot() })
    }

    @Test
    fun theLayersSheetOpensThePickerOnceTheOfferIsClosed() {
        show(EditorFixtures.empty, saved = listOf(EditorFixtures.shippingLabel))
        compose.onNodeWithContentDescription(string(R.string.action_dismiss)).performClick()
        compose.waitForIdle()
        assertNull(ready.templates.offer)

        openPickerFromLayers()
        assertEquals(EditorSheet.Templates, ready.sheet)
        compose.onNodeWithText(string(R.string.template_apply)).assertIsDisplayed()

        Espresso.pressBack()
        compose.waitForIdle()
        assertNull(ready.sheet)
    }

    @Test
    fun templatesFromOtherSizesCanBeRenamedAndDeletedFromTheLayersSheet() {
        val chat = EditorFixtures.shippingLabel.copy(id = "chat", name = "Chat", imageSize = ImageSize(1080, 2400))
        show(EditorFixtures.empty, saved = listOf(chat))
        assertNull(ready.templates.offer)

        openPickerFromLayers()
        compose.onNodeWithContentDescription(context.getString(R.string.layers_row_more, "Chat")).performClick()
        compose.onNodeWithText(string(R.string.layer_rename)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Messages")
        compose.onNodeWithText(string(R.string.rename_layer_confirm)).performClick()
        compose.waitForIdle()
        assertEquals(
            "Messages",
            templates.state.value
                .single()
                .name,
        )

        compose.onNodeWithContentDescription(context.getString(R.string.layers_row_more, "Messages")).performClick()
        compose.onNodeWithText(string(R.string.layers_delete)).performClick()
        compose.waitForIdle()
        assertTrue(templates.state.value.isEmpty())
    }

    @Test
    fun thePickerOpensWithNoLayersAndNoTemplates() {
        show(EditorFixtures.empty)
        openPickerFromLayers()
        compose.onNodeWithText(string(R.string.templates_empty)).assertIsDisplayed()
    }

    @Test
    fun theLayersHeaderPutsBothButtonsUnderTheTitleWhenTheyStack() {
        RuntimeEnvironment.setQualifiers("+ru")
        RuntimeEnvironment.setFontScale(1.25f)
        show(EditorFixtures.empty)
        viewModel.onLayersClicked()
        compose.waitForIdle()

        val title = compose.onNode(hasText(string(R.string.layers_title)) and isHeading()).getUnclippedBoundsInRoot()
        val templates = compose.onNodeWithText(string(R.string.templates_title)).getUnclippedBoundsInRoot()
        val save = compose.onNodeWithText(string(R.string.layers_save_template)).getUnclippedBoundsInRoot()
        assertTrue(templates.top >= title.bottom)
        assertTrue(save.top >= templates.bottom)
    }

    /** Through the Layers button of the top bar and the Templates button of the sheet. */
    private fun openPickerFromLayers() {
        compose.onNodeWithContentDescription(context.getString(R.string.editor_layers, ready.document.layers.size)).performClick()
        compose.waitForIdle()
        compose
            .onNodeWithText(string(R.string.templates_title))
            .assertTouchHeightIsEqualTo(Sizes.touchTarget)
            .performClick()
        compose.waitForIdle()
    }

    @Test
    fun aCropHandleDragReportsOnceOnLift() {
        show(EditorFixtures.empty)
        compose.onNodeWithContentDescription(string(R.string.editor_crop)).performClick()
        compose.waitForIdle()
        val corner = cropCanvasCorner()
        compose.onRoot().performTouchInput {
            down(0, corner)
            repeat(10) { moveBy(0, Offset(-15f, -15f)) }
        }
        compose.waitForIdle()
        assertTrue(rectChanges.isEmpty())
        compose.onRoot().performTouchInput { up(0) }
        compose.waitForIdle()

        assertEquals(1, rectChanges.size)
        val full = Rect(0f, 0f, EditorFixtures.imageSize.width.toFloat(), EditorFixtures.imageSize.height.toFloat())
        assertNotEquals(full, ready.crop?.rect)
        assertTrue(ready.document.transform.isIdentity)
    }

    @Test
    fun applyRecordsTheCropAndCancelDropsIt() {
        show(EditorFixtures.idleHistory)
        val stepsBefore = ready.history.rows.size
        compose.onNodeWithContentDescription(string(R.string.editor_crop)).performClick()
        compose.onNodeWithContentDescription(string(R.string.crop_turn_right)).performClick()
        compose.onNodeWithText(string(R.string.crop_apply)).performClick()
        compose.waitForIdle()
        assertNull(ready.crop)
        assertEquals(1, ready.document.transform.quarterTurns)
        assertEquals(stepsBefore + 1, ready.history.rows.size)
        assertTrue(
            ready.document.layers
                .single()
                .shape is LayerShape.Stroke,
        )

        compose.onNodeWithContentDescription(string(R.string.editor_crop)).performClick()
        compose.onNodeWithContentDescription(string(R.string.crop_flip_horizontal)).performClick()
        compose.onNodeWithContentDescription(string(R.string.crop_cancel)).performClick()
        compose.waitForIdle()
        assertNull(ready.crop)
        assertEquals(1, ready.document.transform.quarterTurns)
        assertEquals(false, ready.document.transform.flipHorizontal)
        assertEquals(stepsBefore + 1, ready.history.rows.size)
    }

    @Test
    fun theAngleKeepsItsDecimalAtWholeDegrees() {
        show(EditorFixtures.empty)
        compose.onNodeWithContentDescription(string(R.string.editor_crop)).performClick()
        listOf(0f to "0.0", 0.5f to "0.5", 1f to "1.0", -2f to "-2.0").forEach { (degrees, shown) ->
            viewModel.onCropStraightenChanged(degrees)
            compose.onNodeWithText(context.getString(R.string.crop_angle, shown)).assertExists()
        }
    }

    /** The bottom right corner of a fresh crop frame, which covers the whole image, in root pixels. */
    private fun cropCanvasCorner(): Offset {
        val density = context.resources.displayMetrics.density
        val bar = compose.onNodeWithContentDescription(string(R.string.crop_cancel)).fetchSemanticsNode().boundsInRoot
        val angle = compose.onNodeWithText(context.getString(R.string.crop_angle, "0.0")).fetchSemanticsNode().boundsInRoot
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .boundsInRoot.width
        val gap = 8 * density
        val inset = 16 * density
        val canvas = ScreenRect(0f, bar.bottom + gap, width, angle.top - gap)
        val area = ScreenRect(inset, canvas.top + inset, width - inset, canvas.bottom - inset)
        val fit = CropFit.of(area, EditorFixtures.imageSize)
        return fit.toScreen(Offset(EditorFixtures.imageSize.width.toFloat(), EditorFixtures.imageSize.height.toFloat())) - Offset(2f, 2f)
    }
}

private object NoExportCache : ExportCache {
    override suspend fun newFile(fileName: String): String? = null

    override suspend fun copy(
        from: String,
        to: String,
    ): Boolean = false

    override suspend fun delete(path: String) = Unit

    override suspend fun clear(): Boolean = true
}
