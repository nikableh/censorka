package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.get
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.StrokePath
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.squareSweepCovers
import moe.nikableh.censorka.render.AndroidMaskRasterizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.sin

/** The mask and the live drawing give a flat-capped stroke the same shape: a square slid along its points. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class StrokeShapeTest {
    private val imageSize = ImageSize(200, 160)
    private val diagonal = listOf(Point(50f, 50f), Point(90f, 80f), Point(120f, 90f))

    // A curve with points closer together than one pixel and a wobble, as a finger leaves them
    private val curve =
        (0..400).map { i ->
            val t = i / 400.0 * 2.6 + 2.2
            val wobble = if (i % 2 == 0) 0.4 else -0.4
            Point((100 + 60 * cos(t) + wobble).toFloat(), (90 + 60 * sin(t) - wobble).toFloat())
        }

    @Test
    fun theMaskOfAFlatFreehandStrokeIsTheSweptSquare() {
        for (points in listOf(diagonal, curve, listOf(Point(80f, 70f)))) {
            val stroke = LayerShape.Stroke.single(points, 30f, EndCaps.Flat)
            val mask = AndroidMaskRasterizer().rasterize(stroke, 1f, imageSize.width, imageSize.height)!!
            assertSwept(points, 15f) { x, y ->
                if (x - mask.left in 0 until mask.width && y - mask.top in 0 until mask.height) mask.at(x, y) else 0
            }
        }
    }

    @Test
    fun theMaskOfATurnedStampIsTheTurnedSweptSquare() {
        for (points in listOf(diagonal, curve, listOf(Point(80f, 70f)))) {
            val stroke = LayerShape.Stroke(listOf(StrokePath(points, 30f, EndCaps.Flat, stampDegrees = 40f)))
            val mask = AndroidMaskRasterizer().rasterize(stroke, 1f, imageSize.width, imageSize.height)!!
            assertSwept(points, 15f, stampDegrees = 40f) { x, y ->
                if (x - mask.left in 0 until mask.width && y - mask.top in 0 until mask.height) mask.at(x, y) else 0
            }
        }
    }

    @Test
    fun theLiveDrawingOfAFlatFreehandStrokeIsTheSweptSquare() {
        for (points in listOf(diagonal, curve, listOf(Point(80f, 70f)))) {
            val image = ImageBitmap(imageSize.width, imageSize.height)
            CanvasDrawScope().draw(
                Density(1f),
                LayoutDirection.Ltr,
                Canvas(image),
                Size(imageSize.width.toFloat(), imageSize.height.toFloat()),
            ) {
                drawRect(Color.White)
                drawStroke(points, StrokeLook(30f, EndCaps.Flat, StrokePaint.Solid(Color.Black)), Matrix(), imageSize, Matrix())
            }
            val bitmap = image.asAndroidBitmap()
            assertSwept(points, 15f) { x, y -> 255 - android.graphics.Color.red(bitmap[x, y]) }
        }
    }

    @Test
    fun aBarKeepsButtEndsAcrossTheRuler() {
        val bar = LayerShape.Stroke.single(listOf(Point(50f, 50f), Point(130f, 110f)), 30f, EndCaps.Flat, ruler = true)
        val mask = AndroidMaskRasterizer().rasterize(bar, 1f, imageSize.width, imageSize.height)!!
        // The square's corner past the start is left out, the bar's side next to the start is in
        assertEquals(0, mask.at(37, 40))
        assertTrue(mask.at(58, 40) > 240)
        val image = ImageBitmap(imageSize.width, imageSize.height)
        CanvasDrawScope().draw(
            Density(1f),
            LayoutDirection.Ltr,
            Canvas(image),
            Size(imageSize.width.toFloat(), imageSize.height.toFloat()),
        ) {
            drawRect(Color.White)
            drawStroke(
                bar.paths.single().points,
                StrokeLook(30f, EndCaps.Flat, StrokePaint.Solid(Color.Black), ruler = true),
                Matrix(),
                imageSize,
                Matrix(),
            )
        }
        val bitmap = image.asAndroidBitmap()
        assertEquals(255, android.graphics.Color.red(bitmap[37, 40]))
        assertTrue(android.graphics.Color.red(bitmap[58, 40]) < 15)
    }

    @Test
    fun twoPathsOfOneLayerStayTwoLinesInTheMaskAndTheLiveDrawing() {
        val upper = listOf(Point(30f, 40f), Point(170f, 40f))
        val lower = listOf(Point(30f, 120f), Point(170f, 120f))
        for (caps in EndCaps.entries) {
            val stroke = LayerShape.Stroke(listOf(StrokePath(upper, 20f, caps), StrokePath(lower, 20f, caps)))
            val mask = AndroidMaskRasterizer().rasterize(stroke, 1f, imageSize.width, imageSize.height)!!
            val image = ImageBitmap(imageSize.width, imageSize.height)
            CanvasDrawScope().draw(
                Density(1f),
                LayoutDirection.Ltr,
                Canvas(image),
                Size(imageSize.width.toFloat(), imageSize.height.toFloat()),
            ) {
                drawRect(Color.White)
                drawStrokeShape(stroke, StrokePaint.Solid(Color.Black), Matrix(), imageSize, Matrix())
            }
            val bitmap = image.asAndroidBitmap()
            for (on in listOf(Point(100f, 40f), Point(100f, 120f), Point(32f, 44f), Point(168f, 116f))) {
                assertTrue("$caps $on", mask.at(on.x.toInt(), on.y.toInt()) > 240)
                assertTrue("$caps $on", android.graphics.Color.red(bitmap[on.x.toInt(), on.y.toInt()]) < 15)
            }
            // A joined line would run from the upper path's end through the middle to the lower path's start
            for (gap in listOf(Point(100f, 80f), Point(60f, 97f), Point(140f, 63f))) {
                assertEquals("$caps $gap", 0, mask.at(gap.x.toInt(), gap.y.toInt()))
                assertEquals("$caps $gap", 255, android.graphics.Color.red(bitmap[gap.x.toInt(), gap.y.toInt()]))
            }
        }
    }

    /** Pixels whose centres lie a pixel inside the outline `squareSweep` gives are covered, and those a pixel outside are not. */
    private fun assertSwept(
        points: List<Point>,
        half: Float,
        stampDegrees: Float = 0f,
        coverage: (Int, Int) -> Int,
    ) {
        for (y in 0 until imageSize.height) {
            for (x in 0 until imageSize.width) {
                val centre = Point(x + 0.5f, y + 0.5f)
                val value = coverage(x, y)
                if (squareSweepCovers(points, half * 2, centre, -1f, stampDegrees)) assertTrue("($x, $y) has $value", value > 240)
                if (!squareSweepCovers(points, half * 2, centre, 1f, stampDegrees)) assertEquals("($x, $y)", 0, value)
            }
        }
    }
}
