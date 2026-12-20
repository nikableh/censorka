package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import kotlinx.coroutines.CompletableDeferred
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.history.History
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A selected blur layer dragged with the pointer, over a white render without it. The layer covers the whole image,
 * so the image shows only the live layer, and the fake effect is one flat colour.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LiveLayerTest {
    @get:Rule
    val compose = createComposeRule()

    private val size = EditorFixtures.imageSize

    /** While set, the effect waits for it, as that render takes hundreds of milliseconds. */
    private var effectRunning: CompletableDeferred<Unit>? = null

    private val pixels =
        object : EditorPixels {
            override fun eyedropperReads(): EyedropperReads = EyedropperReads { null }

            override suspend fun effect(
                redacted: ImageBitmap,
                style: RedactionStyle,
                reference: Float,
                previewScale: Float,
            ): ImageBitmap {
                effectRunning?.await()
                return flat(redacted.width, redacted.height, EFFECT)
            }

            override suspend fun brushPatch(
                redacted: ImageBitmap,
                style: RedactionStyle,
                reference: Float,
                previewScale: Float,
                area: PixelRect,
                screenStep: Float,
            ): EffectPatch? = null
        }

    @Test
    fun aDraggedBlurLayerShowsItsOwnEffect() {
        drag(RedactionStyle.Blur(0.5f))
        assertTrue("the layer showed no blur while it moved", count(EFFECT) > IMAGE_PIXELS)
        assertTrue("the layer covered the image", count(INK) < IMAGE_PIXELS)
    }

    @Test
    fun aDraggedLayerWhoseEffectStillRendersIsNeverOpaque() {
        effectRunning = CompletableDeferred()
        drag(RedactionStyle.Pixelate(0.5f))
        assertEquals(0, count(EFFECT))
        assertTrue("the stand-in covered the image", count(INK) < IMAGE_PIXELS)
        assertTrue("the stand-in did not show", count(STAND_OVER_WHITE) > IMAGE_PIXELS)
    }

    private fun drag(style: RedactionStyle) {
        val shape =
            LayerShape.Region(
                listOf(
                    RegionPart(
                        CombineOp.Add,
                        RegionPrimitive.Rectangle(Point(size.width / 2f, size.height / 2f), size.width.toFloat(), size.height.toFloat()),
                    ),
                ),
            )
        val (document, layer) = Document(size).addLayer(shape.withStyle(style))
        val editState = CanvasEditState()
        val photo = EditorFixtures.photo().asImageBitmap()
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state =
                        EditorFixtures.ready(
                            History.start(document),
                            tool = EditorTool.Pointer,
                            selection = EditorFixtures.layerSelection(document, layer.id),
                        ),
                    images = EditorImages(photo, photo, flat(size.width, size.height, Color.White), layer.id),
                    comparing = false,
                    viewState = CanvasViewState(),
                    actions = EditorActions(),
                    pixels = pixels,
                    editState = editState,
                )
            }
        }
        compose.waitForIdle()
        // The pointer drags the layer with the style it was drawn in
        editState.layer = LiveLayer(layer.id, layer.shape)
        compose.waitForIdle()
    }

    private fun count(color: Color): Int {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val all = IntArray(image.width * image.height)
        image.getPixels(all, 0, image.width, 0, 0, image.width, image.height)
        val wanted = color.toArgb()
        return all.count { near(it, wanted) }
    }

    private fun near(
        a: Int,
        b: Int,
    ): Boolean = (0 until 4).all { shift -> kotlin.math.abs(((a ushr (shift * 8)) and 0xFF) - ((b ushr (shift * 8)) and 0xFF)) <= 2 }

    private fun flat(
        width: Int,
        height: Int,
        color: Color,
    ): ImageBitmap =
        Bitmap
            .createBitmap(width, height, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(color.toArgb()) }
            .asImageBitmap()

    private companion object {
        val EFFECT = Color.Blue

        /** `overlay.ink`, which the stand-in turned into at a preview opacity of 1. */
        val INK = Color(0xFF131318)

        /** `overlay.inkSoft` over white. */
        val STAND_OVER_WHITE = Color(0xFFB8B8B9)

        /** Far fewer than the image covers on screen, far more than the icons and text drawn in ink. */
        const val IMAGE_PIXELS = 20_000
    }
}
