package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.geometry.EditReach
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.LayerTransform
import moe.nikableh.censorka.domain.geometry.PageCorners
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.grow
import moe.nikableh.censorka.domain.geometry.hasStrengthToPick
import moe.nikableh.censorka.domain.geometry.hitTest
import moe.nikableh.censorka.domain.geometry.placedImage
import moe.nikableh.censorka.domain.geometry.strengthAt
import moe.nikableh.censorka.domain.geometry.transformed
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImageLayerTest {
    private val document = Document(ImageSize(1200, 900))
    private val stroke =
        LayerShape.Stroke.single(
            listOf(Point(500f, 450f), Point(700f, 450f)),
            40f,
            EndCaps.Round,
            RedactionStyle.Blur(0.4f),
        )
    private val image = document.placedImage(ImageId("a"), ImageSize(400, 200))

    @Test
    fun imagesHaveNumbersOfTheirOwn() {
        val (one, first) = document.addLayer(stroke).first.addLayer(image)
        assertEquals(LayerRef(LayerKind.Image, 1, null), first.ref)
        val (two, second) = assertNotNull(one.duplicate(first.id))
        assertEquals(2, second.number)
        assertEquals(image, second.shape)
        assertEquals(listOf(2, 1, 3), listOf(two.nextStrokeNumber, two.nextRegionNumber, two.nextImageNumber))
    }

    @Test
    fun theBrushEraserAndMergeDownRefuseImages() {
        val (below, imageLayer) = document.addLayer(image)
        val (both, strokeLayer) = below.addLayer(stroke)
        val onImage = CurrentLayer.Existing(imageLayer.id)
        assertEquals(PaintTarget.Refused(UnavailableReason.LayerIsAnImage), both.paintTarget(onImage))
        assertEquals(UnavailableReason.OnlyStrokesErase, both.eraseRefusal(onImage))
        assertEquals(UnavailableReason.ImagesDoNotMerge, both.mergeRefusal(CurrentLayer.Existing(strokeLayer.id)))
        assertNull(both.mergeDown(strokeLayer.id))
        val (above, top) = document.addLayer(stroke).first.addLayer(image)
        assertEquals(UnavailableReason.ImagesDoNotMerge, above.mergeRefusal(CurrentLayer.Existing(top.id)))
        assertNull(above.mergeDown(top.id))
    }

    @Test
    fun aNewImageGoesJustAboveTheCurrentLayer() {
        val (one, first) = document.addLayer(stroke)
        val two = one.addLayer(stroke).first
        val drawn = assertNotNull(two.draw(image, CurrentLayer.Existing(first.id)))
        assertEquals(listOf(LayerKind.Stroke, LayerKind.Image, LayerKind.Stroke), drawn.document.layers.map { it.kind })
    }

    @Test
    fun sizeKeepsTheProportions() {
        val grown = image.grow(10f)
        val frame = assertIs<LayerShape.Image>(grown.value).frame
        assertEquals(420f, frame.width, 0.01f)
        assertEquals(210f, frame.height, 0.01f)
        assertEquals(EditReach.Full, grown.reach)

        val least = image.grow(-1000f)
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), least.reach)
        val small = assertIs<LayerShape.Image>(least.value)
        assertEquals(1f, small.frame.height, 0.01f)
        assertEquals(2f, small.frame.width, 0.01f)
        assertEquals(EditReach.None(UnavailableReason.LayerAtMinimumSize), small.grow(-1f).reach)
    }

    @Test
    fun aTurnAndAPinchChangeOnlyTheFrame() {
        val changed = image.transformed(LayerTransform(delta = Point(30f, -20f), scale = 0.5f, degrees = 25f))
        val frame = assertIs<LayerShape.Image>(changed).frame
        assertEquals(image.copy(frame = frame), changed)
        assertEquals(image.frame.center + Point(30f, -20f), frame.center)
        assertEquals(listOf(200f, 100f, 25f), listOf(frame.width, frame.height, frame.rotationDegrees))
    }

    @Test
    fun aTapHitsTheImageAndNoStrengthShowsThroughIt() {
        val (below, blur) = document.addLayer(stroke)
        val at = Point(600f, 450f)
        assertEquals(RedactionStyle.Blur(0.4f), strengthAt(below, at, 0f))
        val (both, layer) = below.addLayer(image)
        assertEquals(layer.id, hitTest(both, at, 0f))
        assertEquals(blur.id, hitTest(both.updateLayer(layer.id) { it.copy(hidden = true) }, at, 0f))
        assertNull(strengthAt(both, at, 0f))
        assertTrue(hasStrengthToPick(both))
        assertTrue(!hasStrengthToPick(document.addLayer(image).first))
    }

    @Test
    fun aNewPageTakesTheImageWithItAndKeepsItsProportions() {
        val (with, layer) = document.addLayer(image)
        val corners = PageCorners(Point(200f, 150f), Point(1000f, 60f), Point(1150f, 860f), Point(60f, 700f))
        val flat = with.withCorners(corners)
        val frame = assertIs<LayerShape.Image>(flat.layer(layer.id)!!.shape).frame
        assertEquals(2f, frame.width / frame.height, 0.001f)
        assertTrue(abs(frame.rotationDegrees) in 0.5f..20f, "Turned ${frame.rotationDegrees}")
        val back = assertIs<LayerShape.Image>(flat.withCorners(null).layer(layer.id)!!.shape).frame
        assertTrue(hypot(back.center.x - image.frame.center.x, back.center.y - image.frame.center.y) < 1f)
        assertEquals(image.frame.width, back.width, image.frame.width * 0.05f)
    }
}
