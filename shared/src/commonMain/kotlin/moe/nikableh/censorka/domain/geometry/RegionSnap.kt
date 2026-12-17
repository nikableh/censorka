package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.SelectionShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Regions snap in the frame the user sees them in, not on the source axes. On a straightened or turned image a source
 * axis line runs at a slant on screen, so snapping to source boxes catches edges that nothing on screen lines up with.
 * A region's frame is its first rectangle or ellipse's own rotation, which the app sets so the shape is upright on
 * screen or along the ruler. A region that starts with a lasso or polygon uses the image as shown.
 */

/**
 * Two axes in source pixels: x turned [degrees] clockwise from the source x axis, and y a quarter turn clockwise from
 * that. [toFrame] and [fromFrame] turn about the source origin, so vectors map with the same calls.
 */
data class SnapFrame(
    val degrees: Float,
) {
    private val cos = cos(degrees * PI / 180.0)
    private val sin = sin(degrees * PI / 180.0)

    fun toFrame(point: Point): Point = Point((point.x * cos + point.y * sin).toFloat(), (-point.x * sin + point.y * cos).toFloat())

    fun fromFrame(point: Point): Point = Point((point.x * cos - point.y * sin).toFloat(), (point.x * sin + point.y * cos).toFloat())

    companion object {
        /**
         * The image as shown after flips, quarter turns and straighten, with the view unrotated. Its [degrees] is the
         * rotation that keeps a new rectangle upright on the shown image.
         */
        fun shown(
            imageSize: ImageSize,
            transform: ImageTransform,
        ): SnapFrame {
            val origin = outputToSource(Point.Zero, imageSize, transform)
            return of(outputToSource(Point(REACH.toFloat(), 0f), imageSize, transform) - origin)
        }

        /** Along the ruler at [rulerDegrees], so a rectangle drawn with the ruler on lies along it, as frame 8's note asks. */
        fun ruler(
            rulerDegrees: Float,
            imageSize: ImageSize,
            transform: ImageTransform,
        ): SnapFrame = of(rulerDirection(rulerDegrees, imageSize, transform))

        /** The frame a region's edges are measured in. */
        fun of(
            parts: List<RegionPart>,
            imageSize: ImageSize,
            transform: ImageTransform,
        ): SnapFrame =
            when (val primitive = parts.firstOrNull()?.primitive) {
                is RegionPrimitive.Rectangle -> SnapFrame(primitive.rotationDegrees)
                is RegionPrimitive.Ellipse -> SnapFrame(primitive.rotationDegrees)
                else -> shown(imageSize, transform)
            }

        private fun of(direction: Point): SnapFrame =
            SnapFrame((atan2(direction.y.toDouble(), direction.x.toDouble()) * 180.0 / PI).toFloat())
    }
}

/** A region after a snap: its parts in source pixels, the guides to draw in source pixels and whether anything snapped. */
data class RegionSnap(
    val parts: List<RegionPart>,
    val guides: List<Segment>,
    val snapped: Boolean,
)

data class PrimitiveSnap(
    val primitive: RegionPrimitive,
    val guides: List<Segment>,
    val snapped: Boolean,
)

/** A resize handle of a region's box. A corner moves two edges and the middle of a side one. */
data class RegionHandle(
    val edges: Set<BoxEdge>,
    val position: Point,
)

/**
 * What other layers offer a region in [frame], in that frame's coordinates. Only what the user can see lined up with
 * the frame counts: the box edges of strokes, rectangles and ellipses that lie along it, the corners of rectangles
 * and polygons, and stroke ends. A tilted stroke's or ellipse's box and a lasso's box are left out, because their
 * edges sit where nothing on screen marks them. [extra] adds shapes that are not layers, like the live selection a
 * new part joins. Hidden layers and [exclude] give nothing.
 */
