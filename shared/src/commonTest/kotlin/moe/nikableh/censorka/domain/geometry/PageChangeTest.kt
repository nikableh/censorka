package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PageChangeTest {
    private val photo = ImageSize(1200, 900)
    private val page = PageCorners(Point(200f, 150f), Point(1000f, 60f), Point(1150f, 860f), Point(60f, 700f))
    private val steep = PageCorners(Point(500f, 100f), Point(700f, 100f), Point(1100f, 850f), Point(100f, 850f))

    private val line = listOf(Point(300f, 650f), Point(500f, 300f), Point(900f, 250f))
    private val shapes: Map<String, LayerShape> =
        mapOf(
            "round stroke" to LayerShape.Stroke.single(line, 60f, EndCaps.Round),
            "flat stroke" to LayerShape.Stroke.single(line, 60f, EndCaps.Flat),
            "turned flat stroke" to LayerShape.Stroke(listOf(StrokePath(line, 60f, EndCaps.Flat, stampDegrees = 30f))),
            "stretched round stroke" to stretched(EndCaps.Round),
            "stretched flat stroke" to stretched(EndCaps.Flat),
            "stroke erased with a stretched brush" to
                LayerShape.Stroke(
                    listOf(
                        StrokePath(line, 90f, EndCaps.Round),
                        StrokePath(
                            listOf(Point(400f, 200f), Point(700f, 500f)),
                            30f,
                            EndCaps.Flat,
                            style = null,
                            stampDegrees = 20f,
                            stretch = Stretch(2f, 50f),
                        ),
                    ),
                ),
            "long stroke" to LayerShape.Stroke.single(listOf(Point(600f, 120f), Point(600f, 840f)), 40f, EndCaps.Round),
            "erased round stroke" to
                LayerShape.Stroke(
                    listOf(
                        StrokePath(line, 90f, EndCaps.Round),
                        StrokePath(listOf(Point(400f, 200f), Point(700f, 500f)), 50f, EndCaps.Round, style = null),
                    ),
                ),
            "stroke erased with flat caps" to
                LayerShape.Stroke(
                    listOf(
                        StrokePath(line, 90f, EndCaps.Flat),
                        StrokePath(listOf(Point(400f, 200f), Point(700f, 500f)), 50f, EndCaps.Flat, style = null, stampDegrees = 20f),
                    ),
                ),
            "rectangle" to region(add(RegionPrimitive.Rectangle(Point(600f, 450f), 300f, 120f, 15f))),
            "ellipse" to region(add(RegionPrimitive.Ellipse(Point(600f, 450f), 300f, 120f, 15f))),
            "ellipse cut from a rectangle" to
                region(
                    add(RegionPrimitive.Rectangle(Point(600f, 450f), 400f, 300f, 0f)),
                    subtract(RegionPrimitive.Ellipse(Point(620f, 450f), 200f, 100f, -30f)),
                ),
        )

    private fun stretched(caps: EndCaps) =
        LayerShape.Stroke(listOf(StrokePath(line, 40f, caps, stampDegrees = 10f, stretch = Stretch(2f, 65f))))

    private fun samples() =
        (5 until photo.width step 10).flatMap { x ->
            (5 until photo.height step 10).map {
                Point(x.toFloat(), it.toFloat())
            }
        }

    @Test
    fun whatWasCoveredStaysCovered() {
        for (corners in listOf(page, steep)) {
            val change = PageChange.between(photo, null, corners)
            val map = corners.toFlat(photo)
            for ((name, shape) in shapes) {
                val flat = assertNotNull(change.apply(shape), name)
                val covered = samples().filter { shape.isHit(it, 0f) && it in corners }
                assertTrue(covered.isNotEmpty(), name)
                covered.forEach { assertTrue(flat.isHit(map.map(it), 0f), "$name uncovers $it on $corners") }
            }
        }
    }

    @Test
    fun aMildPageCoversLittleMore() {
        val change = PageChange.between(photo, null, page)
        val map = page.toFlat(photo)
        for ((name, shape) in shapes) {
            val flat = assertNotNull(change.apply(shape), name)
            val inPage = samples().filter { it in page }
            val before = inPage.count { shape.isHit(it, 0f) }
            val after = inPage.count { flat.isHit(map.map(it), 0f) }
            assertTrue(after <= before * 1.7, "$name went from $before to $after samples")
        }
    }

    @Test
    fun backOnThePhotoItIsStillCovered() {
        for ((name, shape) in shapes) {
            val document = Document(photo).addLayer(shape).first
            val back = document.withCorners(page).withCorners(null)
            samples().filter { it in page && shape.isHit(it, 0f) }.forEach {
                assertTrue(
                    back.layers
                        .single()
                        .shape
                        .isHit(it, 0.01f),
                    "$name uncovers $it",
                )
            }
        }
    }

    @Test
    fun anUprightPageOnlyMovesShapes() {
        val upright = PageCorners(Point(100f, 50f), Point(1000f, 50f), Point(1000f, 850f), Point(100f, 850f))
        val change = PageChange.between(photo, null, upright)
        for ((name, shape) in shapes) assertEquals(shape.translated(Point(-100f, -50f)), change.apply(shape), name)
    }

    @Test
    fun theSameCornersKeepTheDocument() {
        val document = Document(photo).addLayer(shapes.getValue("ellipse")).first.withCorners(page)
        assertSame(document, document.withCorners(page.copy()))
    }

    @Test
    fun aStrokeStaysAStrokeAndSplitsWhereItGrowsMuch() {
        val mild = assertIs<LayerShape.Stroke>(PageChange.between(photo, null, page).apply(shapes.getValue("round stroke")))
        assertEquals(1, mild.paths.size)
        val far = assertIs<LayerShape.Stroke>(PageChange.between(photo, null, steep).apply(shapes.getValue("long stroke")))
        assertTrue(far.paths.size > 1)
        assertTrue(far.paths.first().width > far.paths.last().width * 2)
        far.paths.zipWithNext().forEach { (a, b) -> assertEquals(a.points.last(), b.points.first()) }
    }

    @Test
    fun rectanglesBecomePolygonsThatKeepTheirParts() {
        val shape = shapes.getValue("ellipse cut from a rectangle") as LayerShape.Region
        val flat = assertIs<LayerShape.Region>(PageChange.between(photo, null, page).apply(shape))
        assertEquals(shape.parts.map(RegionPart::op), flat.parts.map(RegionPart::op))
        assertEquals(4, assertIs<RegionPrimitive.Polygon>(flat.parts[0].primitive).points.size)
        assertEquals(CombineOp.Subtract, flat.parts[1].op)
        assertIs<RegionPrimitive.Lasso>(flat.parts[1].primitive)
    }

    @Test
    fun whatLiesPastTheHorizonIsCutAndTheRestStays() {
        // The sides of this page meet above it inside the photo, and nothing past that line has a place on the page
        val tall = PageCorners(Point(500f, 500f), Point(700f, 500f), Point(1000f, 880f), Point(200f, 880f))
        val document =
            Document(photo)
                .addLayer(region(add(rectangle(550f, 10f, 650f, 60f))))
                .first
                .addLayer(region(add(rectangle(550f, 10f, 650f, 700f))))
                .first
        val flat = document.withCorners(tall)
        val kept = flat.layers.single()
        assertEquals(document.layers.last().id, kept.id)
        assertTrue(kept.shape.isHit(tall.toFlat(photo).map(Point(600f, 690f)), 0f))
        assertTrue(kept.shape.isHit(tall.toFlat(photo).map(Point(600f, 510f)), 0f))
        val bounds = assertNotNull(kept.shape.bounds())
        assertTrue(listOf(bounds.left, bounds.top, bounds.right, bounds.bottom).all { it.isFinite() })
    }

    private operator fun PageCorners.contains(point: Point): Boolean = RegionPrimitive.Polygon(points).contains(point)
}
