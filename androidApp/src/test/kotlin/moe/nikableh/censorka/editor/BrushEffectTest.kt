package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CompletableDeferred
import moe.nikableh.censorka.domain.document.Brush
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.render.PixelRect
import moe.nikableh.censorka.screens.EditorFixtures
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.EditorSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The brush size preview while its blur or pixelate effect renders, with a fake effect of one flat colour per kind. A
 * window this tall leaves room above the Redaction style sheet for the preview to sit on the image.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h1400dp-xxhdpi")
class BrushEffectTest {
    @get:Rule
    val compose = createComposeRule()

    private var style by mutableStateOf<RedactionStyle>(RedactionStyle.Blur(0.75f))
    private var images by mutableStateOf(previewImages())
    private var brush by mutableStateOf(Brush())
    private val viewState = CanvasViewState()

    /** The areas the patches read, in the preview's pixels. */
    private val patches = mutableListOf<PixelRect>()

    /** While set, the patch round the size preview waits for it. */
    private var patchRunning: CompletableDeferred<Unit>? = null

    private val pixels =
        object : EditorPixels {
            override fun eyedropperReads(): EyedropperReads = EyedropperReads { null }

            override suspend fun brushPatch(
                redacted: ImageBitmap,
                style: RedactionStyle,
                reference: Float,
                previewScale: Float,
                area: PixelRect,
                screenStep: Float,
            ): EffectPatch {
                patchRunning?.await()
                patches += area
                return EffectPatch(flat(area.width, area.height, style), area)
            }

            override suspend fun livePatch(
                from: Document,
                to: Document,
                visible: PixelRect,
                screenScale: Float,
            ): LivePatch? = null
        }

    @Test
    fun switchingKindKeepsTheLastEffectUntilTheNewOneLands() {
        show()
        val patch = CompletableDeferred<Unit>().also { patchRunning = it }
        style = RedactionStyle.Pixelate(0.07f)
        compose.waitForIdle()
        assertTrue("the stand-in showed while pixelate rendered", shown(BLUR) > 0)

        patch.complete(Unit)
        compose.waitForIdle()
        assertTrue(shown(PIXELATE) > 0)
        assertEquals(0, shown(BLUR))
    }

    @Test
    fun aPatchKeepsShowingWhileTheSizeGrows() {
        show()
        style = RedactionStyle.Pixelate(0.07f)
        compose.waitForIdle()
        assertTrue(shown(PIXELATE) > 0)

        patchRunning = CompletableDeferred()
        brush = brush.copy(sizePercent = brush.sizePercent * 1.15f)
        compose.waitForIdle()
        assertTrue(shown(PIXELATE) > 0)
        assertEquals("the old kind came back while the patch rendered", 0, shown(BLUR))
    }

    @Test
    fun aNewPreviewKeepsTheLastEffectUntilItsOwnLands() {
        show()
        val patch = CompletableDeferred<Unit>().also { patchRunning = it }
        images = previewImages()
        compose.waitForIdle()
        assertTrue("the stand-in showed while the new preview's effect rendered", shown(BLUR) > 0)
        patch.complete(Unit)
        compose.waitForIdle()
        assertTrue(shown(BLUR) > 0)
    }

    @Test
    fun aMarkOffTheImageShowsThePatchOfTheImageNearest() {
        brush = brush.copy(sizePercent = 30f)
        show()
        val onImage = shown(BLUR)
        assertTrue(onImage > 0)
        for (step in 1..PAN_STEPS) {
            viewState.transformBy(Offset.Zero, Offset(0f, PAN_STEP), 1f, 0f)
            compose.waitForIdle()
            assertEquals("pan $step", onImage.toFloat(), shown(BLUR).toFloat(), onImage * EDGE_SHARE)
            assertEquals("pan $step", 0, shown(Color.Black))
            val preview = images.redacted
            assertTrue(
                "pan $step read ${patches.last()}",
                patches.last().let { it.left >= 0 && it.top >= 0 && it.bottom <= preview.height },
            )
        }
    }

    @Test
    fun aMarkPastTheImageShowsTheEffectAndNoBlack() {
        val canvas = ImageBitmap(100, 100)
        val effect = StrokePaint.Effect(flat(10, 10, RedactionStyle.Blur(0.75f)), pixelated = false, IntSize(10, 10), IntRect(0, 0, 10, 10))
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(canvas), Size(100f, 100f)) {
            drawMark(Point(50f, 50f), StrokeLook(100f, EndCaps.Flat, effect), Matrix(), ImageSize(50, 50), Matrix())
        }
        val all = IntArray(100 * 100).also { canvas.readPixels(it) }
        assertEquals(all.size, all.count { it == BLUR.toArgb() })
    }

    private fun show() {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                EditorScreen(
                    state =
                        EditorFixtures.ready(
                            EditorFixtures.idleHistory,
                            sheet = EditorSheet.Style,
                            newLayerStyle = style,
                            brush = brush,
                            styleSheet = EditorFixtures.newLayersSheet(style),
                        ),
                    images = images,
                    comparing = false,
                    viewState = viewState,
                    actions = EditorActions(),
                    pixels = pixels,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun shown(color: Color): Int {
        val image = compose.onNodeWithTag(BRUSH_SIZE_PREVIEW).captureToImage().asAndroidBitmap()
        val all = IntArray(image.width * image.height)
        image.getPixels(all, 0, image.width, 0, 0, image.width, image.height)
        return all.count { it == color.toArgb() }
    }

    private fun previewImages(): EditorImages =
        EditorFixtures.photo().asImageBitmap().let {
            EditorImages(it, it, EditorFixtures.idleHistory.document)
        }

    private fun flat(
        width: Int,
        height: Int,
        style: RedactionStyle,
    ): ImageBitmap =
        Bitmap
            .createBitmap(width, height, Bitmap.Config.ARGB_8888)
            .apply { eraseColor((if (style is RedactionStyle.Blur) BLUR else PIXELATE).toArgb()) }
            .asImageBitmap()

    private companion object {
        val BLUR = Color.Blue
        val PIXELATE = Color.Magenta

        // Down in steps until the image has left the screen, through the mark half over its top edge
        const val PAN_STEPS = 12
        const val PAN_STEP = 300f

        // The mark's edge falls on other pixels once it moves, which changes how many of them its colour fills alone
        const val EDGE_SHARE = 0.02f
    }
}
