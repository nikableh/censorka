package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.mergedWith
import moe.nikableh.censorka.domain.document.withStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StrengthPickTest {
    private val soft = RedactionStyle.Blur(0.3712345f)
    private val hard = RedactionStyle.Pixelate(0.8f)
    private val solid = RedactionStyle.Solid()
    private val square = region(add(rectangle(0f, 0f, 100f, 100f)))

    private fun document(
        vararg shapes: LayerShape,
        transform: ImageTransform = ImageTransform(),
        hidden: Set<Int> = emptySet(),
    ): Document =
        Document(
            ImageSize(1000, 1000),
            transform = transform,
            layers = shapes.mapIndexed { index, shape -> testLayer(index + 1L, shape, hidden = index in hidden) },
        )

    private fun line(
        style: RedactionStyle,
        y: Float,
    ) = stroke(Point(0f, y), Point(100f, y)).withStyle(style) as LayerShape.Stroke

    private fun Document.at(
        x: Float,
        y: Float,
        slop: Float = 0f,
    ) = strengthAt(this, Point(x, y), slop)

    @Test
    fun aMarkGivesItsKindAndTheStrengthItWasMadeWith() {
        assertEquals(soft, document(square.withStyle(soft)).at(50f, 50f))
        assertEquals(hard, document(square.withStyle(hard)).at(50f, 50f))
        assertNull(document(square.withStyle(solid)).at(50f, 50f))
        assertNull(document(square.withStyle(RedactionStyle.SmartFill)).at(50f, 50f))
        assertNull(document(square.withStyle(soft)).at(150f, 50f))
    }

    @Test
    fun theTopmostMarkThatShowsDecides() {
        assertEquals(hard, document(square.withStyle(soft), square.withStyle(hard)).at(50f, 50f))
        assertEquals(soft, document(square.withStyle(soft), square.withStyle(hard), hidden = setOf(1)).at(50f, 50f))
        assertNull(document(square.withStyle(soft), square.withStyle(solid)).at(50f, 50f))
    }

    @Test
    fun eachStrokeOfALayerHasItsOwnStrength() {
        val mixed = line(soft, 20f).let { it.copy(paths = it.paths + line(hard, 60f).paths + line(solid, 90f).paths) }
        val document = document(mixed)
        assertEquals(soft, document.at(50f, 20f))
        assertEquals(hard, document.at(50f, 60f))
        assertNull(document.at(50f, 90f))
    }

    @Test
    fun anErasedPartGivesWhatShowsUnderIt() {
        val erased = line(hard, 20f).then(eraser(Point(50f, 20f), width = 30f))
        assertNull(document(erased).at(50f, 20f))
        assertEquals(soft, document(square.withStyle(soft), erased).at(50f, 20f))
        assertEquals(hard, document(square.withStyle(soft), erased).at(90f, 20f))
    }

    @Test
    fun aMergedLayerGivesTheStrengthOfEachPart() {
        val merged = square.withStyle(soft).mergedWith(line(hard, 50f))
        val document = document(merged.then(eraser(Point(20f, 50f), width = 20f)))
        assertEquals(hard, document.at(60f, 50f))
        assertEquals(soft, document.at(60f, 80f))
        assertNull(document.at(20f, 50f))
    }

    @Test
    fun aFingerBesideAThinMarkTakesItUnlessItLiesOnAnother() {
        val thin = line(hard, 50f)
        assertEquals(hard, document(thin).at(50f, 60f, slop = 8f))
        assertNull(document(thin).at(50f, 70f, slop = 8f))
        // The finger is on the solid square, so the stroke beside it does not count
        assertNull(document(region(add(rectangle(0f, 56f, 100f, 100f))).withStyle(solid), thin).at(50f, 60f, slop = 8f))
    }

    @Test
    fun aMarkCutAwayByTheCropGivesNothing() {
        val crop = ImageTransform(crop = Rect(500f, 0f, 1000f, 1000f))
        val document = document(square.withStyle(soft), transform = crop)
        assertNull(document.at(50f, 50f))
        assertFalse(hasStrengthToPick(document))
        assertTrue(hasStrengthToPick(document(square.withStyle(soft))))
    }

    @Test
    fun thereIsAStrengthToPickWhileABlurOrPixelateShows() {
        assertFalse(hasStrengthToPick(document()))
        assertFalse(hasStrengthToPick(document(square.withStyle(solid))))
        assertFalse(hasStrengthToPick(document(square.withStyle(hard), hidden = setOf(0))))
        assertTrue(hasStrengthToPick(document(line(solid, 20f).let { it.copy(paths = it.paths + line(hard, 60f).paths) })))
        assertFalse(hasStrengthToPick(document(line(hard, 20f).then(eraser(Point(-20f, 20f), Point(120f, 20f), width = 60f)))))
    }
}
