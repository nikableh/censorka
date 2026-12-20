package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.withStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.bounds
import moe.nikableh.censorka.domain.geometry.translated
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
import kotlin.math.abs

/**
 * A selected blur layer dragged with the pointer, over a white render without it. The layer covers the whole image,
 * so the image shows only the live layer, and the fake patch is one flat colour.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class LiveLayerTest {
    @get:Rule
    val compose = createComposeRule()

    private val size = EditorFixtures.imageSize

    /** While set, the patch waits for it, as a render does. */
    private var patchRunning: CompletableDeferred<Unit>? = null

    /** When set, a patch covers only the shape's box and is two colours, split down its middle. */
    private var twoTone = false

    /** Every shape a patch was asked for, in order. */
    private val asked = mutableListOf<LayerShape>()

    private val pixels =
        object : EditorPixels {
            override fun eyedropperReads(): EyedropperReads = EyedropperReads { null }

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
                style: RedactionStyle,
                shape: LayerShape,
                imageSize: ImageSize,
                transform: ImageTransform,
                screenStep: Float,
            ): EffectPatch {
                asked += shape
                patchRunning?.await()
                return if (twoTone) {
                    // Left half one colour, right half another, over the shape's box, so a misplaced patch shows
                    val box = shape.bounds()!!
                    val area = PixelRect(box.left.toInt(), box.top.toInt(), box.width.toInt(), box.height.toInt())
                    val image =
                        Bitmap.createBitmap(area.width, area.height, Bitmap.Config.ARGB_8888).apply {
                            eraseColor(OTHER.toArgb())
                            Canvas(this).drawRect(0f, 0f, area.width / 2f, area.height.toFloat(), Paint().apply { color = EFFECT.toArgb() })
                        }
                    EffectPatch(image.asImageBitmap(), area)
                } else {
                    EffectPatch(flat(without.width, without.height, EFFECT), PixelRect(0, 0, without.width, without.height))
                }
            }
        }

    @Test
    fun aDraggedBlurLayerShowsItsOwnPatch() {
        drag(RedactionStyle.Blur(0.5f))
        assertTrue("the layer showed no blur while it moved", count(EFFECT) > IMAGE_PIXELS)
        assertTrue("the layer covered the image", count(INK) < IMAGE_PIXELS)
    }

    @Test
    fun aDraggedLayerWhosePatchStillRendersIsNeverOpaque() {
        patchRunning = CompletableDeferred()
        drag(RedactionStyle.Pixelate(0.5f))
        assertEquals(0, count(EFFECT))
        assertTrue("the stand-in covered the image", count(INK) < IMAGE_PIXELS)
        assertTrue("the stand-in did not show", count(STAND_OVER_WHITE) > IMAGE_PIXELS)
    }

    @Test
    fun aDragAsksForAPatchWhereTheLayerIsNow() {
        val moved = whole.translated(Point(30f, 20f))
        drag(RedactionStyle.Blur(0.5f), to = moved)
        assertEquals(moved.withStyle(RedactionStyle.Blur(0.5f)), asked.last())
    }

    @Test
    fun aMoveCarriesTheLastPatchUntilTheNextLands() {
        twoTone = true
        val half =
            LayerShape.Region(
                listOf(
                    RegionPart(
                        CombineOp.Add,
                        RegionPrimitive.Rectangle(Point(size.width * 0.3f, size.height / 2f), size.width * 0.4f, size.height * 0.4f),
                    ),
                ),
            )
        // Past half the layer's width, so a patch left where it was made would show mostly its right half
        drag(RedactionStyle.Blur(0.5f), from = half, to = half.translated(Point(size.width * 0.3f, 0f)), holdAfterFirst = true)
        val left = count(EFFECT)
        val right = count(OTHER)
        // The layer covers 16% of the image
        assertTrue("the patch did not show", left + right > IMAGE_PIXELS / 8)
        assertTrue("the patch stayed behind: $left against $right", abs(left - right) < (left + right) / 5)
    }

    private val whole =
        LayerShape.Region(
            listOf(
                RegionPart(
                    CombineOp.Add,
                    RegionPrimitive.Rectangle(Point(size.width / 2f, size.height / 2f), size.width.toFloat(), size.height.toFloat()),
                ),
            ),
        )

    private fun drag(
        style: RedactionStyle,
        from: LayerShape = whole,
        to: LayerShape = from,
        holdAfterFirst: Boolean = false,
    ) {
        val shape = from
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
        if (holdAfterFirst) {
            compose.waitUntil { asked.isNotEmpty() }
            compose.waitForIdle()
            patchRunning = CompletableDeferred()
        }
        // The pointer drags the layer with the style it was drawn in
        editState.layer = LiveLayer(layer.id, to.withStyle(style))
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

        val OTHER = Color.Red

        /** `overlay.ink`, which the stand-in turned into at a preview opacity of 1. */
        val INK = Color(0xFF131318)

        /** `overlay.inkSoft` over white. */
        val STAND_OVER_WHITE = Color(0xFFB8B8B9)

        /** Far fewer than the image covers on screen, far more than the icons and text drawn in ink. */
        const val IMAGE_PIXELS = 20_000
    }
}
