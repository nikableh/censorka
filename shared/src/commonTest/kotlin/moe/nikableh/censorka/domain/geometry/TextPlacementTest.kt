package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.TextAlignment
import moe.nikableh.censorka.domain.document.TextLook
import moe.nikableh.censorka.domain.render.FakeTextPainter
import kotlin.test.Test
import kotlin.test.assertEquals

class TextPlacementTest {
    private val photo = ImageSize(400, 300)

    private fun placed(
        words: String,
        look: TextLook = TextLook(),
        transform: ImageTransform = ImageTransform(),
    ) = Document(photo, transform).placedText(words, look, 20f, FakeTextPainter.measure(words, look), Point(200f, 150f))

    private fun LayerShape.Text.typed(words: String) = retyped(words, FakeTextPainter.measure(words, look))

    /** Where the corner of the box that shows at the top left lies in the output. */
    private fun LayerShape.Text.shownTopLeft(transform: ImageTransform): Point {
        val half = Point(frame.width / 2, frame.height / 2)
        val all =
            listOf(Point(-half.x, -half.y), Point(half.x, -half.y), Point(half.x, half.y), Point(-half.x, half.y))
                .map { sourceToOutput(frame.center + it.turned(frame.rotationDegrees), photo, transform) }
        return Point(all.minOf { it.x }, all.minOf { it.y })
    }

    @Test
    fun theFirstLineAndTheAlignedEdgeStay() {
        val transforms =
            listOf(
                ImageTransform(),
                ImageTransform(quarterTurns = 1),
                ImageTransform(flipHorizontal = true),
                ImageTransform(quarterTurns = 3, flipVertical = true),
            )
        for (transform in transforms) {
            val left = placed("ab", TextLook(alignment = TextAlignment.Left), transform)
            val longer = left.typed("abcdef\ngh")
            assertClose(left.shownTopLeft(transform), longer.shownTopLeft(transform), "$transform")
            assertEquals(60f, longer.frame.width)
            assertEquals(50f, longer.frame.height)
        }
    }

    @Test
    fun aCentredTextGrowsBothWaysAndARightOneToTheLeft() {
        assertEquals(
            200f,
            placed("ab")
                .typed("abcdef")
                .frame.center.x,
        )
        val right = placed("ab", TextLook(alignment = TextAlignment.Right))
        val longer = right.typed("abcdef")
        assertEquals(right.frame.center.x + right.frame.width / 2, longer.frame.center.x + longer.frame.width / 2)
    }

    @Test
    fun aStretchedTextKeepsItsStretchAsItIsTypedAndRestyled() {
        val text = placed("ab")
        val wide = text.stretched(text.frame.center, Stretch(3f, text.frame.rotationDegrees)) as LayerShape.Text
        assertEquals(20f to 3f, wide.size to wide.stretch)
        assertEquals(text.box, wide.box)
        val longer = wide.typed("abcd")
        assertEquals(3f, longer.stretch)
        assertEquals(FakeTextPainter.measure("abcd", wide.look), longer.box)
        assertEquals(text.box, wide.restyled(wide.look, 40f, wide.box).box)
        val low = text.stretched(text.frame.center, Stretch(0.5f, text.frame.rotationDegrees + 90f)) as LayerShape.Text
        assertEquals(10f to 2f, low.size to low.stretch)
        assertEquals(wide.stretch, (wide.scaled(text.frame.center, 1.37f) as LayerShape.Text).stretch)
    }

    @Test
    fun aCornerDragScalesTheLetters() {
        val text = placed("abcd")
        val larger = text.framedBy(text.frame.copy(width = text.frame.width * 2, height = text.frame.height * 2))
        assertEquals(40f, larger.size)
        assertEquals("abcd", larger.words)
    }

    private fun assertClose(
        expected: Point,
        actual: Point,
        message: String,
    ) = assertEquals(0f, expected.distanceTo(actual), 0.01f, message)
}
