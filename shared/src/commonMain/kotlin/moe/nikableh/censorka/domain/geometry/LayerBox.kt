package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The shape's box in the image as shown, in output pixels from the top left of the crop: frame 19's X, Y, W and H.
 * A bar's flat caps end at its ends, unlike in [bounds], which only has to be large enough. Ellipses are measured on 64 points of their outline, close enough for whole pixel numbers.
 */
fun LayerShape.shownBounds(
    imageSize: ImageSize,
    transform: ImageTransform,
): Rect? {
    fun shown(point: Point): Point = sourceToOutput(point, imageSize, transform)
    return when (this) {
        is LayerShape.Stroke -> strokeBox(::shown)
        is LayerShape.Region -> paintedBox(::shown)
    }
}

/**
 * The box of what a stroke layer covers, in the frame [toFrame] takes its points to: each segment, with round joins and the
 * caps it has, or the corners of the outline that flat caps sweep along a freehand stroke. Erases cut it down to what
 * they left, and a layer they emptied keeps the box of its strokes, so it can still be found.
 */
fun LayerShape.Stroke.strokeBox(toFrame: (Point) -> Point): Rect? {
    val whole = paintedBox(toFrame) ?: return null
    if (!hasErases) return whole
    val left =
        sections
            .mapNotNull { part ->
                part.shape.paintedBox(toFrame)?.let { if (part.hasErases) Remains(part, toFrame).box(it) else it }
            }.reduceOrNull(Rect::union) ?: return whole

    // The search is only as fine as its smallest cell, so a side the erases left alone may come out a little off
    fun side(
        cut: Float,
        painted: Float,
    ) = if (abs(cut - painted) < SAME_SIDE) painted else cut
    return Rect(
        side(left.left, whole.left),
        side(left.top, whole.top),
        side(left.right, whole.right),
        side(left.bottom, whole.bottom),
    )
}

/** The box of the shape in the frame [toFrame] takes its points to, before any erase, and of an area's Add parts only. */
private fun LayerShape.paintedBox(toFrame: (Point) -> Point): Rect? =
    when (this) {
        is LayerShape.Stroke -> {
            (merged.mapNotNull { it.shape.paintedBox(toFrame) } + painted.mapNotNull { pathBox(it, toFrame) })
                .reduceOrNull(Rect::union)
        }

        is LayerShape.Region -> {
            val outline = parts.filter { it.op == CombineOp.Add }.flatMap { it.primitive.outline() }
            if (outline.isEmpty()) null else Rect.of(outline.map(toFrame))
        }
    }

private fun LayerShape.Stroke.pathBox(
    path: StrokePath,
    toFrame: (Point) -> Point,
): Rect? {
    val points = path.points
    if (points.isEmpty()) return null
    val half = path.width / 2f
    // The square's sides follow the source and its stamp angle, so a straightened frame tilts it
    if (path.sweepsSquare(ruler)) return Rect.of(path.sweep().flatMap { it.corners() }.map(toFrame))
    val at = points.map(toFrame)
    // A stroke that goes nowhere draws a dot with either cap
    if (at.all { it.distanceTo(at.first()) <= SAME_POINT }) return Rect.of(at).inflate(half)
    val segments =
        at.zipWithNext().filter { (from, to) -> from.distanceTo(to) > SAME_POINT }.flatMap { (from, to) ->
            val side = Point(from.y - to.y, to.x - from.x) * (half / from.distanceTo(to))
            listOf(from - side, from + side, to - side, to + side)
        }
    val round =
        at.filterIndexed { i, _ ->
            path.caps == EndCaps.Round || (i != 0 && i != at.lastIndex)
        }
    val box = Rect.of(segments)
    return if (round.isEmpty()) box else box.union(Rect.of(round).inflate(half))
}

/** A move of [delta] pixels in the image as shown, such as a nudge arrow, as a move in source pixels. */
fun shownDeltaToSource(
    delta: Point,
    imageSize: ImageSize,
    transform: ImageTransform,
): Point = outputToSource(delta, imageSize, transform) - outputToSource(Point.Zero, imageSize, transform)

/**
 * The move that takes this shape to [other], or null when [other] is not the same shape moved. Coordinates may differ
 * by [TRANSLATION_SLACK] pixels, since the app rebuilds a dragged shape through floats.
 */
fun LayerShape.translationTo(other: LayerShape): Point? {
    val delta = (other.anchor() ?: return null) - (anchor() ?: return null)
    return delta.takeIf { sameMoved(other, it) }
}

/** A point that moves with the shape. */
private fun LayerShape.anchor(): Point? =
    when (this) {
        is LayerShape.Stroke -> merged.firstOrNull()?.shape?.anchor() ?: paths.firstOrNull()?.points?.firstOrNull()
        is LayerShape.Region -> parts.firstOrNull()?.primitive?.anchor()
    }

