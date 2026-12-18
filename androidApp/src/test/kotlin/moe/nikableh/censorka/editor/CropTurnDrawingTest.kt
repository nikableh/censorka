package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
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

/** While a turn or flip animates, only the image moves: the mask around the frame keeps its colour. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class CropTurnDrawingTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val size = ImageSize(400, 300)
    private var crop by mutableStateOf(CropState(CropEdit(size)))

    private val source =
        ImageBitmap(size.width, size.height).also {
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(400f, 300f)) { drawRect(Color.Red) }
        }

    private fun show() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CropContent(
                    crop = crop,
                    imageSize = size,
                    source = source,
                    hapticTick = true,
                    actions =
                        CropActions(
                            onTurnRightClick = { crop = CropState(crop.edit.turnedRight()) },
                            onFlipHorizontalClick = { crop = CropState(crop.edit.flippedHorizontally()) },
                        ),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun pixel(
        x: Int,
        y: Int,
    ): Int = compose.onRoot().captureToImage().asAndroidBitmap()[x, y]

    // Near the canvas's top left corner, where neither the turning image nor the frame ever reaches
    private val surroundX = 10
    private val surroundY = 180

    @Test
    fun theSurroundKeepsItsColourThroughATurn() {
        show()
        val resting = pixel(surroundX, surroundY)
        assertNotEquals(Color.Red.toArgb(), resting)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(context.getString(R.string.crop_turn_right)).performClick()
        repeat(TURN_MILLIS / 16 + 2) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals(resting, pixel(surroundX, surroundY))
        }
    }

    @Test
    fun aFlipShowsTheSurroundWhereTheImageSqueezedAway() {
        show()
        val resting = pixel(surroundX, surroundY)
        assertEquals(Color.Red.toArgb(), pixel(150, 1000))
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(context.getString(R.string.crop_flip_horizontal)).performClick()
        // Halfway through, the image is a sliver in the middle and the rest of the frame has no image under it
        compose.mainClock.advanceTimeBy(TURN_MILLIS / 2L)
        val nearLeftEdge = pixel(150, 1000)
        assertEquals(resting, pixel(surroundX, surroundY))
        assertEquals(resting, nearLeftEdge)
    }

    private fun Color.toArgb(): Int = android.graphics.Color.argb(alpha, red, green, blue)
}