fun snapTargetsIn(
    document: Document,
    frame: SnapFrame,
    exclude: LayerId?,
    extra: List<LayerShape> = emptyList(),
): SnapTargets {
    val x = mutableListOf<SnapLine>()
    val y = mutableListOf<SnapLine>()
    val points = mutableListOf<Point>()

    fun box(box: Rect) {
        x += SnapLine(box.left, box.top, box.bottom)
        x += SnapLine(box.right, box.top, box.bottom)
        y += SnapLine(box.top, box.left, box.right)
        y += SnapLine(box.bottom, box.left, box.right)
    }

    fun point(source: Point) {
        val p = frame.toFrame(source)
        x += SnapLine(p.x, p.y, p.y)
        y += SnapLine(p.y, p.x, p.x)
        points += p
    }

    val shapes = document.layers.filter { !it.hidden && it.id != exclude }.map { it.shape } + extra
    for (shape in shapes) {
        when (shape) {
            is LayerShape.Stroke -> {
                if (shape.points.isEmpty()) continue
                shape.points.first().let(::point)
                if (shape.points.size > 1) point(shape.points.last())
                if (shape.isStraightAlong(frame)) box(shape.barBox(frame))
            }

            is LayerShape.Region -> {
                for (part in shape.parts) {
                    if (part.op != CombineOp.Add) continue
                    when (val primitive = part.primitive) {
                        is RegionPrimitive.Rectangle -> {
                            if (aligned(primitive.rotationDegrees, frame.degrees)) {
                                primitive.extentIn(frame)?.let(::box)
                            } else {
                                primitive.corners().forEach(::point)
                            }
                        }

                        is RegionPrimitive.Ellipse -> {
                            if (aligned(primitive.rotationDegrees, frame.degrees)) primitive.extentIn(frame)?.let(::box)
                        }

                        is RegionPrimitive.Polygon -> {
                            primitive.points.forEach(::point)
                        }

                        is RegionPrimitive.Lasso -> {
                            Unit
                        }
                    }
                }
            }
        }
    }
    return SnapTargets(x, y, points)
}

/**
 * A rectangle or ellipse dragged from [anchor] to [finger], upright in [frame]. With [targets] from
 * [snapTargetsIn] in the same frame, each edge snaps on its own within [tolerance] image pixels.
 */
fun drawnPrimitive(
    shape: SelectionShape,
    anchor: Point,
    finger: Point,
    frame: SnapFrame,
    targets: SnapTargets? = null,
    tolerance: Float = 0f,
): PrimitiveSnap {
    require(shape == SelectionShape.Rectangle || shape == SelectionShape.Ellipse) { "Only rectangles and ellipses are dragged out" }
    val box = Rect.of(listOf(frame.toFrame(anchor), frame.toFrame(finger)))
    val snap = targets?.let { snapResize(box, BoxEdge.entries.toSet(), it.near(box, tolerance), tolerance) }
    val result = snap?.box ?: box
    val center = frame.fromFrame(result.center)
    val primitive =
        if (shape == SelectionShape.Rectangle) {
            RegionPrimitive.Rectangle(center, result.width, result.height, frame.degrees)
        } else {
            RegionPrimitive.Ellipse(center, result.width, result.height, frame.degrees)
        }
    return PrimitiveSnap(primitive, snap?.guides.orEmpty().map { it.fromFrame(frame) }, snap?.snapped == true)
}

/** A polygon corner placed at [point], snapped in [frame] on each axis on its own. */
fun snapCorner(
    point: Point,
    frame: SnapFrame,
    targets: SnapTargets?,
    tolerance: Float,
): PointSnap {
    if (targets == null) return PointSnap(point, emptyList(), false)
    val at = frame.toFrame(point)
    val snap = snapPoint(at, targets.near(Rect(at.x, at.y, at.x, at.y), tolerance), tolerance)
    if (!snap.snapped) return PointSnap(point, emptyList(), false)
    return PointSnap(frame.fromFrame(snap.point), snap.guides.map { it.fromFrame(frame) }, true)
}

/** Moves a region by [delta] source pixels, then snaps its box in [frame] as [snapMove] does. */
fun moveRegion(
    parts: List<RegionPart>,
    delta: Point,
    frame: SnapFrame,
    targets: SnapTargets? = null,
    tolerance: Float = 0f,
): RegionSnap {
    val moved = parts.translated(delta)
    val box = regionBox(moved, frame)
    if (targets == null || box == null) return RegionSnap(moved, emptyList(), false)
    val snap = snapMove(box, targets.near(box, tolerance), tolerance)
    if (!snap.snapped) return RegionSnap(moved, emptyList(), false)
    val shift = frame.fromFrame(Point(snap.box.left - box.left, snap.box.top - box.top))
    return RegionSnap(moved.translated(shift), snap.guides.map { it.fromFrame(frame) }, true)
}

/** The region's box in [frame], from its Add parts, in that frame's coordinates. */
fun regionBox(
    parts: List<RegionPart>,
    frame: SnapFrame,
): Rect? =
    parts
        .filter { it.op == CombineOp.Add }
        .mapNotNull { it.primitive.extentIn(frame) }
        .reduceOrNull(Rect::union)

