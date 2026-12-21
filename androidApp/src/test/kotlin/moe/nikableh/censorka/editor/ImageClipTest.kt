package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import moe.nikableh.censorka.domain.geometry.Rect as CropRect

/** Nothing a finger draws or drags shows past the edge of the image, which is cropped, straightened, zoomed and turned here. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ImageClipTest {
    @get:Rule
    val compose = createComposeRule()

    private val imageSize = ImageSize(200, 160)
    private val transform =
        ImageTransform(
            straightenDegrees = 10f,
            crop = CropRect(50f, 40f, 150f, 120f),
        )
    private val outputSize = outputSize(imageSize, transform)
    private val fit = CanvasFit.of(Rect(0f, 0f, SIDE.toFloat(), SIDE.toFloat()), outputSize)
    private val viewState = CanvasViewState().apply { transformBy(Offset(20f, 10f), Offset(15f, -20f), 0.6f, 25f) }
    private val preview = flat(Color.White)

    @Test
    fun whatAFingerDrawsEndsAtTheEdge() {
        // Over the whole source, which the crop cuts on every side
        val patch = LivePatch(flat(MARK), Rect(0f, 0f, imageSize.width.toFloat(), imageSize.height.toFloat()))
        assertInsideOnly { drawScene(preview, outputSize, imageSize, transform, fit, viewState, patch) }
    }

    @Test
    fun aStrokeOffTheImageIsNotHeldForAPreview() {
        val editState = CanvasEditState()
        val screenView = CanvasViewState().apply { transformBy(Offset.Zero, Offset(0f, 5000f), 1f, 0f) }
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state = EditorFixtures.ready(EditorFixtures.idleHistory),
                    images = null,
                    comparing = false,
                    viewState = screenView,
                    actions = EditorActions(),
                    editState = editState,
                )
            }
        }

        fun draw() {
            compose.onRoot().performTouchInput {
                down(0, center)
                repeat(5) { moveBy(0, Offset(20f, 0f)) }
                up(0)
            }
        }
        // The committed stroke would go after its timeout, which waiting for idle runs through
        compose.mainClock.autoAdvance = false
        draw()
        assertNull(editState.committed)
        screenView.reset()
        compose.mainClock.advanceTimeByFrame()
        draw()
        assertNotNull(editState.committed)
    }

    private fun assertInsideOnly(draw: DrawScope.() -> Unit) {
        val canvas = ImageBitmap(SIDE, SIDE)
        val size = Size(SIDE.toFloat(), SIDE.toFloat())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(canvas), size) {
            drawRect(Color.Black)
            draw()
        }
        val pixels = IntArray(SIDE * SIDE).also { canvas.readPixels(it) }
        val toOutput =
            Matrix(viewState.outputToScreenMatrix(fit).values.copyOf()).apply { invert() }
        val image = Rect(0f, 0f, outputSize.width.toFloat(), outputSize.height.toFloat())
        val (inside, outside) =
            pixels.indices.filter { pixels[it] != Color.Black.toArgb() }.partition { i ->
                // Antialiasing reaches a pixel past the edge
                val at = toOutput.map(Offset(i % SIDE + 0.5f, i / SIDE + 0.5f))
                image.inflate(1f / viewState.screenScale(fit)).contains(at)
            }
        assertEquals("past the edge", 0, outside.size)
        assertTrue("drew no mark", inside.count { pixels[it] == MARK.toArgb() } > SIDE)
    }

    private fun flat(color: Color): ImageBitmap =
        Bitmap
            .createBitmap(outputSize.width, outputSize.height, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(color.toArgb()) }
            .asImageBitmap()

    private companion object {
        const val SIDE = 400
        val MARK = Color.Magenta
    }
}
