package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class TransformMappingTest {
    private val size = ImageSize(100, 50)

    private fun map(
        point: Point,
        transform: ImageTransform,
    ): Point = sourceToOutput(point, size, transform)

    @Test
    fun orientedSizeSwapsSidesOnOddQuarterTurns() {
        assertEquals(ImageSize(100, 50), orientedSize(size, ImageTransform()))
        assertEquals(ImageSize(50, 100), orientedSize(size, ImageTransform(quarterTurns = 1)))
        assertEquals(ImageSize(100, 50), orientedSize(size, ImageTransform(quarterTurns = 2)))
        assertEquals(ImageSize(50, 100), orientedSize(size, ImageTransform(quarterTurns = -1)))
        assertEquals(ImageSize(50, 100), orientedSize(size, ImageTransform(quarterTurns = 7, flipHorizontal = true)))
    }

    @Test
    fun outputSizeIsTheRoundedCropOrTheOrientedImage() {
        assertEquals(ImageSize(50, 100), outputSize(size, ImageTransform(quarterTurns = 1)))
        assertEquals(ImageSize(31, 20), outputSize(size, ImageTransform(crop = Rect(10f, 10f, 40.6f, 30.4f))))
        assertEquals(ImageSize(1, 1), outputSize(size, ImageTransform(crop = Rect(10f, 10f, 10.2f, 10.2f))))
    }

    @Test
    fun oneClockwiseQuarterTurnMovesTheCornersClockwise() {
        val turn = ImageTransform(quarterTurns = 1)
        assertClose(Point(50f, 0f), map(Point(0f, 0f), turn))
        assertClose(Point(50f, 100f), map(Point(100f, 0f), turn))
        assertClose(Point(0f, 100f), map(Point(100f, 50f), turn))
        assertClose(Point(0f, 0f), map(Point(0f, 50f), turn))
    }

    @Test
    fun halfAndThreeQuarterTurns() {
        assertClose(Point(90f, 45f), map(Point(10f, 5f), ImageTransform(quarterTurns = 2)))
        assertClose(Point(5f, 90f), map(Point(10f, 5f), ImageTransform(quarterTurns = 3)))
        assertClose(Point(5f, 90f), map(Point(10f, 5f), ImageTransform(quarterTurns = -1)))
    }

    @Test
    fun flipsComeBeforeTheTurn() {
        assertClose(Point(90f, 5f), map(Point(10f, 5f), ImageTransform(flipHorizontal = true)))
        assertClose(Point(10f, 45f), map(Point(10f, 5f), ImageTransform(flipVertical = true)))
        // Flipped to (90, 5), then turned clockwise in a 100 by 50 image
        assertClose(Point(45f, 90f), map(Point(10f, 5f), ImageTransform(flipHorizontal = true, quarterTurns = 1)))
    }

    @Test
    fun positiveStraightenTurnsClockwiseAboutTheCentre() {
        val radians = 30 * PI / 180
        val expected = Point((50 + 50 * cos(radians)).toFloat(), (25 + 50 * sin(radians)).toFloat())
        assertClose(expected, map(Point(100f, 25f), ImageTransform(straightenDegrees = 30f)))
        assertClose(Point(50f, 25f), map(Point(50f, 25f), ImageTransform(straightenDegrees = 30f)))
    }

    @Test
    fun cropMovesTheOriginToItsTopLeft() {
        assertClose(Point(5f, 5f), map(Point(15f, 25f), ImageTransform(crop = Rect(10f, 20f, 60f, 40f))))
        // Crop is in oriented pixels, so after a turn (0, 50) lands at the oriented origin first
        assertClose(Point(-10f, -20f), map(Point(0f, 50f), ImageTransform(quarterTurns = 1, crop = Rect(10f, 20f, 40f, 60f))))
    }

    @Test
    fun outputToSourceUndoesSourceToOutputForRandomTransforms() {
        val random = Random(20261211)
        repeat(500) { case ->
            val image = ImageSize(random.nextInt(1, 4097), random.nextInt(1, 4097))
            val transform = randomTransform(random, image)
            val point = Point(random.nextFloat() * image.width, random.nextFloat() * image.height)
            val output = sourceToOutput(point, image, transform)
            assertClose(point, outputToSource(output, image, transform), 1e-3f, "case $case, $transform on $image")
        }
    }

    private fun randomTransform(
        random: Random,
        image: ImageSize,
    ): ImageTransform {
        val quarterTurns = random.nextInt(-8, 9)
        val oriented = orientedSize(image, ImageTransform(quarterTurns = quarterTurns))
        val crop =
            if (random.nextBoolean()) {
                null
            } else {
                val left = random.nextFloat() * oriented.width / 2
                val top = random.nextFloat() * oriented.height / 2
                Rect(left, top, left + 1 + random.nextFloat() * oriented.width / 2, top + 1 + random.nextFloat() * oriented.height / 2)
            }
        return ImageTransform(
            quarterTurns = quarterTurns,
            flipHorizontal = random.nextBoolean(),
            flipVertical = random.nextBoolean(),
            straightenDegrees = (random.nextFloat() * 2 - 1) * ImageTransform.MAX_STRAIGHTEN_DEGREES,
            crop = crop,
        )
    }
}