/** The four corners, then the middles of the four sides, of the region's box in [frame], in source pixels. */
fun regionHandles(
    parts: List<RegionPart>,
    frame: SnapFrame,
): List<RegionHandle> {
    val box = regionBox(parts, frame) ?: return emptyList()
    val mid = box.center
    return listOf(
        RegionHandle(setOf(BoxEdge.Left, BoxEdge.Top), Point(box.left, box.top)),
        RegionHandle(setOf(BoxEdge.Right, BoxEdge.Top), Point(box.right, box.top)),
        RegionHandle(setOf(BoxEdge.Right, BoxEdge.Bottom), Point(box.right, box.bottom)),
        RegionHandle(setOf(BoxEdge.Left, BoxEdge.Bottom), Point(box.left, box.bottom)),
        RegionHandle(setOf(BoxEdge.Top), Point(mid.x, box.top)),
        RegionHandle(setOf(BoxEdge.Right), Point(box.right, mid.y)),
        RegionHandle(setOf(BoxEdge.Bottom), Point(mid.x, box.bottom)),
        RegionHandle(setOf(BoxEdge.Left), Point(box.left, mid.y)),
    ).map { it.copy(position = frame.fromFrame(it.position)) }
}

/**
 * Drags the [edges] of the region's box in [frame] to [finger] and stretches every part with them. An edge stops
 * [MIN_LAYER_SIZE] short of the opposite one rather than passing it, and sooner when a narrower part would fall below
 * that size, so every result is a region the editor keeps. With [targets], the moving edges snap as
 * [snapResize] does. A rectangle or ellipse turned against the frame keeps its rotation and stretches along its own
 * axes by the frame's stretch measured on them, which is close for small turns and keeps it a rectangle or ellipse.
 */
fun resizeRegion(
    parts: List<RegionPart>,
    frame: SnapFrame,
    edges: Set<BoxEdge>,
    finger: Point,
    targets: SnapTargets? = null,
    tolerance: Float = 0f,
): RegionSnap {
    val box = regionBox(parts, frame) ?: return RegionSnap(parts, emptyList(), false)
    val at = frame.toFrame(finger)
    val wanted =
        Rect(
            left = if (BoxEdge.Left in edges) minOf(at.x, box.right - MIN_LAYER_SIZE) else box.left,
            top = if (BoxEdge.Top in edges) minOf(at.y, box.bottom - MIN_LAYER_SIZE) else box.top,
            right = if (BoxEdge.Right in edges) maxOf(at.x, box.left + MIN_LAYER_SIZE) else box.right,
            bottom = if (BoxEdge.Bottom in edges) maxOf(at.y, box.top + MIN_LAYER_SIZE) else box.bottom,
        )
    val snap = targets?.let { snapResize(wanted, edges, it.near(wanted, tolerance), tolerance) }
    val result = snap?.box ?: wanted

    fun fit(to: Rect) = parts.map { it.copy(primitive = it.primitive.fitted(box, to, frame)) }
    val fitted = fit(result)
    if (fitted.isValidRegion() || !parts.isValidRegion()) {
        return RegionSnap(fitted, snap?.guides.orEmpty().map { it.fromFrame(frame) }, snap?.snapped == true)
    }
    // A part narrower than the box reaches the floor first, so the edges stop where that part keeps 1 pixel
    var low = 0f
    var high = 1f
    repeat(FLOOR_STEPS) {
        val mid = (low + high) / 2f
        if (fit(result.towards(box, mid)).isValidRegion()) high = mid else low = mid
    }
    return RegionSnap(fit(result.towards(box, high)), emptyList(), false)
}

private fun Rect.towards(
    other: Rect,
    fraction: Float,
): Rect =
    Rect(
        left = left + (other.left - left) * fraction,
        top = top + (other.top - top) * fraction,
        right = right + (other.right - right) * fraction,
        bottom = bottom + (other.bottom - bottom) * fraction,
    )

/** Halvings in the search for the smallest box that keeps every part, about a millionth of the drag. */
private const val FLOOR_STEPS = 20

/** A stroke after a snap, with the guides to draw in source pixels. */
data class StrokeSnap(
    val stroke: LayerShape.Stroke,
    val guides: List<Segment>,
    val snapped: Boolean,
)

/**
 * The frame along a bar, a stroke the ruler drew, or null for a freehand stroke, which never snaps because moving one
 * end would kink it, and for a ruler tap, which has no direction.
 */
fun barFrame(stroke: LayerShape.Stroke): SnapFrame? {
    if (!stroke.ruler || stroke.points.size < 2) return null
    val start = stroke.points.first()
    val end = stroke.points.last()
    if (start.distanceTo(end) < MIN_LAYER_SIZE) return null
    return SnapFrame((atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble()) * 180.0 / PI).toFloat())
}

