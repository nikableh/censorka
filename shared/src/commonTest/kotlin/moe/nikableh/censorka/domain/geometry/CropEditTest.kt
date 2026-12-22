package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.AspectLabel
import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Document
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
        val frame = Rect(oriented.width / 10 * 3f, oriented.height / 10 * 3f, oriented.width / 10 * 6f + 7f, oriented.height / 10 * 6f)
        return base.copy(frame = frame).straightened(3f)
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
        assertClose(size.width.toFloat() / size.height, crop.width / crop.height, 1e-2f)
        assertClose(Point(540f, 720f), crop.center, 0.51f)
        for (corner in listOf(Point(0f, 0f), Point(crop.width, 0f), Point(0f, crop.height), Point(crop.width, crop.height))) {
            val source = outputToSource(corner, size, transform)
            assertTrue(source.x in -0.01f..size.width + 0.01f && source.y in -0.01f..size.height + 0.01f, "$corner maps to $source")
        }
    }

    @Test
    fun straighteningBackToZeroGivesTheAskedFrameAgain() {
        val frame = Rect(100f, 100f, 900f, 1300f)
        val edit = CropEdit(size).copy(frame = frame)
        val back = edit.straightened(20f).straightened(0f)
        assertClose(frame, back.crop)
        assertEquals(frame, back.transform.crop)
    }

    @Test
    fun aFrameStraightenedIntoAnEmptyCornerStaysAtTheTurnedEdge() {
        val image = ImageSize(4000, 3000)
        val crop = CropEdit(image).copy(frame = Rect(0f, 0f, 100f, 100f)).straightened(30f).crop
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
        assertEquals(ImageTransform(), CropEdit.from(Document(size, ImageTransform())).transform)
        val cropped = ImageTransform(quarterTurns = 1, flipHorizontal = true, crop = Rect(10f, 20f, 300f, 400f), aspect = AspectPreset.Free)
        assertEquals(cropped, CropEdit.from(Document(size, cropped)).transform)
    }

    @Test
    fun reopeningAStraightenedCropGivesTheSameTransform() {
        val sessions =
            listOf(
                CropEdit(size).straightened(-2.5f),
                CropEdit(size).turnedRight().flippedHorizontally().straightened(7.5f),
                CropEdit(size).withAspect(AspectPreset.SixteenNine).flippedVertically().straightened(-31f),
                CropEdit(ImageSize(4000, 3000))
                    .copy(frame = Rect(3870f, 2871f, 3903f, 2889f))
                    .withAspect(AspectPreset.SixteenNine)
                    .straightened(0.5f),
            )
        for (session in sessions) {
            val transform = session.transform
            assertEquals(transform, CropEdit.from(Document(session.imageSize, transform)).transform)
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

        val landscape = CropEdit(size).copy(frame = Rect(0f, 0f, 1000f, 500f)).withAspect(AspectPreset.FourThree)
        assertClose(4f / 3f, landscape.crop.width / landscape.crop.height)
        assertEquals(500f, landscape.crop.height)
    }

    @Test
    fun switchingRatiosNeverShrinksTheFrame() {
        val ratios = listOf(AspectPreset.FourThree, AspectPreset.SixteenNine, AspectPreset.Square, AspectPreset.Original)
        for (start in listOf(CropEdit(size), CropEdit(size).copy(frame = Rect(100f, 200f, 900f, 800f)).straightened(4f))) {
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
        assertClose(Rect(0f, 416f, 1080f, 1024f), wide.crop)
        assertEquals(AspectLabel.SixteenNine, wide.aspect.label(wide.crop))
    }

    @Test
    fun repeatedTurnsKeepTheLargestFrameAndStayInside() {
        for (ratio in listOf(AspectPreset.FourThree, AspectPreset.SixteenNine)) {
            val corner = CropEdit(size).copy(frame = Rect(10f, 1200f, 210f, 1400f)).straightened(-6f).withAspect(ratio)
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
        assertClose(Rect(0f, 218f, 1000f, 781f), landscape.withAspect(AspectPreset.SixteenNine).crop)
    }

    @Test
    fun otherPresetsKeepTheFrameOnASecondTap() {
        for (preset in listOf(AspectPreset.Free, AspectPreset.Original, AspectPreset.Square)) {
            val once = CropEdit(size).copy(frame = Rect(100f, 200f, 900f, 800f)).withAspect(preset)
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

    /** Drags with every grab: along each axis and both ways at once, a little, far out and past the opposite side. */
    private fun forEachDrag(
        edit: CropEdit,
        check: (CropGrab, Point, CropEdit) -> Unit,
    ) {
        val steps = listOf(-3000f, -700f, -40f, 0f, 40f, 700f, 3000f)
        for (grab in CropGrab.entries) {
            for (x in steps) for (y in steps) Point(x, y).let { check(grab, it, edit.dragged(grab, it)) }
        }
    }

    private fun dragSessions(preset: AspectPreset): List<CropEdit> =
        listOf(0f, 0.1f, 10f, -10f, 45f).flatMap { degrees ->
            (0..1).flatMap { turns ->
                val whole = CropEdit(size, quarterTurns = turns).withAspect(preset).straightened(degrees)
                listOf(whole, whole.copy(frame = Rect(400f, 420f, 700f, 640f)))
            }
        }

    @Test
    fun aDragLeavesTheOtherSidesAlone() {
        for (edit in dragSessions(AspectPreset.Free)) {
            val start = edit.crop
            forEachDrag(edit) { grab, delta, after ->
                val crop = after.crop
                val message = "$grab by $delta at ${edit.straightenDegrees} from $start to $crop"
                if (grab == CropGrab.Move) return@forEachDrag
                // The opposite side is still a side, on the far end when the held one crossed it
                if (grab.left) assertTrue(isClose(start.right, crop.right) || isClose(start.right, crop.left), message)
                if (grab.right) assertTrue(isClose(start.left, crop.left) || isClose(start.left, crop.right), message)
                if (grab.top) assertTrue(isClose(start.bottom, crop.bottom) || isClose(start.bottom, crop.top), message)
                if (grab.bottom) assertTrue(isClose(start.top, crop.top) || isClose(start.top, crop.bottom), message)
                if (!grab.left && !grab.right) assertTrue(isClose(start.left, crop.left) && isClose(start.right, crop.right), message)
                if (!grab.top && !grab.bottom) assertTrue(isClose(start.top, crop.top) && isClose(start.bottom, crop.bottom), message)
            }
        }
    }

    @Test
    fun aDragWithARatioLeavesTheOppositeSideOrCornerAlone() {
        for (preset in AspectPreset.entries - AspectPreset.Free) {
            for (edit in dragSessions(preset)) {
                val start = edit.crop
                forEachDrag(edit) { grab, delta, after ->
                    val crop = after.crop
                    val message = "$preset $grab by $delta at ${edit.straightenDegrees} from $start to $crop"
                    if (grab == CropGrab.Move) return@forEachDrag
                    assertRatio(checkNotNull(after.aspectRatio), crop, message)
                    if (grab.left) assertTrue(isClose(start.right, crop.right) || isClose(start.right, crop.left), message)
                    if (grab.right) assertTrue(isClose(start.left, crop.left) || isClose(start.left, crop.right), message)
                    if (grab.top) assertTrue(isClose(start.bottom, crop.bottom) || isClose(start.bottom, crop.top), message)
                    if (grab.bottom) assertTrue(isClose(start.top, crop.top) || isClose(start.top, crop.bottom), message)
                    if (!grab.left && !grab.right) assertClose(start.center.x, crop.center.x, 0.5f, message)
                    if (!grab.top && !grab.bottom) assertClose(start.center.y, crop.center.y, 0.5f, message)
                }
            }
        }
    }

    @Test
    fun aDragNeverLeavesTheImageAndIsNotFittedAgain() {
        for (preset in AspectPreset.entries) {
            for (edit in dragSessions(preset)) {
                forEachDrag(edit) { grab, delta, after ->
                    val message = "$preset $grab by $delta at ${edit.straightenDegrees} from ${edit.crop}"
                    assertInsideTurnedImage(after.crop, after.orientedSize, after.straightenDegrees)
                    assertEquals(after.frame, after.crop, message)
                    assertWhole(after.crop, message)
                    // Straightening back to 0 keeps what was dragged
                    assertClose(after.crop, after.straightened(0f).crop, 0.01f)
                }
            }
        }
    }

    @Test
    fun aStraightenedSideStopsAtTheEdge() {
        val edit = CropEdit(size).straightened(10f).copy(frame = Rect(300f, 500f, 700f, 900f))
        val crop = edit.dragged(CropGrab.Right, Point(3000f, 0f)).crop
        assertEquals(Rect(300f, 500f, crop.right, 900f), crop)
        assertTrue(crop.right in 1000f..1080f, "$crop")
        assertEquals(Rect(300f, 500f, 750f, 900f), edit.dragged(CropGrab.Right, Point(50f, 80f)).crop)
        // The held corner of a frame that already rests on the edge goes in, and neither side goes back on its own
        val rests = edit.copy(frame = crop)
        val shrunk = rests.dragged(CropGrab.BottomRight, Point(-100f, 50f)).crop
        assertClose(Rect(300f, 500f, crop.right - 100f, 950f), shrunk, 0.01f)
        val outward = rests.dragged(CropGrab.TopRight, Point(500f, 0f)).crop
        assertClose(crop, outward, 0.01f)
    }

    @Test
    fun movingAFrameKeepsItsSizeAndStopsAtEachEdge() {
        for (preset in listOf(AspectPreset.Free, AspectPreset.FourThree)) {
            for (edit in dragSessions(preset)) {
                forEachDrag(edit) { grab, delta, after ->
                    if (grab == CropGrab.Move) {
                        assertClose(edit.crop.width, after.crop.width, 0.01f, "$delta")
                        assertClose(edit.crop.height, after.crop.height, 0.01f, "$delta")
                    }
                }
            }
        }
        val flat = CropEdit(size).copy(frame = Rect(300f, 500f, 700f, 900f))
        assertEquals(Rect(0f, 500f, 400f, 900f), flat.dragged(CropGrab.Move, Point(-3000f, 0f)).crop)
        assertEquals(Rect(680f, 500f, 1080f, 900f), flat.dragged(CropGrab.Move, Point(3000f, 0f)).crop)
        assertEquals(Rect(300f, 0f, 700f, 400f), flat.dragged(CropGrab.Move, Point(0f, -3000f)).crop)
        assertEquals(Rect(300f, 1040f, 700f, 1440f), flat.dragged(CropGrab.Move, Point(0f, 3000f)).crop)
        // Into a straightened edge the frame goes most of the way
        val turned = flat.straightened(10f)
        assertTrue(turned.dragged(CropGrab.Move, Point(3000f, 0f)).crop.right > 1040f)
        assertTrue(turned.dragged(CropGrab.Move, Point(-3000f, 0f)).crop.left < 40f)
        assertTrue(turned.dragged(CropGrab.Move, Point(0f, -3000f)).crop.top < 40f)
        assertTrue(turned.dragged(CropGrab.Move, Point(0f, 3000f)).crop.bottom > 1400f)
    }

    @Test
    fun repeatedDragsAgainstAnEdgeNeverCreep() {
        for (preset in listOf(AspectPreset.Free, AspectPreset.SixteenNine)) {
            for (grab in CropGrab.entries) {
                val delta = Point(if (grab.left) -90f else 90f, if (grab.top) -70f else 70f)
                val edit = CropEdit(size).withAspect(preset).straightened(7f).copy(frame = Rect(300f, 500f, 700f, 900f))
                val rests = (1..20).fold(edit) { last, _ -> last.dragged(grab, delta) }
                val later = (1..100).fold(rests) { last, _ -> last.dragged(grab, delta) }
                assertClose(rests.crop, later.crop, 0.05f)
            }
        }
    }

    @Test
    fun aRatioCornerFollowsTheFingerAndASideTakesTheOtherDimensionAlong() {
        val square = CropEdit(size).withAspect(AspectPreset.Square).copy(frame = Rect(400f, 400f, 600f, 600f))
        assertClose(Rect(400f, 400f, 700f, 700f), square.dragged(CropGrab.BottomRight, Point(300f, 100f)).crop)
        assertClose(Rect(350f, 400f, 650f, 700f), square.dragged(CropGrab.Bottom, Point(20f, 100f)).crop)
        assertClose(Rect(300f, 350f, 600f, 650f), square.dragged(CropGrab.Left, Point(-100f, 20f)).crop)

        val portrait = CropEdit(size).withAspect(AspectPreset.FourThree).copy(frame = Rect(300f, 300f, 600f, 700f))
        // A corner drawn wider than tall turns the ratio, and a side never does
        assertClose(Rect(300f, 300f, 900f, 750f), portrait.dragged(CropGrab.BottomRight, Point(300f, 50f)).crop)
        assertClose(Rect(300f, 100f, 900f, 900f), portrait.dragged(CropGrab.Right, Point(300f, 0f)).crop)
    }

    @Test
    fun aHeldSideMayCrossTheOppositeOne() {
        val free = CropEdit(size).copy(frame = Rect(400f, 400f, 600f, 700f))
        assertEquals(Rect(200f, 400f, 400f, 700f), free.dragged(CropGrab.Right, Point(-400f, 0f)).crop)
        assertEquals(Rect(200f, 200f, 400f, 400f), free.dragged(CropGrab.BottomRight, Point(-400f, -500f)).crop)
        // On the opposite side itself a pixel is left, on the side the frame lay
        assertEquals(Rect(400f, 400f, 401f, 700f), free.dragged(CropGrab.Right, Point(-200f, 0f)).crop)
        // No room to cross at the image's edge
        val edge = CropEdit(size).copy(frame = Rect(0f, 0f, 600f, 700f))
        assertEquals(Rect(0f, 0f, 1f, 700f), edge.dragged(CropGrab.Right, Point(-900f, 0f)).crop)

        val square = CropEdit(size).withAspect(AspectPreset.Square).copy(frame = Rect(400f, 400f, 600f, 600f))
        assertClose(Rect(300f, 300f, 400f, 400f), square.dragged(CropGrab.BottomRight, Point(-300f, -350f)).crop)
    }

    @Test
    fun aDragThatIsNotFiniteChangesNothing() {
        val edit = CropEdit(size)
        assertSame(edit, edit.dragged(CropGrab.Right, Point(Float.NaN, 0f)))
        assertSame(edit, edit.dragged(CropGrab.Move, Point(0f, Float.POSITIVE_INFINITY)))
        assertSame(edit, edit.straightened(Float.NaN))
    }

    private fun assertWhole(
        rect: Rect,
        message: String = "",
    ) {
        val sides = listOf(rect.left, rect.top, rect.right, rect.bottom)
        assertTrue(sides.all { it == kotlin.math.round(it) }, "$rect $message")
        assertTrue(rect.width >= 1f && rect.height >= 1f, "$rect $message")
    }

    /** The shorter side is the nearest whole pixel to what the ratio asks for. */
    private fun assertRatio(
        ratio: Float,
        crop: Rect,
        message: String = "",
    ) {
        val off = if (ratio >= 1f) crop.height - crop.width / ratio else crop.width - crop.height * ratio
        assertTrue(abs(off) < 1f, "$crop is not $ratio $message")
    }

    private val buttons: Map<String, (CropEdit) -> CropEdit> =
        mapOf<String, (CropEdit) -> CropEdit>(
            "right" to { it.turnedRight() },
            "left" to { it.turnedLeft() },
            "mirror" to { it.flippedHorizontally() },
            "flip" to { it.flippedVertically() },
            "3.7" to { it.straightened(3.7f) },
            "-31.3" to { it.straightened(-31.3f) },
            "0" to { it.straightened(0f) },
            "drag" to { it.dragged(CropGrab.TopLeft, Point(13.37f, 8.61f)) },
            "side" to { it.dragged(CropGrab.Right, Point(-9.5f, 0f)) },
            "move" to { it.dragged(CropGrab.Move, Point(-20.4f, 31.7f)) },
        ) + AspectPreset.entries.associate { preset -> preset.name to { edit: CropEdit -> edit.withAspect(preset) } }

    /** Every pair of buttons and a run of random ones, on a photo and on images of a few pixels. */
    private fun forEachSession(check: (CropEdit, String) -> Unit) {
        for (image in listOf(size, ImageSize(1079, 1441), ImageSize(3, 3), ImageSize(2, 5), ImageSize(1, 1), ImageSize(17, 4))) {
            for ((first, one) in buttons) {
                for ((second, two) in buttons) check(two(one(CropEdit(image))), "$image $first $second")
            }
            val random = kotlin.random.Random(image.width)
            var edit = CropEdit(image)
            repeat(400) { step ->
                val (name, button) = buttons.entries.random(random)
                edit = button(edit)
                check(edit, "$image step $step $name")
                if (step % 40 == 39) edit = edit.reset()
            }
        }
    }

    @Test
    fun theCropIsWholePixelsWhateverLedThere() =
        forEachSession { edit, message ->
            assertWhole(edit.crop, message)
            assertWhole(edit.frame, message)
            edit.aspectRatio?.let { assertRatio(it, edit.crop, message) }
        }

    @Test
    fun aStraightenedWholePixelCropHasNoEmptyCorner() =
        forEachSession { edit, _ ->
            val image = edit.orientedSize
            // A turned image a few pixels across may hold no whole pixel at all
            if (image.width > 3 && image.height > 3) assertInsideTurnedImage(edit.crop, image, edit.straightenDegrees)
        }

    @Test
    fun theMiddlePixelOfATinyTurnedImageIsLeft() {
        val tiny = CropEdit(ImageSize(3, 3)).straightened(45f)
        assertEquals(Rect(1f, 1f, 2f, 2f), tiny.crop)
        assertInsideTurnedImage(tiny.crop, tiny.orientedSize, 45f)
        // No whole pixel of a 2 by 2 image at 45 degrees lies inside it, so one with an empty corner has to do
        assertEquals(Rect(0f, 0f, 1f, 1f), CropEdit(ImageSize(2, 2)).straightened(45f).crop)
    }

    @Test
    fun reopeningAndApplyingAnUntouchedCropNeverChangesIt() =
        forEachSession { edit, message ->
            var transform = edit.transform
            repeat(10) {
                val reopened = CropEdit.from(Document(edit.imageSize, transform)).transform
                assertEquals(transform, reopened, message)
                transform = reopened
            }
        }

    @Test
    fun turnsFlipsAndStraightenComeBackToTheSameCrop() {
        for (preset in AspectPreset.entries) {
            for (degrees in listOf(0f, 7.3f, -31f)) {
                for (frame in listOf(Rect(0f, 0f, 1079f, 1441f), Rect(101f, 202f, 804f, 911f))) {
                    val start = CropEdit(ImageSize(1079, 1441)).copy(frame = frame).withAspect(preset).straightened(degrees)
                    val message = "$preset at $degrees from $frame"
                    val turned = (1..40).fold(start) { edit, _ -> edit.turnedRight() }
                    assertEquals(start.crop, turned.crop, message)
                    val straightened = (1..40).fold(start) { edit, i -> edit.straightened(i.toFloat()) }.straightened(degrees)
                    assertEquals(start.crop, straightened.crop, message)
                    // Each turn and flip keeps the very same source pixels
                    val height = start.orientedSize.height.toFloat()
                    val width = start.orientedSize.width.toFloat()
                    val c = start.crop
                    assertEquals(Rect(height - c.bottom, c.left, height - c.top, c.right), start.turnedRight().crop, message)
                    assertEquals(Rect(c.top, width - c.right, c.bottom, width - c.left), start.turnedLeft().crop, message)
                    assertEquals(Rect(width - c.right, c.top, width - c.left, c.bottom), start.flippedHorizontally().crop, message)
                    assertEquals(Rect(c.left, height - c.bottom, c.right, height - c.top), start.flippedVertically().crop, message)
                }
            }
        }
    }

    @Test
    fun aDraggedSideMovesFromPixelToPixel() {
        val edit = CropEdit(ImageSize(3, 3))
        val lefts = (0..30).map { edit.dragged(CropGrab.Left, Point(it / 10f, 0f)).crop.left }
        assertEquals(listOf(0f, 1f, 2f), lefts.distinct())
        assertEquals(1f, lefts[6])
    }

    @Test
    fun aRatioSideDraggedOutAndBackNeverWalks() {
        for (preset in listOf(AspectPreset.Square, AspectPreset.FourThree)) {
            val start =
                CropEdit(size).withAspect(preset).copy(
                    frame =
                        Rect(300f, 300f, 604f, 604f).let {
                            if (preset ==
                                AspectPreset.Square
                            ) {
                                it
                            } else {
                                Rect(300f, 300f, 604f, 528f)
                            }
                        },
                )
            val walked =
                (1..50).fold(start) { edit, _ ->
                    edit.dragged(CropGrab.Right, Point(1f, 0f)).dragged(CropGrab.Right, Point(-1f, 0f))
                }
            assertClose(start.crop, walked.crop, 1f)
            assertEquals(start.crop.width, walked.crop.width)
        }
    }

    private fun isClose(
        a: Float,
        b: Float,
    ): Boolean = abs(a - b) < 0.01f

    @Test
    fun aTypedSizeIsTheExactCropInsideTheImage() {
        val random = kotlin.random.Random(7)
        forEachSession { edit, message ->
            for (side in CropSide.entries) {
                val value = random.nextInt(edit.largest(side, 1, null)) + 1
                val other = random.nextInt(edit.largest(side.other, value, null)) + 1
                val asked = sizeOf(side, value, other)
                // A turned image a pixel or two across holds none
                if (!edit.fits(asked)) continue
                val sized = edit.sized(asked)
                assertEquals(asked, sized.outputSize, message)
                assertTrue(imageEdges(edit.orientedSize, edit.straightenDegrees).hold(sized.crop), "$message ${sized.crop}")
                sized.aspectRatio?.let { assertRatio(it, sized.crop, message) }
            }
        }
    }

    @Test
    fun theLargestSideFitsAndOnePixelMoreDoesNot() {
        for (degrees in listOf(0f, 0.1f, -10f, 45f)) {
            val edit = CropEdit(ImageSize(716, 956)).straightened(degrees)
            for (side in CropSide.entries) {
                for (other in listOf(1, 200, 481)) {
                    val most = edit.largest(side, other, null)
                    assertTrue(edit.fits(sizeOf(side, most, other)), "$degrees $side $other")
                    assertTrue(!edit.fits(sizeOf(side, most + 1, other)), "$degrees $side $other")
                }
                val most = edit.largest(side, 1, 4f / 3f)
                assertTrue(edit.fits(sizeOfRatio(side, most, 4f / 3f)), "$degrees $side")
                assertTrue(!edit.fits(sizeOfRatio(side, most + 1, 4f / 3f)), "$degrees $side")
            }
        }
    }

    @Test
    fun aTypedSizeKeepsTheMiddleAndMovesInsideAtAnEdge() {
        val edit = CropEdit(size, frame = Rect(100f, 200f, 300f, 400f))
        assertEquals(Rect(150f, 250f, 250f, 350f), edit.sized(ImageSize(100, 100)).crop)
        assertEquals(Rect(0f, 250f, 600f, 350f), edit.sized(ImageSize(600, 100)).crop)
        assertEquals(edit, edit.sized(ImageSize(200, 200)))
        assertEquals(edit, edit.sized(ImageSize(1081, 100)))
    }

    /** The widest frame of a turned image only fits a few pixels round the middle, and takes the one nearest the crop. */
    @Test
    fun theWidestTypedSizeOfATurnedImageMovesNoFurtherThanItHasTo() {
        val turned = CropEdit(ImageSize(716, 956)).straightened(10f)
        val edit = turned.copy(frame = Rect(300f, 250f, 400f, 300f))
        val sized = edit.sized(ImageSize(edit.largest(CropSide.Width, 50, null), 50))
        val edges = imageEdges(edit.orientedSize, edit.straightenDegrees)
        assertTrue(edges.hold(sized.crop), "${sized.crop}")
        assertTrue(!edges.hold(sized.crop.translate(Point(0f, -1f))), "${sized.crop}")
    }

    @Test
    fun aTypedSizeKeepsThePickedRatioOnlyWhereItHasIt() {
        val edit = CropEdit(size).withAspect(AspectPreset.FourThree)
        assertEquals(AspectPreset.FourThree, edit.sized(ImageSize(444, 333)).aspect)
        assertEquals(AspectPreset.FourThree, edit.sized(ImageSize(300, 400)).aspect)
        assertEquals(AspectPreset.Free, edit.sized(ImageSize(600, 300)).aspect)
        assertEquals(ImageSize(600, 300), edit.sized(ImageSize(600, 300)).outputSize)
    }

    @Test
    fun keepingAShapeUsesThePickedRatioRatherThanItsRounding() {
        val edit = CropEdit(size).withAspect(AspectPreset.FourThree)
        assertEquals(4f / 3f, edit.ratioOf(ImageSize(445, 334)))
        assertEquals(3f / 4f, edit.ratioOf(ImageSize(3, 4)))
        assertEquals(2f, edit.ratioOf(ImageSize(600, 300)))
    }

    @Test
    fun straightenIsClampedAndNeverNegativeZero() {
        assertEquals(45f, CropEdit(size).straightened(80f).straightenDegrees)
        assertEquals(-45f, CropEdit(size).straightened(-80f).straightenDegrees)
        val mirrored = CropEdit(size).flippedHorizontally().flippedHorizontally()
        assertEquals(ImageTransform(), mirrored.transform)
    }

    @Test
    fun theOutputSizeIsWhatApplyWouldExport() {
        assertEquals(size, CropEdit(size).outputSize)
        assertEquals(ImageSize(1440, 1080), CropEdit(size).turnedRight().outputSize)
        val straightened = session(1)
        assertEquals(outputSize(size, straightened.transform), straightened.outputSize)
        assertEquals(ImageSize(980, 1440), CropEdit(size).dragged(CropGrab.Left, Point(100.4f, 0f)).outputSize)
    }

    @Test
    fun resetGoesBackToTheImageAsOpened() {
        val edit = session(1, flipHorizontal = true).withAspect(AspectPreset.Square).reset()
        assertTrue(edit.transform.isIdentity)
        assertEquals(AspectPreset.Free, edit.aspect)
    }
}
