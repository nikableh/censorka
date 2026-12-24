package moe.nikableh.censorka.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.set
import moe.nikableh.censorka.theme.CensorkaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** A thumbnail tells one image from another, so no part of the image is cut off, whatever its shape. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ImageThumbnailTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aWideImageShowsBothItsEnds() {
        val shown = show(width = 320, height = 180)
        val y = shown.height / 2
        assertEnds(List(shown.width) { shown[it, y] })
    }

    @Test
    fun aTallImageShowsBothItsEnds() {
        val shown = show(width = 180, height = 400)
        val x = shown.width / 2
        assertEnds(List(shown.height) { shown[x, it] })
    }

    @Test
    fun theSlotKeepsItsSizeForEveryShape() {
        val shown = show(width = 40, height = 500)
        assertEquals(shown.width, shown.height)
    }

    @Test
    fun anImageThatArrivesLateFadesIn() {
        var image by mutableStateOf<ImageBitmap?>(null)
        compose.setContent { Slot(image) }
        compose.mainClock.autoAdvance = false
        image = filled(Color.Red)
        compose.mainClock.advanceTimeBy(THUMBNAIL_FADE_MILLIS / 2L)
        val halfway = middle()
        assertTrue("halfway $halfway", halfway != Color.Red.toArgb())
        compose.mainClock.advanceTimeBy(THUMBNAIL_FADE_MILLIS * 2L)
        assertEquals(Color.Red.toArgb(), middle())
    }

    @Test
    fun anImageThatIsThereFromTheStartShowsAtOnce() {
        compose.mainClock.autoAdvance = false
        compose.setContent { Slot(filled(Color.Red)) }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(Color.Red.toArgb(), middle())
    }

    @Composable
    private fun Slot(image: ImageBitmap?) {
        CensorkaTheme(darkTheme = false) {
            Box(Modifier.background(Color.White)) { ImageThumbnail(image, Modifier.testTag(TAG)) }
        }
    }

    private fun filled(colour: Color): ImageBitmap = createBitmap(40, 40).apply { eraseColor(colour.toArgb()) }.asImageBitmap()

    private fun middle(): Int {
        val shown = compose.onNodeWithTag(TAG).captureToImage().asAndroidBitmap()
        return shown[shown.width / 2, shown.height / 2]
    }

    /** An image whose first fifth along its longer side is red and whose last fifth is blue. */
    private fun show(
        width: Int,
        height: Int,
    ): Bitmap {
        val longer = maxOf(width, height)
        val image = createBitmap(width, height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val along = if (width > height) x else y
                image[x, y] =
                    when {
                        along < longer / 5 -> Color.Red
                        along >= longer - longer / 5 -> Color.Blue
                        else -> Color.Green
                    }.toArgb()
            }
        }
        compose.setContent { Slot(image.asImageBitmap()) }
        return compose.onNodeWithTag(TAG).captureToImage().asAndroidBitmap()
    }

    private fun assertEnds(line: List<Int>) {
        val red = line.count { it == Color.Red.toArgb() }
        val blue = line.count { it == Color.Blue.toArgb() }
        assertTrue("red $red, blue $blue of ${line.size}", red > 0 && blue > 0)
        assertTrue("red $red, blue $blue of ${line.size}", abs(red - blue) <= 3)
    }

    private companion object {
        const val TAG = "thumbnail"
    }
}