/**
 * Moves a stroke by [delta]. A bar then snaps in its own frame, as frame 18 asks: its ends along it, and its sides
 * across it, as [snapMove] does with the box from its ends and its width. [targets] come from [snapTargetsIn] in
 * [barFrame], without the bar itself. A freehand stroke only moves.
 */
fun moveStroke(
    stroke: LayerShape.Stroke,
    delta: Point,
    targets: SnapTargets? = null,
    tolerance: Float = 0f,
): StrokeSnap {
    val moved = stroke.copy(points = stroke.points.map { it + delta })
    val frame = barFrame(moved)
    if (targets == null || frame == null) return StrokeSnap(moved, emptyList(), false)
    val along = moved.points.map(frame::toFrame)
    val line = along.first().y
    val box = Rect(along.minOf { it.x }, line - moved.width / 2f, along.maxOf { it.x }, line + moved.width / 2f)
    val snap = snapMove(box, targets.near(box, tolerance), tolerance)
    if (!snap.snapped) return StrokeSnap(moved, emptyList(), false)
    val shift = frame.fromFrame(Point(snap.box.left - box.left, snap.box.top - box.top))
    return StrokeSnap(moved.copy(points = moved.points.map { it + shift }), snap.guides.map { it.fromFrame(frame) }, true)
}

/**
 * Drags the start or end of a bar along it to [finger], as [extendStrokeEnd] does. The dragged end then slides along
 * the bar to a feature within [tolerance] along it, the one nearest the bar's line across, so it never bends off the
 * line, as a ruler bar's end does while it is drawn. [targets] come from [snapTargetsIn] in [barFrame].
 */
fun dragStrokeEnd(
    stroke: LayerShape.Stroke,
    atStart: Boolean,
    finger: Point,
    targets: SnapTargets? = null,
    tolerance: Float = 0f,
): StrokeSnap {
    val frame = barFrame(stroke)
    val dragged = extendStrokeEnd(stroke, atStart, finger).value
    if (targets == null || frame == null) return StrokeSnap(dragged, emptyList(), false)
    val end = frame.toFrame(if (atStart) dragged.points.first() else dragged.points.last())
    // Frame 18's rule: of the features within reach along the bar, the one nearest its line across
    val feature =
        targets.points
            .filter { abs(it.x - end.x) <= tolerance }
            .minWithOrNull(compareBy<Point> { abs(it.y - end.y) }.thenBy { abs(it.x - end.x) })
            ?: return StrokeSnap(dragged, emptyList(), false)
    val slid = extendStrokeEnd(stroke, atStart, frame.fromFrame(Point(feature.x, end.y))).value
    val guide = Segment(frame.fromFrame(Point(feature.x, end.y)), frame.fromFrame(feature))
    return StrokeSnap(slid, listOf(guide), true)
}

/**
 * Frame 10's side handles on a bar. The side on the [right] of the bar, looking from its start to its end, or the one on
 * its left, moves across the bar to [finger], and the other side stays put. So the width changes, and both ends shift
 * across by half the change. The width stays at least [MIN_LAYER_SIZE]. A stroke that is not a bar comes back as it is.
 */
fun dragBarSide(
    stroke: LayerShape.Stroke,
    right: Boolean,
    finger: Point,
): LayerShape.Stroke {
    val frame = barFrame(stroke)
    if (frame == null || !finger.isFinite) return stroke
    val half = stroke.width / 2f
    val line = frame.toFrame(stroke.points.first()).y
    val across = frame.toFrame(finger).y
    // The frame's y runs to the bar's right
    val width = (if (right) across - (line - half) else line + half - across).coerceAtLeast(MIN_LAYER_SIZE)
    val shift = frame.fromFrame(Point(0f, if (right) width / 2f - half else half - width / 2f))
    return stroke.copy(points = stroke.points.map { it + shift }, width = width)
}

fun List<RegionPart>.translated(delta: Point): List<RegionPart> = map { it.copy(primitive = it.primitive.translated(delta)) }

private fun Segment.fromFrame(frame: SnapFrame): Segment = Segment(frame.fromFrame(start), frame.fromFrame(end))

/**
 * Drops point features that lie away from [box] across the line they offer, so a stroke end far above a box does not
 * catch its side edge. Edges of shapes keep their whole line, since that line is drawn.
 */
