package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.get
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.geometry.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun theTintLeavesASubtractedHoleOut() {
        val parts =
            listOf(
                RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(60f, 60f), 80f, 80f)),
                RegionPart(CombineOp.Add, RegionPrimitive.Rectangle(Point(110f, 110f), 140f, 140f)),
                RegionPart(CombineOp.Subtract, RegionPrimitive.Ellipse(Point(100f, 100f), 80f, 60f)),
            )
        val image = ImageBitmap(200, 200)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(200f, 200f)) {
            drawSelectionOutline(regionPath(parts), Matrix())
        }
        val bitmap = image.asAndroidBitmap()
        assertNotEquals(0, bitmap[40, 40])
        assertEquals(0, bitmap[100, 100])
    }
}
