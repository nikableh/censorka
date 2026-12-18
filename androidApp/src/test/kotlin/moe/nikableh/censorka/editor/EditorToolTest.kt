package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.domain.render.Pixels
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.WindowLayout
import moe.nikableh.censorka.ui.editor.EditorSheet
import moe.nikableh.censorka.ui.editor.EditorTool
import moe.nikableh.censorka.ui.editor.EditorUiState
import moe.nikableh.censorka.ui.editor.StyleSheetState
import moe.nikableh.censorka.ui.editor.StyleTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** One finger draws or aims, a second finger drops the stroke, and the eyedropper picks on lift. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class EditorToolTest {
    @get:Rule
    val compose = createComposeRule()

    private val toolState = CanvasToolState()
    private val strokes = mutableListOf<Pair<List<Point>, Float>>()

    private fun show(
        state: () -> EditorUiState,
        pixels: EditorPixels = EditorPixels.None,
        onColourPick: (Int) -> Unit = {},
    ) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = state(),
                    images = null,
                    comparing = false,
                    viewState = CanvasViewState(),
                    actions =
                        EditorActions(
                            onStrokeDrawn = { points, scale -> strokes += points to scale },
                            onColourPick = onColourPick,
                        ),
                    toolState = toolState,
                    pixels = pixels,
                )
            }
        }
    }

    @Test
    fun oneFingerStrokeCommitsOnceOnUp() {
        val state = EditorFixtures.ready(EditorFixtures.idleHistory)
        show({ state })
        compose.onRoot().performTouchInput {
            down(0, center)
            repeat(10) { moveBy(0, Offset(30f, 0f)) }
            assertTrue(strokes.isEmpty())
            up(0)
        }
        compose.waitForIdle()
        assertEquals(1, strokes.size)
        val (points, viewScale) = strokes.single()
        assertTrue(points.size > 2)
        // 300 px at xxhdpi is 100 dp, so the stroke spans 100 dp at the reported dp per source pixel
        assertEquals(100f, points.first().distanceTo(points.last()) * viewScale, 1f)
        assertTrue(toolState.livePoints.isEmpty())
    }

    @Test
    fun secondFingerCancelsTheStroke() {
        val state = EditorFixtures.ready(EditorFixtures.idleHistory)
        show({ state })
        compose.onRoot().performTouchInput {
            down(0, center)
            repeat(5) { moveBy(0, Offset(20f, 0f)) }
            down(1, center + Offset(0f, 200f))
            repeat(5) {
                moveBy(0, Offset(20f, 0f))
                moveBy(1, Offset(-20f, 0f))
            }
            up(1)
            moveBy(0, Offset(20f, 20f))
            up(0)
        }
        compose.waitForIdle()
        assertTrue(strokes.isEmpty())
        assertTrue(toolState.livePoints.isEmpty())
    }

    @Test
    fun aStrokeDrawsTheWidthItCommits() {
        val brush = Brush(sizePercent = 6f)
        val state = EditorFixtures.ready(EditorFixtures.idleHistory, brush = brush)
        var drawnWidth: Float? = null
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = state,
                    images = null,
                    comparing = false,
                    viewState = CanvasViewState(),
                    actions =
                        EditorActions(
                            onStrokeDrawn = { points, scale ->
                                strokes += points to scale
                                drawnWidth = toolState.committed?.look?.width
                            },
                        ),
                    toolState = toolState,
                )
            }
        }
        compose.onRoot().performTouchInput {
            down(0, center)
            moveBy(0, Offset(60f, 0f))
            up(0)
        }
        compose.waitForIdle()
        strokes.single()
        assertEquals(brush.imageWidth(state.document.imageSize), drawnWidth!!, 0.001f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    fun theSizePreviewBesideAPanelHidesWhileDrawing() {
        val state =
            EditorFixtures.ready(
                EditorFixtures.idleHistory,
                sheet = EditorSheet.Style,
                styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()),
            )
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = state,
                    images = null,
                    comparing = false,
                    viewState = CanvasViewState(),
                    actions = EditorActions(),
                    toolState = toolState,
                    layout = WindowLayout.Wide,
                )
            }
        }
        val preview = compose.onNodeWithTag(BRUSH_SIZE_PREVIEW)
        preview.assertExists()
        toolState.startStroke(Offset.Zero, Point.Zero)
        preview.assertDoesNotExist()
        toolState.cancelStroke()
        preview.assertExists()
    }

    @Test
    fun theSizePreviewShowsWithNoToolPicked() {
        val state =
            EditorFixtures.ready(
                EditorFixtures.idleHistory,
                tool = EditorTool.None,
                sheet = EditorSheet.Style,
                styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()),
            )
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = state,
                    images = null,
                    comparing = false,
                    viewState = CanvasViewState(),
                    actions = EditorActions(),
                    toolState = toolState,
                )
            }
        }
        compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).assertExists()
    }

    @Test
    fun aNewAimDropsALiftStillWaitingForItsRead() {
        toolState.pendingPick = IntOffset(3, 4)
        toolState.aim(Offset.Zero, IntOffset(5, 6))
        assertEquals(null, toolState.pendingPick)
    }

    @Test
    fun cancelledTouchCommitsNoStroke() {
        val state = EditorFixtures.ready(EditorFixtures.idleHistory)
        show({ state })
        compose.onRoot().performTouchInput {
            down(0, center)
            repeat(5) { moveBy(0, Offset(20f, 0f)) }
            cancel()
        }
        compose.waitForIdle()
        assertTrue(strokes.isEmpty())
        assertTrue(toolState.livePoints.isEmpty())
    }

    @Test
    fun cancelledTouchPicksNoColour() {
        val picked = mutableListOf<Int>()
        show({ pickingState() }, solidPixels()) { picked += it }
        compose.onRoot().performTouchInput {
            down(0, center)
            moveBy(0, Offset(10f, 0f))
            cancel()
        }
        compose.waitForIdle()
        assertTrue(picked.isEmpty())
        assertEquals(null, toolState.pendingPick)
    }

    @Test
    fun eyedropperTapPicksAndReturnsToTheSheet() {
        var state by mutableStateOf<EditorUiState.Ready>(
            EditorFixtures.ready(
                EditorFixtures.idleHistory,
                sheet = EditorSheet.Style,
                styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()),
                pickingColour = true,
            ),
        )
        val picked = mutableListOf<Int>()
        val pixels =
            object : EditorPixels {
                override fun eyedropperReads(): EyedropperReads =
                    EyedropperReads { rect -> Pixels(rect.width, rect.height, IntArray(rect.width * rect.height) { PICKED }) }

                override suspend fun effect(
                    redacted: ImageBitmap,
                    style: RedactionStyle,
                    reference: Float,
                    previewScale: Float,
                ): ImageBitmap? = null

                override suspend fun brushPatch(
                    redacted: ImageBitmap,
                    style: RedactionStyle,
                    reference: Float,
                    previewScale: Float,
                    area: PixelRect,
                    screenStep: Float,
                ): EffectPatch? = null

                override suspend fun layerPatch(
                    without: ImageBitmap,
                    layer: Layer,
                    shape: LayerShape,
                    imageSize: ImageSize,
                    transform: ImageTransform,
                    screenStep: Float,
                ): EffectPatch? = null
            }
        show({ state }, pixels) { rgb ->
            picked += rgb
            state = state.copy(pickingColour = false, styleSheet = state.styleSheet?.copy(style = RedactionStyle.Solid(rgb)))
        }
        compose.onRoot().performTouchInput {
            down(0, center)
            up(0)
        }
        compose.waitForIdle()
        assertEquals(listOf(PICKED and 0xFFFFFF), picked)
        val title = ApplicationProvider.getApplicationContext<Context>().getString(R.string.style_title)
        compose.onNodeWithText(title).assertExists()
    }

    private fun pickingState(): EditorUiState.Ready =
        EditorFixtures.ready(
            EditorFixtures.idleHistory,
            sheet = EditorSheet.Style,
            styleSheet = EditorFixtures.newLayersSheet(RedactionStyle.Solid()),
            pickingColour = true,
        )

    private fun solidPixels(): EditorPixels =
        object : EditorPixels {
            override fun eyedropperReads(): EyedropperReads =
                EyedropperReads { rect -> Pixels(rect.width, rect.height, IntArray(rect.width * rect.height) { PICKED }) }

            override suspend fun effect(
                redacted: ImageBitmap,
                style: RedactionStyle,
                reference: Float,
                previewScale: Float,
            ): ImageBitmap? = null

            override suspend fun brushPatch(
                redacted: ImageBitmap,
                style: RedactionStyle,
                reference: Float,
                previewScale: Float,
                area: PixelRect,
                screenStep: Float,
            ): EffectPatch? = null

            override suspend fun layerPatch(
                without: ImageBitmap,
                layer: Layer,
                shape: LayerShape,
                imageSize: ImageSize,
                transform: ImageTransform,
                screenStep: Float,
            ): EffectPatch? = null
        }

    private companion object {
        const val PICKED = 0xFF123456.toInt()
    }
}