private fun SnapTargets.near(
    box: Rect,
    tolerance: Float,
): SnapTargets =
    copy(
        x = x.filter { it.from != it.to || it.from in (box.top - tolerance)..(box.bottom + tolerance) },
        y = y.filter { it.from != it.to || it.from in (box.left - tolerance)..(box.right + tolerance) },
    )

/** A bar's box in [frame]: half its width out across it, and along it only past round caps, where something is drawn. */
private fun LayerShape.Stroke.barBox(frame: SnapFrame): Rect {
    val box = Rect.of(points.map(frame::toFrame))
    val half = width / 2f
    val cap = if (caps == EndCaps.Round) half else 0f
    return if (box.width >= box.height) {
        Rect(box.left - cap, box.top - half, box.right + cap, box.bottom + half)
    } else {
        Rect(box.left - half, box.top - cap, box.right + half, box.bottom + cap)
    }
}

/** Within half a degree of the frame or a quarter turn off it. */
private fun aligned(
    degrees: Float,
    frameDegrees: Float,
): Boolean {
    val off = (degrees.toDouble() - frameDegrees).mod(90.0)
    return off < ALIGNED_DEGREES || off > 90.0 - ALIGNED_DEGREES
}

/** A bar along an axis of [frame], like a ruler bar drawn along the same ruler. */
private fun LayerShape.Stroke.isStraightAlong(frame: SnapFrame): Boolean =
    barFrame(this)?.let { aligned(it.degrees, frame.degrees) } == true

private fun RegionPrimitive.Rectangle.corners(): List<Point> {
    val a = width / 2f
    val b = height / 2f
    return listOf(Point(-a, -b), Point(a, -b), Point(a, b), Point(-a, b)).map { center + it.turned(rotationDegrees) }
}

/** The primitive's box in [frame]. */
internal fun RegionPrimitive.extentIn(frame: SnapFrame): Rect? =
    when (this) {
        is RegionPrimitive.Rectangle -> {
            Rect.of(corners().map(frame::toFrame))
        }

        is RegionPrimitive.Ellipse -> {
            val radians = (rotationDegrees - frame.degrees) * PI / 180.0
            val a = abs(width) / 2.0
            val b = abs(height) / 2.0
            val c = cos(radians)
            val s = sin(radians)
            val halfWidth = sqrt(a * a * c * c + b * b * s * s).toFloat()
            val halfHeight = sqrt(a * a * s * s + b * b * c * c).toFloat()
            val mid = frame.toFrame(center)
            Rect(mid.x - halfWidth, mid.y - halfHeight, mid.x + halfWidth, mid.y + halfHeight)
        }

        is RegionPrimitive.Lasso -> {
            if (points.isEmpty()) null else Rect.of(points.map(frame::toFrame))
        }

        is RegionPrimitive.Polygon -> {
            if (points.isEmpty()) null else Rect.of(points.map(frame::toFrame))
        }
    }

/** Maps the primitive from box [from] to box [to], both in [frame]. */
private fun RegionPrimitive.fitted(
    from: Rect,
    to: Rect,
    frame: SnapFrame,
): RegionPrimitive {
    val sx = if (from.width > 0f) to.width / from.width else 1f
    val sy = if (from.height > 0f) to.height / from.height else 1f

    fun map(point: Point): Point {
        val p = frame.toFrame(point)
        return frame.fromFrame(Point(to.left + (p.x - from.left) * sx, to.top + (p.y - from.top) * sy))
    }

    fun stretch(degrees: Float): Pair<Float, Float> {
        val radians = (degrees - frame.degrees) * PI / 180.0
        val c = cos(radians)
        val s = sin(radians)
        return hypot(sx * c, sy * s).toFloat() to hypot(sx * s, sy * c).toFloat()
    }
    return when (this) {
        is RegionPrimitive.Rectangle -> {
            val (along, across) = stretch(rotationDegrees)
            copy(center = map(center), width = width * along, height = height * across)
        }

        is RegionPrimitive.Ellipse -> {
            val (along, across) = stretch(rotationDegrees)
            copy(center = map(center), width = width * along, height = height * across)
        }

        is RegionPrimitive.Lasso -> {
            copy(points = points.map(::map))
        }

        is RegionPrimitive.Polygon -> {
            copy(points = points.map(::map))
        }
    }
}

/** Turns a vector clockwise by [degrees]. */
private fun Point.turned(degrees: Float): Point {
    if (degrees == 0f) return this
    val radians = degrees * PI / 180.0
    val c = cos(radians)
    val s = sin(radians)
    return Point((x * c - y * s).toFloat(), (x * s + y * c).toFloat())
}

private const val ALIGNED_DEGREES: Double = 0.5
private const val REACH: Double = 1000.0
