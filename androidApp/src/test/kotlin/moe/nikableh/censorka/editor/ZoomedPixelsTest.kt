package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.CropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Zoomed in, the editor and crop show the image's pixels as sharp squares, and so does what a finger draws over them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ZoomedPixelsTest {
    @get:Rule
    val compose = createComposeRule()

    private val imageSize = ImageSize(SIDE, SIDE)
    private val whole = Rect(0f, 0f, SIDE.toFloat(), SIDE.toFloat())
    private val preview = stripes(SIDE, Color.Red, Color.Blue)

    @Test
    fun theEditorShowsSharpPixels() = assertEquals(setOf(Color.Red, Color.Blue), editor(scale = 20f))

    @Test
    fun pixelsUnderTwoScreenPixelsStaySmooth() = assertTrue(editor(scale = 1.5f).size > 2)

    @Test
    fun aLivePatchIsAsSharpAsThePreviewUnderIt() {
        val patch = LivePatch(stripes(SIDE, Color.Green, Color.Black), whole)
        assertEquals(setOf(Color.Green, Color.Black), editor(scale = 20f, patch))
    }

    @Test
    fun aLivePatchAtHalfSizeStaysSmooth() {
        val patch = LivePatch(stripes(SIDE / 2, Color.Green, Color.Black), whole)
        assertTrue(editor(scale = 20f, patch).size > 2)
    }

    @Test
    fun cropShowsSharpPixels() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CropContent(CropState(CropEdit(imageSize)), CropSource(preview), CropActions(), hapticTick = false)
            }
        }
        compose.waitForIdle()
        val screen = compose.onRoot().captureToImage().asAndroidBitmap()
        // Between the thirds' lines, inside the frame
        assertEquals(setOf(Color.Red, Color.Blue), screen.colours(500 until 700, y = 1000))
    }

    /** The colours across the middle of the editor's canvas with the image at [scale] screen pixels to one of its own. */
    private fun editor(
        scale: Float,
        patch: LivePatch? = null,
    ): Set<Color> {
        val side = (SIDE * scale).toInt()
        val size = Size(side.toFloat(), side.toFloat())
        val canvas = ImageBitmap(side, side)
        val fit = CanvasFit.of(Rect(Offset.Zero, size), imageSize)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(canvas), size) {
            drawScene(preview, imageSize, imageSize, ImageTransform(), fit, CanvasViewState(), patch)
        }
        return canvas.asAndroidBitmap().colours(side / 4 until side * 3 / 4, y = side / 2)
    }

    private fun Bitmap.colours(
        columns: IntRange,
        y: Int,
    ): Set<Color> = columns.map { Color(getPixel(it, y)) }.toSet()

    /** An image of columns one pixel wide, [even] and [odd] by turns. */
    private fun stripes(
        side: Int,
        even: Color,
        odd: Color,
    ): ImageBitmap {
        val colours = IntArray(side * side) { (if (it % side % 2 == 0) even else odd).toArgb() }
        return Bitmap.createBitmap(colours, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    private companion object {
        const val SIDE = 40
    }
}
