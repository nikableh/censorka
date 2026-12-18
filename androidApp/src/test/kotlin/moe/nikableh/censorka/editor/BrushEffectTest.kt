package moe.nikableh.censorka.editor

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import kotlinx.coroutines.CompletableDeferred
import moe.nikableh.censorka.domain.document.RedactionStyle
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

    /** While set, the next effect waits for it, as a render of a whole preview takes hundreds of milliseconds. */
    private var running: CompletableDeferred<Unit>? = null

    private val pixels =
        object : EditorPixels {
            override fun eyedropperReads(): EyedropperReads = EyedropperReads { null }

            override suspend fun brushEffect(
                redacted: ImageBitmap,
                style: RedactionStyle,
                strokeWidth: Float,
                previewScale: Float,
            ): ImageBitmap {
                running?.await()
                return flat(redacted, if (style is RedactionStyle.Blur) BLUR else PIXELATE)
            }
        }

    @Test
    fun switchingKindKeepsTheLastEffectUntilTheNewOneLands() {
        show()
        assertTrue(shown(BLUR) > 0)

        val pixelate = CompletableDeferred<Unit>().also { running = it }
        style = RedactionStyle.Pixelate(0.07f)
        compose.waitForIdle()
        assertTrue("the stand-in showed while pixelate rendered", shown(BLUR) > 0)

        pixelate.complete(Unit)
        compose.waitForIdle()
        assertTrue(shown(PIXELATE) > 0)
        assertEquals(0, shown(BLUR))
    }

    @Test
    fun aNewPreviewKeepsTheLastEffectUntilItsOwnLands() {
        show()
        val effect = CompletableDeferred<Unit>().also { running = it }
        images = previewImages()
        compose.waitForIdle()
        assertTrue("the stand-in showed while the new preview's effect rendered", shown(BLUR) > 0)
        effect.complete(Unit)
        compose.waitForIdle()
        assertTrue(shown(BLUR) > 0)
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
                            styleSheet = EditorFixtures.newLayersSheet(style),
                        ),
                    images = images,
                    comparing = false,
                    viewState = CanvasViewState(),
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

    private fun previewImages(): EditorImages = EditorFixtures.photo().asImageBitmap().let { EditorImages(it, it) }

    private fun flat(
        like: ImageBitmap,
        color: Color,
    ): ImageBitmap =
        Bitmap
            .createBitmap(like.width, like.height, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(color.toArgb()) }
            .asImageBitmap()

    private companion object {
        val BLUR = Color.Blue
        val PIXELATE = Color.Magenta
    }
}
