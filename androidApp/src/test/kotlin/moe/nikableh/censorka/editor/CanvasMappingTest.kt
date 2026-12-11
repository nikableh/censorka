package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.outputSize
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import moe.nikableh.censorka.render.outputMatrix
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import moe.nikableh.censorka.domain.geometry.Rect as ImageRect

/** The preview bitmap and the touch mapping both follow TransformMapping. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class CanvasMappingTest {
    private val size = ImageSize(1200, 900)
    private val transforms =
        listOf(
            ImageTransform(),
            ImageTransform(quarterTurns = 1, flipHorizontal = true),
            ImageTransform(straightenDegrees = 7f, crop = ImageRect(100f, 80f, 900f, 680f), aspect = AspectPreset.FourThree),
            ImageTransform(quarterTurns = 3, flipVertical = true, straightenDegrees = -12f),
        )
    private val samples = listOf(Point(0f, 0f), Point(300f, 450f), Point(1199f, 20f), Point(611f, 899f))

    @Test
    fun outputMatrixAgreesWithSourceToOutput() {
        val bitmapWidth = 400
        val bitmapHeight = 300
        val scale = bitmapWidth / size.width.toFloat()
        for (transform in transforms) {
            val matrix = outputMatrix(size, transform, bitmapWidth, bitmapHeight)
            for (point in samples) {
                val mapped = floatArrayOf(point.x * scale, point.y * scale).also(matrix::mapPoints)
                val expected = sourceToOutput(point, size, transform)
                assertEquals("$transform $point x", expected.x * scale, mapped[0], 0.01f)
                assertEquals("$transform $point y", expected.y * scale, mapped[1], 0.01f)
            }
        }
    }

    @Test
    fun screenToSourceUndoesTheView() {
        for (transform in transforms) {
            val output = outputSize(size, transform)
            val fit = CanvasFit.of(Rect(24f, 300f, 1146f, 1950f), output)
            val view = CanvasViewState()
            view.transformBy(Offset(80f, -40f), Offset(35f, 60f), zoomChange = 2.5f, rotationChange = 33f)
            for (point in samples) {
                val outputPoint = sourceToOutput(point, size, transform)
                val screen = view.outputToScreen(Offset(outputPoint.x, outputPoint.y), fit)
                val back = view.screenToSource(screen, fit, size, transform)
                assertEquals("$transform $point x", point.x, back.x, 0.05f)
                assertEquals("$transform $point y", point.y, back.y, 0.05f)
            }
        }
    }

    @Test
    fun resetViewFitsTheOutputInTheArea() {
        val fit = CanvasFit.of(Rect(0f, 100f, 1000f, 1100f), ImageSize(2000, 1000))
        val view = CanvasViewState()
        assertEquals(Offset(0f, 350f), view.outputToScreen(Offset(0f, 0f), fit))
        assertEquals(Offset(1000f, 850f), view.outputToScreen(Offset(2000f, 1000f), fit))
    }
}
