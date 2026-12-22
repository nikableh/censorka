package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.get
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.CropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Crop moves by whole pixels, so a magnified image shows where each one ends. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class CropPixelsDrawingTest {
    @get:Rule
    val compose = createComposeRule()

    private val columns = listOf(Color.Red, Color.Green, Color.Blue)

    /** Three columns, as an image of [size] decoded to 3 by 3 pixels. */
    private fun show(size: ImageSize) {
        val source =
            ImageBitmap(3, 3).also {
                CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(3f, 3f)) {
                    columns.forEachIndexed { x, colour -> drawRect(colour, Offset(x.toFloat(), 0f), Size(1f, 3f)) }
                }
            }
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CropContent(crop = CropState(CropEdit(size)), imageSize = size, source = source, hapticTick = true, actions = CropActions())
            }
        }
        compose.waitForIdle()
    }

    /** The colours 20 screen pixels either side of the edge between the first two columns, clear of the frame's line there. */
    private fun besideTheEdge(): List<Int> {
        val shot = compose.onRoot().captureToImage().asAndroidBitmap()
        val margin = 16 * 3
        val edge = margin + (shot.width - 2 * margin) / 3
        return listOf(shot[edge - 20, 1000], shot[edge + 20, 1000])
    }

    @Test
    fun aMagnifiedImageAtFullResolutionShowsHardPixels() {
        show(ImageSize(3, 3))
        assertEquals(listOf(Color.Red.toArgb(), Color.Green.toArgb()), besideTheEdge())
    }

    @Test
    fun aShrunkPreviewStaysSmooth() {
        show(ImageSize(6, 6))
        assertNotEquals(listOf(Color.Red.toArgb(), Color.Green.toArgb()), besideTheEdge())
    }
}
