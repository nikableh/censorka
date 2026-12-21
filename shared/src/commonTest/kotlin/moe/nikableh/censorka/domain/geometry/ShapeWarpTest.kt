package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class ShapeWarpTest {
    private val rectangle = RegionPrimitive.Rectangle(Point(100f, 80f), 60f, 40f)

    @Test
    fun movedTurnedAndResizedAreasTakeTheirCornersAlong() {
        val area = region(rectangle)
        assertEquals(Affine.Identity, area.warpTo(area))
        assertClose(Point(107f, 71f), area.warpTo(area.translated(Point(7f, -9f))).map(rectangle.center))
        // The right end goes to the bottom
        val turned = area.warpTo(area.rotated(rectangle.center, 90f))
        assertClose(Point(100f, 110f), turned.map(Point(130f, 80f)), 1e-2f)
        val wider = area.warpTo(region(rectangle.copy(center = Point(130f, 80f), width = 120f)))
        assertClose(Point(70f, 60f), wider.map(Point(70f, 60f)), 1e-2f)
        assertClose(Point(190f, 100f), wider.map(Point(130f, 100f)), 1e-2f)
    }

    @Test
    fun aBarKeepsItsWidthWhileItGrows() {
        fun bar(end: Float) =
            LayerShape.Stroke.single(
                listOf(Point(10f, 50f), Point(end, 50f)),
                20f,
                EndCaps.Flat,
                ruler = true,
                style = RedactionStyle.Solid(),
            )
        val warp = bar(110f).warpTo(bar(210f))
        assertClose(Point(210f, 60f), warp.map(Point(110f, 60f)), 1e-2f)
        assertClose(Point(10f, 40f), warp.map(Point(10f, 40f)), 1e-2f)
    }

    @Test
    fun aLassoThatGainsPointsGoesFromBoxToBox() {
        val lasso = listOf(Point(0f, 0f), Point(10f, 0f), Point(10f, 10f))
        val warp = region(RegionPrimitive.Lasso(lasso)).warpTo(region(RegionPrimitive.Lasso(lasso + Point(0f, 20f))))
        assertClose(Point(10f, 20f), warp.map(Point(10f, 10f)))
    }

    private fun region(primitive: RegionPrimitive) = LayerShape.Region(listOf(RegionPart(CombineOp.Add, primitive)), RedactionStyle.Solid())
}
