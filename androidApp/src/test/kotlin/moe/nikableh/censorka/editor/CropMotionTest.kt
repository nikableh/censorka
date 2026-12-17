package moe.nikableh.censorka.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import moe.nikableh.censorka.domain.geometry.CropEdit
import moe.nikableh.censorka.domain.geometry.ImageSize
import moe.nikableh.censorka.domain.geometry.Point
import moe.nikableh.censorka.domain.geometry.sourceToOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A turn or flip starts with the image where it stood and ends exactly where the session puts it. */
class CropMotionTest {
    private val size = ImageSize(1200, 900)
    private val area = Rect(16f, 16f, 1064f, 1400f)
    private val samples = listOf(Point(0f, 0f), Point(300f, 450f), Point(1199f, 20f), Point(611f, 899f))
    private val start = CropEdit(size).straightened(6.5f).flippedHorizontally().turnedRight()

    private fun screen(
        edit: CropEdit,
        point: Point,
    ): Offset {
        val oriented = sourceToOutput(point, size, edit.transform.copy(crop = null))
        return CropFit.of(area, edit.orientedSize).toScreen(Offset(oriented.x, oriented.y))
    }

    private fun assertNear(
        expected: Offset,
        actual: Offset,
    ) = assertTrue("Expected $expected but was $actual", (expected - actual).getDistance() < 0.01f)

    @Test
    fun aTurnOrFlipStartsWhereTheImageStood() {
        for (change in listOf(CropEdit::turnedRight, CropEdit::turnedLeft, CropEdit::flippedHorizontally, CropEdit::flippedVertically)) {
            val after = change(start)
            val motion = turnOrFlipMotion(ImageMotion.Rest, start, after, area)!!
            for (point in samples) assertNear(screen(start, point), motion.apply(screen(after, point), area.center))
        }
    }

    @Test
    fun theEndIsTheSessionAsItIs() {
        val motion = turnOrFlipMotion(ImageMotion.Rest, start, start.turnedLeft(), area)!!
        val end = motion.remaining(1f)
        assertEquals(ImageMotion.Rest, end)
        for (point in samples) assertEquals(screen(start, point), end.apply(screen(start, point), area.center))
    }

    @Test
    fun aTurnInTheMiddleOfAFlipStartsWhereTheImageIs() {
        val flipped = start.flippedVertically()
        val halfway = turnOrFlipMotion(ImageMotion.Rest, start, flipped, area)!!.remaining(0.3f)
        val turned = flipped.turnedRight()
        val motion = turnOrFlipMotion(halfway, flipped, turned, area)!!
        for (point in samples) {
            assertNear(halfway.apply(screen(flipped, point), area.center), motion.apply(screen(turned, point), area.center))
        }
    }

    @Test
    fun otherChangesDoNotAnimate() {
        assertNull(turnOrFlipMotion(ImageMotion.Rest, start, start.reset(), area))
        assertNull(turnOrFlipMotion(ImageMotion.Rest, start, start.straightened(2f), area))
        assertNull(turnOrFlipMotion(ImageMotion.Rest, start, start.turnedRight().turnedRight(), area))
    }

    @Test
    fun resetEndsARunningTurn() {
        val motion = CropMotion()
        motion.area = area
        motion.follow(start, animate = true)
        motion.follow(start.turnedRight(), animate = true)
        assertEquals(0f, motion.progress.value)
        assertEquals(0f, motion.frameAlpha())
        motion.follow(start.turnedRight().straightened(1f), animate = true)
        assertEquals(0f, motion.progress.value)
        motion.follow(CropEdit(size), animate = true)
        assertEquals(ImageMotion.Rest, motion.current())
        assertEquals(1f, motion.frameAlpha())
    }

    @Test
    fun withAnimationsOffATurnDoesNotMoveAtAll() {
        val motion = CropMotion()
        motion.area = area
        motion.follow(start, animate = false)
        motion.follow(start.turnedRight(), animate = false)
        assertEquals(ImageMotion.Rest, motion.current())
        assertEquals(1f, motion.frameAlpha())
        motion.follow(start.turnedRight().turnedRight(), animate = true)
        motion.follow(start.turnedRight().turnedRight().flippedVertically(), animate = false)
        assertEquals(ImageMotion.Rest, motion.current())
    }
}
