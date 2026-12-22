package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.remember
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.theme.Layout
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.RulerState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The brush's options row names no layer. It offers New layer only beside the reason the current layer takes no brush
 * strokes. The eraser gives its reason alone. A ruler stroke makes a layer of its own, so with the ruler on nothing is refused.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
class BrushOptionsRowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val painted = EditorFixtures.paintedHistory.document
    private val shapes = EditorFixtures.fourLayers.document
    private var newLayers = 0
    private var erasing = false
    private var layout = WindowLayout.Phone

    @Test
    fun aStrokeLayerShowsItsOptions() {
        show(painted, EditorFixtures.paintedLayer)
        assertRow(reason = null, rulerOn = false)
    }

    @Test
    fun aNewEmptyLayerShowsItsOptions() {
        show(painted, current = null)
        assertRow(reason = null, rulerOn = false)
    }

    @Test
    fun aStrokeLayerShowsItsOptionsWithTheRuler() {
        show(painted, EditorFixtures.paintedLayer, rulerOn = true)
        assertRow(reason = null, rulerOn = true)
    }

    @Test
    fun aShapeLayerShowsWhyAndNewLayer() {
        show(shapes, shapes.layers.last().id)
        assertRow(R.string.reason_layer_is_not_a_stroke, rulerOn = false)
    }

    @Test
    fun aShapeLayerRefusesNothingWithTheRuler() {
        show(shapes, shapes.layers.last().id, rulerOn = true)
        assertRow(reason = null, rulerOn = true)
    }

    @Test
    fun aHiddenLayerShowsWhyAndNewLayer() {
        show(painted.withPainted { it.copy(hidden = true) }, EditorFixtures.paintedLayer)
        assertRow(R.string.reason_layer_hidden, rulerOn = false)
    }

    @Test
    fun aHiddenLayerRefusesNothingWithTheRuler() {
        show(painted.withPainted { it.copy(hidden = true) }, EditorFixtures.paintedLayer, rulerOn = true)
        assertRow(reason = null, rulerOn = true)
    }

    @Test
    fun aLockedLayerShowsWhyAndNewLayer() {
        show(painted.withPainted { it.copy(locked = true) }, EditorFixtures.paintedLayer)
        assertRow(R.string.reason_layer_locked, rulerOn = false)
    }

    @Test
    fun aLockedLayerRefusesNothingWithTheRuler() {
        show(painted.withPainted { it.copy(locked = true) }, EditorFixtures.paintedLayer, rulerOn = true)
        assertRow(reason = null, rulerOn = true)
    }

    @Test
    fun theEraserShowsWhyWithoutNewLayer() {
        show(shapes, shapes.layers.last().id, rulerOn = true, erasing = true)
        assertRow(R.string.reason_only_strokes_erase, rulerOn = true, newLayerShows = false)
    }

    @Test
    fun theEraserOnANewEmptyLayerShowsItsOptions() {
        show(painted, current = null, erasing = true)
        assertRow(reason = null, rulerOn = false)
    }

    @Test
    fun theEraserOnAStrokeLayerShowsItsOptions() {
        show(painted, EditorFixtures.paintedLayer, erasing = true)
        assertRow(reason = null, rulerOn = false)
    }

    @Test
    @Config(qualifiers = "+ru")
    fun inRussianEveryControlOfARefusalIsInReach() {
        show(shapes, shapes.layers.last().id)
        assertRow(R.string.reason_layer_is_not_a_stroke, rulerOn = false)
    }

    @Test
    @Config(qualifiers = "w786dp-h360dp-xhdpi")
    fun aWideWindowShowsWhyAndNewLayer() {
        layout = WindowLayout.Wide
        show(shapes, shapes.layers.last().id)
        assertRow(R.string.reason_layer_is_not_a_stroke, rulerOn = false)
    }

    @Test
    @Config(qualifiers = "ru-w786dp-h360dp-xhdpi")
    fun inRussianAWideWindowShowsWhyAndNewLayer() {
        layout = WindowLayout.Wide
        show(shapes, shapes.layers.last().id)
        assertRow(R.string.reason_layer_is_not_a_stroke, rulerOn = false)
    }

    @Test
    @Config(qualifiers = "w786dp-h360dp-xhdpi")
    fun theEraserInAWideWindowShowsWhyWithoutNewLayer() {
        layout = WindowLayout.Wide
        show(shapes, shapes.layers.last().id, rulerOn = true, erasing = true)
        assertRow(R.string.reason_only_strokes_erase, rulerOn = true, newLayerShows = false)
    }

    private fun Document.withPainted(change: (Layer) -> Layer): Document = updateLayer(EditorFixtures.paintedLayer, change)

    private fun show(
        document: Document,
        current: LayerId?,
        rulerOn: Boolean = false,
        erasing: Boolean = false,
    ) {
        this.erasing = erasing
        val state =
            EditorFixtures.ready(History.start(document), ruler = RulerState(isOn = rulerOn), erasing = erasing, currentLayer = current)
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = state,
                    images = remember { EditorFixtures.images(state.document) },
                    comparing = false,
                    viewState = remember { CanvasViewState() },
                    actions = EditorActions(brush = BrushOptionsActions(onNewLayerClick = { newLayers++ })),
                    layout = layout,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun assertRow(
        reason: Int?,
        rulerOn: Boolean,
        newLayerShows: Boolean = reason != null,
    ) {
        for (id in REASONS) {
            val note = compose.onNodeWithText(text(id))
            if (id == reason) note.assertIsDisplayed() else note.assertDoesNotExist()
        }
        // The layers panel of a wide window has a New layer button too, right of the row's
        val buttons = compose.onAllNodesWithText(text(R.string.editor_new_layer))
        val newLayer = if (layout == WindowLayout.Wide) buttons.filterToOne(leftOfThePanel()) else buttons.filterToOne(hasClickAction())
        if (!newLayerShows) {
            newLayer.assertDoesNotExist()
        } else {
            newLayer.assertIsDisplayed().performClick()
            assertEquals(1, newLayers)
        }
        // The layers panel of a wide window names the layers
        if (layout == WindowLayout.Phone) compose.onNodeWithText(context.getString(R.string.layer_stroke, 1)).assertDoesNotExist()
        // The size and the style are of no use to a brush that draws nothing, and the eraser has no style
        val style = compose.onNodeWithContentDescription(text(R.string.style_title), substring = true)
        if (reason == null && !erasing) style.assertIsDisplayed() else style.assertDoesNotExist()
        val eraser = compose.onNodeWithContentDescription(text(R.string.editor_eraser_options))
        if (reason == null && erasing) eraser.assertIsDisplayed() else eraser.assertDoesNotExist()
        val ruler = compose.onNodeWithContentDescription(text(R.string.ruler_actions))
        if (rulerOn) ruler.assertIsDisplayed() else ruler.assertDoesNotExist()
    }

    private fun leftOfThePanel() =
        SemanticsMatcher("left of the side panel") {
            it.boundsInRoot.right / compose.density.density < WIDE_WIDTH - Layout.sidePanelWidth.value
        }

    private fun text(id: Int): String = context.getString(id)

    private companion object {
        const val WIDE_WIDTH = 786f
        val REASONS =
            listOf(
                R.string.reason_layer_is_not_a_stroke,
                R.string.reason_layer_hidden,
                R.string.reason_layer_locked,
                R.string.reason_only_strokes_erase,
            )
    }
}
