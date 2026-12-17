package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.AspectLabel
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.label
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CropEditTest {
    private val size = ImageSize(1080, 1440)
    private val samples = listOf(Point(300f, 400f), Point(700f, 500f), Point(540f, 720f), Point(400f, 1000f), Point(800f, 900f))

    /** A session with a crop well inside the image, so a 3 degree straighten does not shrink it. */
    private fun session(
        turns: Int,
        flipHorizontal: Boolean = false,
    ): CropEdit {
        val base = CropEdit(size, quarterTurns = turns, flipHorizontal = flipHorizontal)
        val oriented = base.orientedSize
        val frame = Rect(oriented.width * 0.3f, oriented.height * 0.3f, oriented.width * 0.65f, oriented.height * 0.6f)
        return base.withFrame(frame).straightened(3f)
    }

    private fun output(
        edit: CropEdit,
        point: Point,
    ): Point = sourceToOutput(point, size, edit.transform)

    @Test
    fun turnRightTurnsTheShownImageClockwise() {
        for (turns in 0..3) {
            for (flip in listOf(false, true)) {
                val before = session(turns, flip)
                val after = before.turnedRight()
                val height = before.crop.height
                for (point in samples) {
                    val old = output(before, point)
                    assertClose(Point(height - old.y, old.x), output(after, point), 0.01f, "turns $turns flip $flip")
                }
            }
        }
    }

    @Test
    fun turnLeftTurnsTheShownImageCounterclockwise() {
        for (turns in 0..3) {
            val before = session(turns, flipHorizontal = true)
            val after = before.turnedLeft()
            val width = before.crop.width
            for (point in samples) {
                val old = output(before, point)
                assertClose(Point(old.y, width - old.x), output(after, point), 0.01f, "turns $turns")
            }
        }
    }

    @Test
    fun flipsMirrorTheShownImageAfterAnyTurn() {
        for (turns in 0..3) {
            for (flip in listOf(false, true)) {
                val before = session(turns, flip)
                val horizontal = before.flippedHorizontally()
                val vertical = before.flippedVertically()
                for (point in samples) {
                    val old = output(before, point)
                    assertClose(Point(before.crop.width - old.x, old.y), output(horizontal, point), 0.01f, "h, turns $turns flip $flip")
                    assertClose(Point(old.x, before.crop.height - old.y), output(vertical, point), 0.01f, "v, turns $turns flip $flip")
                }
                assertEquals(-3f, horizontal.straightenDegrees)
            }
        }
    }

    @Test
    fun aStraightenedCropStaysInsideTheTurnedImage() {
        val edit = CropEdit(size).straightened(-12f)
        val transform = edit.transform
        val crop = assertNotNull(transform.crop)
        assertTrue(crop.width < size.width && crop.height < size.height)
        // The crop keeps the image's shape and stays centred
        assertClose(size.width.toFloat() / size.height, crop.width / crop.height, 1e-3f)
        assertClose(Point(540f, 720f), crop.center, 0.01f)
        for (corner in listOf(Point(0f, 0f), Point(crop.width, 0f), Point(0f, crop.height), Point(crop.width, crop.height))) {
            val source = outputToSource(corner, size, transform)
            assertTrue(source.x in -0.01f..size.width + 0.01f && source.y in -0.01f..size.height + 0.01f, "$corner maps to $source")
        }
    }

    @Test
    fun straighteningBackToZeroGivesTheAskedFrameAgain() {
        val frame = Rect(100f, 100f, 900f, 1300f)
        val edit = CropEdit(size).withFrame(frame)
        val back = edit.straightened(20f).straightened(0f)
        assertClose(frame, back.crop)
        assertEquals(frame, back.transform.crop)
    }

    @Test
    fun aFrameDraggedIntoAnEmptyCornerStopsAtTheTurnedEdge() {
        val image = ImageSize(4000, 3000)
        val edit = CropEdit(image).straightened(30f)
        val crop = assertNotNull(edit.constrained(Rect(0f, 0f, 100f, 100f)))
        assertTrue(crop.center.x < 1000f && crop.center.y < 1500f, "$crop jumped towards the middle")
        assertInsideTurnedImage(crop, image, 30f)

        // A frame slid along the top edge, out of the empty corner and into the image, never jumps
        var last = fitCropToImage(Rect(0f, 0f, 100f, 100f), image, 30f)
        for (x in 1..2000) {
            val fitted = fitCropToImage(Rect(x.toFloat(), 0f, x + 100f, 100f), image, 30f)
            assertClose(last.center, fitted.center, 2f, "at $x")
            assertInsideTurnedImage(fitted, image, 30f)
            last = fitted
        }
    }

    private fun assertInsideTurnedImage(
        crop: Rect,
        image: ImageSize,
        degrees: Float,
    ) {
        val radians = -degrees * kotlin.math.PI / 180.0
        val cx = image.width / 2.0
        val cy = image.height / 2.0
        for ((x, y) in listOf(crop.left to crop.top, crop.right to crop.top, crop.right to crop.bottom, crop.left to crop.bottom)) {
            val dx = x - cx
            val dy = y - cy
            val ux = cx + dx * kotlin.math.cos(radians) - dy * kotlin.math.sin(radians)
            val uy = cy + dx * kotlin.math.sin(radians) + dy * kotlin.math.cos(radians)
            assertTrue(ux in -0.01..image.width + 0.01 && uy in -0.01..image.height + 0.01, "($x, $y) maps to ($ux, $uy)")
        }
    }

    @Test
    fun anUnchangedSessionGivesTheTransformBack() {
        assertEquals(ImageTransform(), CropEdit.from(size, ImageTransform()).transform)
        val cropped = ImageTransform(quarterTurns = 1, flipHorizontal = true, crop = Rect(10f, 20f, 300f, 400f), aspect = AspectPreset.Free)
        assertEquals(cropped, CropEdit.from(size, cropped).transform)
    }

    @Test
    fun reopeningAStraightenedCropGivesTheSameTransform() {
        val sessions =
            listOf(
                CropEdit(size).straightened(-2.5f),
                CropEdit(size).turnedRight().flippedHorizontally().straightened(7.5f),
                CropEdit(size).withAspect(AspectPreset.SixteenNine).flippedVertically().straightened(-31f),
                CropEdit(ImageSize(4000, 3000))
                    .withFrame(Rect(3870.37f, 2871.73f, 3903.41f, 2889.79f))
                    .withAspect(AspectPreset.SixteenNine)
                    .straightened(0.5f),
            )
        for (session in sessions) {
            val transform = session.transform
            assertEquals(transform, CropEdit.from(session.imageSize, transform).transform)
        }
    }

    @Test
    fun bothFlipsBecomeAHalfTurnAndFourTurnsNone() {
        val flipped = CropEdit(size).flippedHorizontally().flippedVertically().transform
        assertEquals(ImageTransform(quarterTurns = 2), flipped)
        val turned =
            CropEdit(size)
                .turnedRight()
                .turnedRight()
                .turnedRight()
                .turnedRight()
                .transform
        assertTrue(turned.isIdentity)
    }

    @Test
    fun aRatioFollowsTheWayTheFrameLies() {
        val portrait = CropEdit(size).withAspect(AspectPreset.FourThree)
        assertClose(0.75f, portrait.crop.width / portrait.crop.height)
        assertClose(Rect(0f, 0f, 1080f, 1440f), portrait.crop)

        val wide = CropEdit(size).withAspect(AspectPreset.SixteenNine)
        assertClose(9f / 16f, wide.crop.width / wide.crop.height)
        assertEquals(1440f, wide.crop.height)

        val landscape = CropEdit(size).withFrame(Rect(0f, 0f, 1000f, 500f)).withAspect(AspectPreset.FourThree)
        assertClose(4f / 3f, landscape.crop.width / landscape.crop.height)
        assertEquals(500f, landscape.crop.height)
    }

    @Test
    fun switchingRatiosNeverShrinksTheFrame() {
        val ratios = listOf(AspectPreset.FourThree, AspectPreset.SixteenNine, AspectPreset.Square, AspectPreset.Original)
        for (start in listOf(CropEdit(size), CropEdit(size).withFrame(Rect(100f, 200f, 900f, 800f)).straightened(4f))) {
            val once = ratios.fold(start) { edit, ratio -> edit.withAspect(ratio) }
            val often = (1..5).fold(start) { edit, _ -> ratios.fold(edit) { next, ratio -> next.withAspect(ratio) } }
            assertEquals(once.crop, often.crop)
            for (ratio in ratios) assertEquals(start.withAspect(ratio).crop, often.withAspect(ratio).crop)
        }
    }

    @Test
    fun aSecondTapTurnsTheRatioAtTheLargestSizeThatFits() {
        val portrait = CropEdit(size).withAspect(AspectPreset.FourThree)
        assertEquals(AspectLabel.ThreeFour, portrait.aspect.label(portrait.crop))

        val landscape = portrait.withAspect(AspectPreset.FourThree)
        assertClose(Rect(0f, 315f, 1080f, 1125f), landscape.crop)
        assertEquals(AspectLabel.FourThree, landscape.aspect.label(landscape.crop))
        assertEquals(AspectPreset.FourThree, landscape.transform.aspect)

        assertClose(Rect(0f, 0f, 1080f, 1440f), landscape.withAspect(AspectPreset.FourThree).crop)

        val wide = CropEdit(size).withAspect(AspectPreset.SixteenNine).withAspect(AspectPreset.SixteenNine)
        assertClose(Rect(0f, 416.25f, 1080f, 1023.75f), wide.crop)
        assertEquals(AspectLabel.SixteenNine, wide.aspect.label(wide.crop))
    }

    @Test
    fun repeatedTurnsKeepTheLargestFrameAndStayInside() {
        for (ratio in listOf(AspectPreset.FourThree, AspectPreset.SixteenNine)) {
            val corner = CropEdit(size).withFrame(Rect(10f, 1200f, 210f, 1400f)).straightened(-6f).withAspect(ratio)
            val taps = (1..8).runningFold(corner) { edit, _ -> edit.withAspect(ratio) }
            for (i in 1 until taps.size) {
                val asked = taps[i].askedFrame
                assertTrue(asked.left >= 0f && asked.top >= 0f && asked.right <= 1080f && asked.bottom <= 1440f, "$asked")
                assertTrue(abs(asked.width - 1080f) < 1e-3f || abs(asked.height - 1440f) < 1e-3f, "$asked")
                assertEquals(taps[i].crop, fitCropToImage(taps[i].crop, size, -6f))
                if (i >= 3) assertClose(taps[i - 2].askedFrame.width * taps[i - 2].askedFrame.height, asked.width * asked.height, 1f)
            }
        }
    }

    @Test
    fun aRatioOnASquareImageTurnsWithIt() {
        val square = ImageSize(1000, 1000)
        val landscape = CropEdit(square).withAspect(AspectPreset.FourThree)
        assertClose(Rect(0f, 125f, 1000f, 875f), landscape.crop)
        assertClose(Rect(125f, 0f, 875f, 1000f), landscape.turnedRight().crop)
        assertClose(Rect(125f, 0f, 875f, 1000f), landscape.turnedLeft().crop)
        assertClose(Rect(0f, 125f, 1000f, 875f), landscape.flippedHorizontally().crop)
        val portrait = landscape.turnedRight()
        assertEquals(AspectLabel.ThreeFour, portrait.aspect.label(portrait.crop))
        assertClose(Rect(0f, 218.75f, 1000f, 781.25f), landscape.withAspect(AspectPreset.SixteenNine).crop)
    }

    @Test
    fun otherPresetsKeepTheFrameOnASecondTap() {
        for (preset in listOf(AspectPreset.Free, AspectPreset.Original, AspectPreset.Square)) {
            val once = CropEdit(size).withFrame(Rect(100f, 200f, 900f, 800f)).withAspect(preset)
            assertEquals(once, once.withAspect(preset))
            assertEquals(preset.label(null), preset.label(once.crop))
        }
    }

    @Test
    fun originalIsTheImageAsShownAfterTurns() {
        val turned = CropEdit(size).turnedRight().withAspect(AspectPreset.Original)
        assertEquals(1440f / 1080f, turned.aspectRatio)
        assertClose(Rect(0f, 0f, 1440f, 1080f), turned.crop)
        assertNull(turned.transform.crop)
        assertEquals(AspectPreset.Original, turned.transform.aspect)
    }

    @Test
    fun aDragIsKeptInsideTheImageAndCutToTheRatio() {
        val free = CropEdit(size).withFrame(Rect(-100f, 200f, 600f, 2000f))
        assertEquals(Rect(0f, 200f, 600f, 1440f), free.crop)

        val square = CropEdit(size).withAspect(AspectPreset.Square)
        val dragged = square.withFrame(Rect(100f, 100f, 500f, 300f))
        assertClose(Rect(200f, 100f, 400f, 300f), dragged.crop)
        assertEquals(square.constrained(Rect(100f, 100f, 500f, 300f)), dragged.crop)
    }

    @Test
    fun dragsThatKeepNoImageOrAreNotFiniteChangeNothing() {
        val edit = CropEdit(size)
        assertSame(edit, edit.withFrame(Rect(2000f, 0f, 2100f, 100f)))
        assertSame(edit, edit.withFrame(Rect(10f, 10f, 10.5f, 400f)))
        assertSame(edit, edit.withFrame(Rect(Float.NaN, 0f, 100f, 100f)))
        assertNull(edit.constrained(Rect(0f, 0f, Float.POSITIVE_INFINITY, 10f)))
        assertSame(edit, edit.straightened(Float.NaN))
    }

    @Test
    fun straightenIsClampedAndNeverNegativeZero() {
        assertEquals(45f, CropEdit(size).straightened(80f).straightenDegrees)
        assertEquals(-45f, CropEdit(size).straightened(-80f).straightenDegrees)
        val mirrored = CropEdit(size).flippedHorizontally().flippedHorizontally()
        assertEquals(ImageTransform(), mirrored.transform)
    }

    @Test
    fun resetGoesBackToTheImageAsOpened() {
        val edit = session(1, flipHorizontal = true).withAspect(AspectPreset.Square).reset()
        assertTrue(edit.transform.isIdentity)
        assertEquals(AspectPreset.Free, edit.aspect)
    }
}