private fun LayerShape.sameMoved(
    other: LayerShape,
    delta: Point,
): Boolean =
    when (this) {
        is LayerShape.Stroke -> {
            other is LayerShape.Stroke && paths.samePathsMoved(other.paths, delta) &&
                merged.allWith(other.merged) { a, b -> a.shape.sameMoved(b.shape, delta) && a.erases.samePathsMoved(b.erases, delta) }
        }

        is LayerShape.Region -> {
            other is LayerShape.Region && parts.allWith(other.parts) { a, b -> a.op == b.op && a.primitive.sameMoved(b.primitive, delta) }
        }
    }

private fun List<StrokePath>.samePathsMoved(
    other: List<StrokePath>,
    delta: Point,
): Boolean =
    allWith(other) { a, b ->
        a.width == b.width && a.caps == b.caps && a.stampDegrees == b.stampDegrees && a.points.size == b.points.size &&
            sameMoved(a.points, b.points, delta)
    }

/** True when both lists are as long and [same] holds for each pair. */
private fun <T> List<T>.allWith(
    other: List<T>,
    same: (T, T) -> Boolean,
): Boolean = size == other.size && zip(other).all { (a, b) -> same(a, b) }

/**
 * True when the primitive covers something: a rectangle or ellipse at least [MIN_LAYER_SIZE] each way, an outline
 * with three distinct points spanning that much each way. Every number must be finite.
 */
fun RegionPrimitive.hasArea(): Boolean =
    when (this) {
        is RegionPrimitive.Rectangle -> sizeOk(center, width, height, rotationDegrees)
        is RegionPrimitive.Ellipse -> sizeOk(center, width, height, rotationDegrees)
        is RegionPrimitive.Lasso -> outlineOk(points)
        is RegionPrimitive.Polygon -> outlineOk(points)
    }

/** A region the editor can keep: some parts, the first one Add, and every part with area. */
fun List<RegionPart>.isValidRegion(): Boolean = isNotEmpty() && first().op == CombineOp.Add && all { it.primitive.hasArea() }

const val TRANSLATION_SLACK: Float = 1e-2f

private fun sameMoved(
    from: List<Point>,
    to: List<Point>,
    delta: Point,
): Boolean = from.zip(to).all { (a, b) -> (a + delta).distanceTo(b) <= TRANSLATION_SLACK }

private fun RegionPrimitive.anchor(): Point =
    when (this) {
        is RegionPrimitive.Rectangle -> center
        is RegionPrimitive.Ellipse -> center
        is RegionPrimitive.Lasso -> points.firstOrNull() ?: Point.Zero
        is RegionPrimitive.Polygon -> points.firstOrNull() ?: Point.Zero
    }

private fun RegionPrimitive.sameMoved(
    other: RegionPrimitive,
    delta: Point,
): Boolean {
    fun close(
        a: Float,
        b: Float,
    ) = abs(a - b) <= TRANSLATION_SLACK
    return when (this) {
        is RegionPrimitive.Rectangle -> {
            other is RegionPrimitive.Rectangle &&
                sameMoved(listOf(center), listOf(other.center), delta) &&
                close(width, other.width) &&
                close(height, other.height) &&
                close(rotationDegrees, other.rotationDegrees)
        }

        is RegionPrimitive.Ellipse -> {
            other is RegionPrimitive.Ellipse &&
                sameMoved(listOf(center), listOf(other.center), delta) &&
                close(width, other.width) &&
                close(height, other.height) &&
                close(rotationDegrees, other.rotationDegrees)
        }

        is RegionPrimitive.Lasso -> {
            other is RegionPrimitive.Lasso && other.points.size == points.size && sameMoved(points, other.points, delta)
        }

        is RegionPrimitive.Polygon -> {
            other is RegionPrimitive.Polygon && other.points.size == points.size && sameMoved(points, other.points, delta)
        }
    }
}

private fun sizeOk(
    center: Point,
    width: Float,
    height: Float,
    rotation: Float,
): Boolean =
    center.isFinite && rotation.isFinite() && width.isFinite() && height.isFinite() && width >= MIN_LAYER_SIZE && height >= MIN_LAYER_SIZE

private fun outlineOk(points: List<Point>): Boolean {
    if (points.any { !it.isFinite }) return false
    if (points.distinct().size < 3) return false
    val box = Rect.of(points)
    return box.width >= MIN_LAYER_SIZE && box.height >= MIN_LAYER_SIZE
}

/** Points on the primitive's outline in source pixels: corners, or 64 points round an ellipse. */
internal fun RegionPrimitive.outline(): List<Point> =
    when (this) {
        is RegionPrimitive.Rectangle -> {
            val a = width / 2f
            val b = height / 2f
            listOf(-a to -b, a to -b, a to b, -a to b).map { (x, y) -> center + Point(x, y).turned(rotationDegrees) }
        }

        is RegionPrimitive.Ellipse -> {
            (0 until ELLIPSE_POINTS).map { i ->
                val t = 2.0 * PI * i / ELLIPSE_POINTS
                center + Point((width / 2.0 * cos(t)).toFloat(), (height / 2.0 * sin(t)).toFloat()).turned(rotationDegrees)
            }
        }

        is RegionPrimitive.Lasso -> {
            points
        }

        is RegionPrimitive.Polygon -> {
            points
        }
    }

private const val ELLIPSE_POINTS = 64
private const val SAME_SIDE = 1f
