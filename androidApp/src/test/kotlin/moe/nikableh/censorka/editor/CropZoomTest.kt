package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.CropGrab
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.cropSideHandle
import moe.nikableh.censorka.theme.CensorkaTheme
import moe.nikableh.censorka.ui.editor.CropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt
import moe.nikableh.censorka.domain.geometry.Rect as CropRect

/** Zoom and pan of the crop view, and frame drags in it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class CropZoomTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val density = context.resources.displayMetrics.density
    private val size = ImageSize(1200, 1600)
    private val inset = CropRect(300f, 400f, 900f, 1200f)
    private val view = CanvasViewState(minZoom = 1f)
    private val drags = mutableListOf<Pair<CropGrab, Point>>()
    private var crop by mutableStateOf(CropState(CropEdit(size)))

    private fun edit(change: CropEdit.() -> CropEdit) {
        crop = CropState(crop.edit.change())
    }

    private fun show(frame: CropRect? = null) {
        if (frame != null) crop = CropState(CropEdit(size, frame = frame))
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CropContent(
                    crop = crop,
                    imageSize = size,
                    source = null,
                    hapticTick = true,
                    view = view,
                    actions =
                        CropActions(
                            onDrag = { grab, delta ->
                                drags += grab to delta
                                edit { dragged(grab, delta) }
                            },
                            onTurnRightClick = { edit { turnedRight() } },
                            onStraightenChange = { edit { straightened(it) } },
                            onAspectSelect = { edit { withAspect(it) } },
                            onResetClick = { edit { reset() } },
                        ),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)

    /** The crop canvas in root pixels, from under the bar to over the panel. */
    private val canvas: Rect
        get() {
            val bar = compose.onNodeWithContentDescription(text(R.string.crop_cancel)).fetchSemanticsNode().boundsInRoot
            val angle = compose.onNodeWithText("\u00b0", substring = true).fetchSemanticsNode().boundsInRoot
            val width =
                compose
                    .onRoot()
                    .fetchSemanticsNode()
                    .boundsInRoot.width
            return Rect(0f, bar.bottom + 8 * density, width, angle.center.y - 38 * density)
        }

    private val fit get() = CanvasFit.of(canvas.deflate(16 * density), crop.orientedSize)

    /** The frame in root pixels. */
    private val frame get() = view.cropToScreen(crop.rect, fit)

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        compose.onRoot().performTouchInput(block)
        compose.waitForIdle()
    }

    private fun TouchInjectionScope.pinchOut(
        at: Offset,
        spread: Float,
    ) {
        down(0, at - Offset(60f, 0f))
        down(1, at + Offset(60f, 0f))
        repeat(10) {
            updatePointerBy(0, Offset(-spread / 10, 0f))
            updatePointerBy(1, Offset(spread / 10, 0f))
            move()
        }
        up(0)
        up(1)
    }

    /** Zooms onto the top left corner of the image, so most of the frame is off the screen. */
    private fun zoomOntoTheCorner() {
        view.transformBy(frame.topLeft - fit.centre, Offset.Zero, zoomChange = 4f, rotationChange = 0f)
        compose.waitForIdle()
    }

    @Test
    fun aPinchZoomsAndEditsNothing() {
        show()
        val at = canvas.center + Offset(30f, 40f)
        val before = view.screenToOutput(at, fit)
        touch { pinchOut(at, spread = 60f) }
        assertEquals(2f, view.zoom, 0.02f)
        assertEquals(0f, view.rotationDegrees)
        assertTrue((view.screenToOutput(at, fit) - before).getDistance() < 1f)
        assertTrue(drags.isEmpty())
        compose.onNodeWithText("200%").assertExists()

        compose.onNodeWithContentDescription(text(R.string.editor_reset_view)).performClick()
        compose.waitForIdle()
        assertTrue(view.isReset)
    }

    @Test
    fun theFitIsTheSmallestZoomAndStaysCentred() {
        show()
        val at = canvas.center
        touch {
            down(0, at - Offset(200f, 0f))
            down(1, at + Offset(200f, 0f))
            repeat(10) {
                updatePointerBy(0, Offset(20f, 30f))
                updatePointerBy(1, Offset(-10f, 30f))
                move()
            }
            up(0)
            up(1)
        }
        assertTrue(view.isReset)
    }

    @Test
    fun aSideDragsFromAnywhereAndByImagePixels() {
        show(inset)
        val away = Offset(frame.left - 10f, frame.top + frame.height * 0.2f)
        val scale = fit.fitScale
        touch {
            down(0, away)
            repeat(5) { moveBy(0, Offset(-10f, 0f)) }
            up(0)
        }
        assertEquals(CropGrab.Left, drags.single().first)
        assertEquals(-50f / scale, drags.single().second.x, 0.1f)
        assertEquals(inset.copy(left = crop.rect.left), crop.rect)
    }

    @Test
    fun aSideWithItsMiddleOffScreenDragsByItsHandle() {
        show()
        zoomOntoTheCorner()
        val shown = canvas
        assertTrue(frame.center.y > shown.bottom)
        val handle = cropSideHandle(frame.top, frame.bottom, shown.top, shown.bottom, 24 * density, 0f)!!.start
        val left = frame.left
        val scale = view.screenScale(fit)
        touch {
            down(0, Offset(left, handle))
            repeat(6) { moveBy(0, Offset(20f, 0f)) }
            up(0)
        }
        assertEquals(CropGrab.Left, drags.single().first)
        assertEquals((120f / scale).roundToInt().toFloat(), crop.rect.left)
        assertEquals(CropRect(crop.rect.left, 0f, 1200f, 1600f), crop.rect)
        assertEquals(left + 120f, frame.left, scale / 2 + 0.5f)
    }

    @Test
    fun aSecondFingerDropsTheDragAndZooms() {
        show(inset)
        val side = Offset(frame.left, frame.center.y)
        touch {
            down(0, side)
            repeat(5) { moveBy(0, Offset(20f, 0f)) }
            down(1, side + Offset(300f, 0f))
            repeat(5) { moveBy(1, Offset(30f, 0f)) }
        }
        assertTrue(view.zoom > 1.2f)
        // The finger left after a pinch neither drags nor pans
        val zoom = view.zoom
        val pan = view.pan
        touch {
            up(1)
            repeat(5) { moveBy(0, Offset(20f, 20f)) }
            up(0)
        }
        assertTrue(drags.isEmpty())
        assertEquals(inset, crop.rect)
        assertEquals(zoom, view.zoom)
        assertEquals(pan, view.pan)
    }

    @Test
    fun oneFingerOutsideTheFramePansAndOneInsideMovesIt() {
        show(inset)
        touch { pinchOut(canvas.center, spread = 30f) }
        val before = view.pan
        val outside = Offset(canvas.right - 60f, canvas.center.y)
        assertTrue(frame.right + 24 * density < outside.x)
        touch {
            down(0, outside)
            repeat(10) { moveBy(0, Offset(-20f, 10f)) }
            up(0)
        }
        assertTrue(view.pan.x < before.x - 100f)
        assertTrue(drags.isEmpty())

        touch {
            down(0, frame.center)
            repeat(5) { moveBy(0, Offset(10f, 0f)) }
            up(0)
        }
        assertEquals(CropGrab.Move, drags.single().first)
        assertEquals((50f / view.screenScale(fit)).roundToInt().toFloat(), crop.rect.left - inset.left)
    }

    @Test
    fun thePanStopsWithTheImagesEdgeInTheMiddle() {
        show(inset)
        touch { pinchOut(canvas.center, spread = 180f) }
        touch {
            down(0, canvas.center - Offset(60f, 0f))
            down(1, canvas.center + Offset(60f, 0f))
            repeat(40) {
                updatePointerBy(0, Offset(100f, 0f))
                updatePointerBy(1, Offset(100f, 0f))
                move()
            }
            up(0)
            up(1)
        }
        assertEquals(canvas.center.x, view.outputToScreen(Offset.Zero, fit).x, 1f)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theWheelZoomsAboutThePointer() {
        show()
        val at = canvas.center + Offset(100f, 50f)
        val before = view.screenToOutput(at, fit)
        compose.onRoot().performMouseInput {
            moveTo(at)
            repeat(4) { scroll(-1f) }
        }
        compose.waitForIdle()
        assertEquals(2f, view.zoom, 0.02f)
        assertTrue((view.screenToOutput(at, fit) - before).getDistance() < 1f)
        compose.onRoot().performMouseInput { repeat(10) { scroll(1f) } }
        compose.waitForIdle()
        assertEquals(1f, view.zoom)
    }

    @Test
    fun aTurnARatioAndResetShowTheWholeImageAndStraightenKeepsTheView() {
        show()
        zoomOntoTheCorner()
        edit { straightened(2f) }
        compose.waitForIdle()
        assertNotEquals(1f, view.zoom)
        val clicks =
            listOf(
                { compose.onNodeWithContentDescription(text(R.string.crop_turn_right)).performClick() },
                { compose.onNodeWithText(text(R.string.aspect_one_one)).performClick() },
                { compose.onNodeWithText(text(R.string.crop_reset)).performClick() },
            )
        for (click in clicks) {
            edit { reset() }
            compose.waitForIdle()
            view.reset()
            zoomOntoTheCorner()
            click()
            compose.waitForIdle()
            assertTrue(view.isReset)
        }
        assertEquals(AspectPreset.Free, crop.edit.aspect)
    }
}
