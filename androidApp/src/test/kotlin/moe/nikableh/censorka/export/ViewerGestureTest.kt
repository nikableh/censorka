package moe.nikableh.censorka.export

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import moe.nikableh.censorka.render.PatchDecoder
import moe.nikableh.censorka.render.PicturePatch
import moe.nikableh.censorka.render.ViewerPicture
import moe.nikableh.censorka.render.screenSample
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.export.ExportPreviewUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The preview's gestures, ported from Sift, and the sharper parts it decodes once zoomed. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class ViewerGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var zoom: ViewerZoomState
    private var taps = 0
    private var closes = 0
    private val asked = mutableListOf<Pair<IntRect, Int>>()

    /** A 50 megapixel file, sampled by 4 for the screen as its base. */
    private val size = IntSize(8160, 6120)

    private val patches =
        object : PatchDecoder {
            override suspend fun decode(
                rect: IntRect,
                sample: Int,
            ): PicturePatch? {
                asked += rect to sample
                return PicturePatch(rect, sample, ImageBitmap(rect.width / sample, rect.height / sample))
            }
        }

    private fun show(frame: IntSize = size) {
        compose.setContent {
            zoom = rememberViewerZoomState()
            CensorkaTheme(darkTheme = true) {
                ViewerImage(
                    picture = ViewerPicture(size, ImageBitmap(size.width / 4, size.height / 4), baseSample = 4, patches = patches),
                    zoom = zoom,
                    label = "Result",
                    tapLabel = "Hide the controls",
                    onTap = { taps++ },
                    onClose = { closes++ },
                    frame = frame,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun doubleTapZoomsToThreeTimesAtTheFingerAndBack() {
        show()
        compose.onRoot().performTouchInput { doubleClick(center + Offset(100f, 0f)) }
        compose.waitForIdle()
        assertEquals(3f, zoom.zoom, 0.001f)
        assertEquals(-200f, zoom.pan.x, 1f)
        assertEquals(0, taps)

        compose.onRoot().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        assertEquals(1f, zoom.zoom, 0.001f)
        assertEquals(Offset.Zero, zoom.pan)
    }

    /** Original beside a Result that Resize stretched to half the width. The part it decodes is in its own pixels. */
    @Test
    fun aPictureFillsTheFrameItIsGiven() {
        show(frame = IntSize(size.width / 8, size.height / 4))
        assertEquals(size.width * 0.5f / size.height, zoom.imageRect.width / zoom.imageRect.height, 0.001f)
        compose.onRoot().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val (part, _) = asked.last()
        assertEquals(size.width / 2f, (part.left + part.right) / 2f, 8f)
        assertEquals(size.height / 2f, (part.top + part.bottom) / 2f, 8f)
        assertEquals(zoom.viewSize.width / zoom.imageRect.width, part.width.toFloat() / size.width, 0.01f)
    }

    @Test
    fun aTapIsReportedOnceItCannotBecomeADoubleTap() {
        show()
        compose.onRoot().performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals("Not while a second tap may still come", 0, taps)
        compose.mainClock.advanceTimeBy(DOUBLE_TAP_WAIT)
        compose.waitForIdle()
        assertEquals(1, taps)
        assertEquals(1f, zoom.zoom, 0f)
    }

    @Test
    fun pinchZoomsAboutTheFingersAndStopsAtTwelve() {
        show()
        pinch(from = 100f, to = 300f)
        assertEquals(3f, zoom.zoom, 0.05f)
        pinch(from = 50f, to = 500f)
        assertEquals(12f, zoom.zoom, 0f)
        val limit = zoom.panLimit()
        assertTrue(kotlin.math.abs(zoom.pan.x) <= limit.x && kotlin.math.abs(zoom.pan.y) <= limit.y)
    }

    @Test
    fun aZoomedImageLetGoPastAnEdgeReturnsToIt() {
        show()
        compose.onRoot().performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        val limit = zoom.panLimit()
        compose.onRoot().performTouchInput {
            down(center)
            // Slow, so the release carries no fling, and far, so it passes the left edge
            repeat(40) { moveBy(Offset(60f, 0f), delayMillis = 100) }
            up()
        }
        compose.waitForIdle()
        assertEquals(limit.x, zoom.pan.x, 1f)
        assertEquals(0, closes)
    }

    @Test
    fun aLongDragDownClosesAndAShortOneComesBack() {
        show()
        compose.onRoot().performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 10f), delayMillis = 100) }
            up()
        }
        compose.waitForIdle()
        assertEquals(0, closes)
        assertEquals(Offset.Zero, zoom.pan)

        compose.onRoot().performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, height / 50f), delayMillis = 100) }
            up()
        }
        compose.waitForIdle()
        assertEquals(1, closes)
    }

    @Test
    fun onlyThePartInViewIsDecodedSharperOnceZoomed() {
        show()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertTrue("At 1x the base is as sharp as the screen", asked.isEmpty())

        compose.onRoot().performTouchInput { doubleClick(center) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        val (rect, sample) = asked.last()
        assertEquals("Sharper than the base and no sharper than the screen", 2, sample)
        assertTrue("About a third of the width at 3x", rect.width in size.width / 4..size.width / 2)
        assertTrue(rect.height <= size.height)
    }

    @Test
    fun exportUnderThePreviewTakesNoTouchWhileASideEncodes() {
        var underneath = 0
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                // Side by side, as ExportRoute draws Export and the preview
                Box {
                    Box(Modifier.fillMaxSize().clickable { underneath++ })
                    ExportPreviewScreen(
                        state = ExportPreviewUiState(open = true),
                        fileName = "image-7f3a.jpg",
                        comparing = false,
                        result = PreviewPicture.Loading,
                        original = PreviewPicture.Loading,
                        actions = ExportPreviewActions(),
                    )
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onRoot().performTouchInput { click(center + Offset(0f, height / 4f)) }
        compose.mainClock.advanceTimeBy(DOUBLE_TAP_WAIT)
        assertEquals(0, underneath)
    }

    @Test
    fun theBaseSampleKeepsTheScreenSharpWhicheverWayItIsHeld() {
        val phone = IntSize(1080, 2400)
        assertEquals(4, screenSample(IntSize(8160, 6120), phone))
        assertEquals(2, screenSample(IntSize(4000, 3000), phone))
        assertEquals(1, screenSample(IntSize(1080, 2400), phone))
    }

    private fun pinch(
        from: Float,
        to: Float,
    ) {
        compose.onRoot().performTouchInput {
            val c = center
            down(0, c - Offset(from, 0f))
            down(1, c + Offset(from, 0f))
            repeat(10) { step ->
                val half = from + (to - from) * (step + 1) / 10f
                moveTo(0, c - Offset(half, 0f))
                moveTo(1, c + Offset(half, 0f))
            }
            up(0)
            up(1)
        }
        compose.waitForIdle()
    }

    private companion object {
        /** Longer than Android's double tap timeout of 300 ms. */
        const val DOUBLE_TAP_WAIT = 400L
    }
}
