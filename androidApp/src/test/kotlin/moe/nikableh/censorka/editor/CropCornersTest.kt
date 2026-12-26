package moe.nikableh.censorka.editor

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.get
import androidx.test.core.app.ApplicationProvider
import moe.nikableh.censorka.R
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.PageGrab
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.sourceToOutput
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
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import androidx.compose.ui.geometry.Size as CanvasSize

/** The Corners step of crop, with the four corners of a page in the whole photo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h844dp-xxhdpi")
class CropCornersTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val density = context.resources.displayMetrics.density
    private val size = ImageSize(1200, 1600)
    private val page = PageCorners(Point(300f, 400f), Point(900f, 400f), Point(900f, 1200f), Point(300f, 1200f))
    private val drags = mutableListOf<Pair<PageGrab, Point>>()
    private val clicks = mutableListOf<String>()
    private var crop by mutableStateOf(CropState(CropEdit(size)))

    private fun show(source: CropSource? = null) {
        compose.setContent {
            CensorkaTheme(darkTheme = false) {
                CropContent(
                    crop = crop,
                    source = source,
                    hapticTick = false,
                    actions =
                        CropActions(
                            onCornersClick = { crop = crop.copy(placing = crop.edit.corners ?: PageCorners.whole(size)) },
                            onCornersDrag = { grab, delta ->
                                drags += grab to delta
                                crop = crop.copy(placing = crop.placing?.dragged(grab, delta, size))
                            },
                            onCornersDoneClick = { crop = CropState(crop.edit.withCorners(crop.placing!!)) },
                            onApplyClick = { clicks += "apply" },
                            onCancel = { clicks += "cancel" },
                        ),
                )
            }
        }
        compose.waitForIdle()
    }

    private fun text(id: Int) = context.getString(id)

    /** Where the step shows a photo pixel, at the fit. */
    private fun shown(point: Point): Offset {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithContentDescription(text(R.string.crop_corners_back)).fetchSemanticsNode().boundsInRoot
        val hint = compose.onNodeWithText(text(R.string.crop_corners_hint)).fetchSemanticsNode().boundsInRoot
        val canvas = Rect(0f, bar.bottom + 8 * density, root.width, hint.center.y - 28 * density).deflate(16 * density)
        val oriented = sourceToOutput(point, size, crop.shown.transform.copy(crop = null))
        return CanvasViewState().outputToScreen(Offset(oriented.x, oriented.y), CanvasFit.of(canvas, crop.orientedSize))
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        compose.onRoot().performTouchInput(block)
        compose.waitForIdle()
    }

    private fun drag(
        from: Point,
        to: Point,
    ) {
        val (start, end) = shown(from) to shown(to)
        touch {
            down(start)
            repeat(10) { moveTo(start + (end - start) * ((it + 1) / 10f)) }
            up()
        }
    }

    private fun assertNear(
        expected: Point,
        actual: Point,
    ) = assertTrue("Expected $expected but was $actual", abs(expected.x - actual.x) <= 3f && abs(expected.y - actual.y) <= 3f)

    @Test
    fun theCornersCellOpensTheStepAndLightsUpOnceThePageIsFlat() {
        show()
        compose.onNodeWithText(text(R.string.crop_corners)).assertIsNotSelected().performClick()
        compose.onNodeWithText(text(R.string.crop_corners_hint)).assertExists()
        compose.onNodeWithText(text(R.string.crop_apply)).assertDoesNotExist()
        crop = crop.copy(placing = page)
        compose.waitForIdle()
        compose.onNodeWithText(context.getString(R.string.crop_size, 600, 800)).assertExists()
        compose.onNodeWithText(text(R.string.action_done)).performClick()
        compose.onNodeWithText(text(R.string.crop_corners)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.crop_size, 600, 800)).assertExists()
        assertEquals(emptyList<String>(), clicks)
    }

    @Test
    fun theTurnsAndFlipsSayTheWholeSentenceAndNotTheShortName() {
        show()
        compose.onNodeWithText(text(R.string.crop_turn_left_short)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.crop_turn_left)).assertHasClickAction()
        compose.onNodeWithContentDescription(text(R.string.crop_flip_vertical)).assertHasClickAction()
    }

    @Test
    fun theStepGoesBackWhereCropCancels() {
        show()
        compose.onNodeWithContentDescription(text(R.string.crop_cancel)).assertExists()
        crop = crop.copy(placing = page)
        compose.waitForIdle()
        compose.onNodeWithContentDescription(text(R.string.crop_cancel)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.crop_corners_back)).assertHasClickAction()
    }

    @Test
    fun aCornerGoesWhereTheFingerTakesIt() {
        crop = crop.copy(placing = page)
        show()
        drag(Point(300f, 400f), Point(200f, 250f))
        assertEquals(PageGrab.TopLeft, drags.single().first)
        assertNear(Point(200f, 250f), crop.placing!!.topLeft)
        assertEquals(page.bottomRight, crop.placing!!.bottomRight)
    }

    @Test
    fun aSideMovesBothItsCorners() {
        crop = crop.copy(placing = page)
        show()
        drag(Point(900f, 800f), Point(1050f, 800f))
        assertEquals(PageGrab.Right, drags.single().first)
        assertNear(Point(1050f, 400f), crop.placing!!.topRight)
        assertNear(Point(1050f, 1200f), crop.placing!!.bottomRight)
    }

    @Test
    fun aTurnedAndMirroredPhotoStillDragsInItsOwnPixels() {
        crop = CropState(CropEdit(size).turnedRight().flippedHorizontally(), placing = page)
        show()
        drag(Point(900f, 1200f), Point(1000f, 1400f))
        assertEquals(PageGrab.BottomRight, drags.single().first)
        assertNear(Point(1000f, 1400f), crop.placing!!.bottomRight)
    }

    @Test
    fun aSecondFingerDropsTheDrag() {
        crop = crop.copy(placing = page)
        show()
        val start = shown(page.topLeft)
        touch {
            down(0, start)
            moveBy(0, Offset(40f, 40f))
            down(1, start + Offset(300f, 300f))
            moveBy(1, Offset(20f, 20f))
            up(1)
            up(0)
        }
        assertEquals(emptyList<Pair<PageGrab, Point>>(), drags)
        assertEquals(page, crop.placing)
    }

    @Test
    fun theGlideStartsOnThePhotoAndEndsOnTheFlatPage() {
        fun filled(colour: Color) =
            ImageBitmap(60, 80).also {
                CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), CanvasSize(60f, 80f)) { drawRect(colour) }
            }
        crop = crop.copy(placing = page)
        show(CropSource(filled(Color.Red), filled(Color.Blue), page))
        val centre = shown(Point(600f, 800f))
        // Clear of the thirds, which meet no closer than a sixth of the page from its middle
        val x = centre.x.toInt()
        val y = centre.y.toInt()

        fun pixel() = compose.onRoot().captureToImage().asAndroidBitmap()[x, y]
        val photo = pixel()
        compose.mainClock.autoAdvance = false
        crop = CropState(crop.edit.withCorners(page))
        compose.mainClock.advanceTimeBy(CORNERS_MILLIS / 2L)
        assertEquals("The photo carries the glide", photo, pixel())
        compose.mainClock.advanceTimeBy(CORNERS_MILLIS * 2L)
        assertNotEquals("The page's own render takes over", photo, pixel())
    }
}
