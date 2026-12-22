package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.RulerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The brush's bar over the image of a wide window. [BrushOptionsRowTest] has the notes in it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1280dp-h800dp-xhdpi")
class BrushBarTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var state by mutableStateOf<EditorUiState.Ready?>(null)
    private val sizes = mutableListOf<Float>()
    private var releases = 0
    private var sizeClicks = 0
    private var styleClicks = 0

    @Test
    fun onATabletTheBarIsAtMost480Wide() {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerState(isOn = true)))
        // 16 of the bar's own padding on each side
        assertRow(R.string.brush_size, pixels = 36, width = 480f - 32f)
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-xhdpi")
    fun onAPhoneOnItsSideTheBarFillsTheFreeSpace() {
        show(EditorFixtures.ready(EditorFixtures.empty, ruler = RulerState(isOn = true)))
        // 844 less the panel's 390 and the toolbar's 80, with 16 at each side of the bar and in it
        assertRow(R.string.brush_size, pixels = 36, width = 844f - 390f - 80f - 64f)
    }

    @Test
    fun theEraserHasItsOwnSize() {
        show(EditorFixtures.ready(EditorFixtures.paintedHistory, currentLayer = EditorFixtures.paintedLayer))
        number(R.string.brush_size, 36).assertIsDisplayed()
        compose.runOnIdle {
            state =
                EditorFixtures.ready(
                    EditorFixtures.paintedHistory,
                    brush = Brush(sizePercent = 25f),
                    erasing = true,
                    currentLayer = EditorFixtures.paintedLayer,
                )
        }
        compose.waitForIdle()
        number(R.string.eraser_size, 179).assertIsDisplayed().performClick()
        assertEquals(1, sizeClicks)
        slider(R.string.eraser_size).performTouchInput { down(center) }
        compose.waitForIdle()
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertIsDisplayed()
    }

    @Test
    fun aHeldSliderShowsTheMarkAndKeepsItsSizeOnceLetGo() {
        show(EditorFixtures.ready(EditorFixtures.empty))
        val slider = slider(R.string.brush_size)
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertDoesNotExist()
        slider.performTouchInput { down(center) }
        compose.waitForIdle()
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertIsDisplayed()
        slider.performTouchInput { moveBy(Offset(width / 4f, 0f)) }
        compose.waitForIdle()
        assertTrue(sizes.isNotEmpty())
        assertEquals(0, releases)
        slider.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, releases)
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertDoesNotExist()
    }

    @Test
    fun theStylePanelHasNoSize() {
        show(
            EditorFixtures.ready(
                EditorFixtures.empty,
                sheet = EditorSheet.Style,
                styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()),
            ),
        )
        compose.onNodeWithText(context.getString(R.string.brush_caps)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.brush_size)).assertDoesNotExist()
        number(R.string.brush_size, 36).assertIsDisplayed()
    }

    /** The number, the slider, the style button and the ruler's button, in this order and [width] dp in all. */
    private fun assertRow(
        name: Int,
        pixels: Int,
        width: Float,
    ) {
        val style = compose.onNodeWithContentDescription(context.getString(R.string.style_title), substring = true)
        val row =
            listOf(
                number(name, pixels),
                slider(name),
                style,
                compose.onNodeWithContentDescription(context.getString(R.string.ruler_actions)),
            ).map { it.getUnclippedBoundsInRoot() }
        assertEquals(row, row.sortedBy { it.left })
        assertTrue("The slider is ${row[1].width} wide", row[1].width >= 120.dp)
        // A 44 dp chip stands 2 dp inside its hit area
        assertEquals(width - 2f, (row.last().right - row.first().left).value, 0.5f)
        style.performClick()
        number(name, pixels).performClick()
        assertEquals(1, styleClicks)
        assertEquals(1, sizeClicks)
    }

    private fun number(
        name: Int,
        pixels: Int,
    ) = compose.onNodeWithContentDescription("${context.getString(name)}, ${context.getString(R.string.editor_pixels, pixels)}")

    private fun slider(name: Int): SemanticsNodeInteraction =
        compose.onNode(
            hasContentDescription(context.getString(name)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        )

    private fun show(first: EditorUiState.Ready) {
        state = first
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                val shown = state ?: return@CensorkaTheme
                EditorScreen(
                    state = shown,
                    images = remember(shown.document) { EditorFixtures.images(shown.document) },
                    comparing = false,
                    viewState = remember { CanvasViewState() },
                    actions =
                        EditorActions(
                            onStyleClick = { styleClicks++ },
                            brush =
                                BrushOptionsActions(
                                    onSizeChange = { sizes += it },
                                    onSizeRelease = { releases++ },
                                    onSizeClick = { sizeClicks++ },
                                ),
                        ),
                    layout = WindowLayout.Wide,
                )
            }
        }
        compose.waitForIdle()
    }
}
