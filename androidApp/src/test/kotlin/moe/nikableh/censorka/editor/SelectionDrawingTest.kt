package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.get
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class SelectionDrawingTest {
    @Test
    fun aLiveAreaFillsInItsColourAndStopsAtTheImageEdge() {
        val image = ImageBitmap(200, 200)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(200f, 200f)) {
            val area = RegionPrimitive.Rectangle(Point(100f, 100f), 100f, 100f)
            drawLiveArea(area, StrokePaint.Solid(Color.Red), Matrix(), ImageSize(120, 120), Matrix())
        }
        val bitmap = image.asAndroidBitmap()
        assertEquals(0, bitmap[40, 40])
        assertEquals(Color.Red.toArgb(), bitmap[100, 100])
        assertEquals(0, bitmap[140, 140])
    }
}
