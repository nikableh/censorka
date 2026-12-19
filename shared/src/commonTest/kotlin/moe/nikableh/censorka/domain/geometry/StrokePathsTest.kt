package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A stroke layer of two separate paths, which every stroke function treats as two lines, never one joined line. */
class StrokePathsTest {
    private val upper = listOf(Point(0f, 0f), Point(100f, 0f))
    private val lower = listOf(Point(0f, 100f), Point(100f, 100f))
    private val twoPaths = LayerShape.Stroke(listOf(upper, lower), 10f, EndCaps.Round)

    @Test
    fun boundsCoverBothPaths() {
        assertEquals(Rect(-5f, -5f, 105f, 105f), twoPaths.bounds())
    }

    @Test
    fun theGapBetweenPathsIsNoHit() {
        assertTrue(twoPaths.isHit(Point(50f, 0f), slop = 0f))
        assertTrue(twoPaths.isHit(Point(50f, 100f), slop = 0f))
        // A joined line would run from the end of the upper path to the start of the lower one
        assertFalse(twoPaths.isHit(Point(50f, 50f), slop = 0f))
    }

    @Test
    fun flatCapsSweepEachPathOnItsOwn() {
        val flat = twoPaths.copy(caps = EndCaps.Flat)
        assertTrue(flat.isHit(Point(103f, 0f), slop = 0f))
        assertFalse(flat.isHit(Point(50f, 50f), slop = 0f))
        assertEquals(Rect(-5f, -5f, 105f, 105f), flat.strokeBox { it })
    }

    @Test
    fun aMoveTakesEveryPathAndIsFoundAgain() {
        val moved = twoPaths.translated(Point(3f, 4f))
        assertEquals(listOf(Point(3f, 4f), Point(103f, 4f)), moved.paths[0])
        assertEquals(listOf(Point(3f, 104f), Point(103f, 104f)), moved.paths[1])
        assertEquals(Point(3f, 4f), twoPaths.translationTo(moved))
        val oneMoved = twoPaths.copy(paths = listOf(upper, lower.map { it + Point(3f, 4f) }))
        assertNull(twoPaths.translationTo(oneMoved))
    }

    @Test
    fun growMovesTheEndsOfEveryPathAndShrinkCutsEach() {
        val grown = twoPaths.grow(2f)
        assertEquals(EditReach.Full, grown.reach)
        val stroke = grown.value as LayerShape.Stroke
        assertEquals(14f, stroke.width)
        assertEquals(listOf(Point(-2f, 0f), Point(102f, 0f)), stroke.paths[0])
        assertEquals(listOf(Point(-2f, 100f), Point(102f, 100f)), stroke.paths[1])

        val short = twoPaths.copy(paths = listOf(upper, listOf(Point(0f, 100f), Point(2f, 100f))))
        val shrunk = short.grow(-2f)
        assertEquals(EditReach.Partial(UnavailableReason.LayerAtMinimumSize), shrunk.reach)
        assertEquals(listOf(Point(2f, 0f), Point(98f, 0f)), (shrunk.value as LayerShape.Stroke).paths[0])
    }

    @Test
    fun theEndsOfEveryPathAreSnapTargetsButNotTheGap() {
        val (document, _) = Document(ImageSize(400, 300)).addLayer(twoPaths, RedactionStyle.Solid())
        val targets = snapTargets(document, exclude = null)
        assertEquals(setOf(Point(0f, 0f), Point(100f, 0f), Point(0f, 100f), Point(100f, 100f)), targets.points.toSet())
        // Each path's box gives its own top and bottom, beside the lines through its ends, so nothing marks the gap
        assertEquals(setOf(-5f, 0f, 5f, 95f, 100f, 105f), targets.y.map { it.position }.toSet())
    }

    @Test
    fun onlyAOnePathStrokeHasAnEndToExtend() {
        val refused = extendStrokeEnd(twoPaths, atStart = false, newEnd = Point(200f, 0f))
        assertEquals(EditReach.None(UnavailableReason.StrokeHasNoDirection), refused.reach)
        assertEquals(twoPaths, refused.value)
        assertNull(barFrame(twoPaths))
    }

    @Test
    fun aBarHasOnePath() {
        assertFailsWith<IllegalArgumentException> { twoPaths.copy(ruler = true) }
    }
}
