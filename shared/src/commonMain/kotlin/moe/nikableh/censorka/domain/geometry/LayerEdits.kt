package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.MergedPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath

/** No edit leaves a width or height below this many pixels. */
const val MIN_LAYER_SIZE: Float = 1f

/** The shape with every path changed by [path] and every primitive of an area, or the frame of an image, by [primitive]. */
internal fun LayerShape.mapped(
    path: (StrokePath) -> StrokePath,
    primitive: (RegionPrimitive) -> RegionPrimitive,
): LayerShape =
    when (this) {
        is LayerShape.Stroke -> {
            copy(
                paths = paths.map(path),
                merged = merged.map { MergedPart(it.shape.mapped(path, primitive), it.erases.map(path)) },
            )
        }

        is LayerShape.Region -> {
            copy(parts = parts.map { it.copy(primitive = primitive(it.primitive)) })
        }

        is LayerShape.Framed -> {
            framedBy(primitive(frame) as RegionPrimitive.Rectangle)
        }
    }

fun LayerShape.translated(delta: Point): LayerShape =
    mapped(
        path = { path -> path.copy(points = path.points.map { it + delta }) },
        primitive = { it.translated(delta) },
    )

fun LayerShape.Stroke.translated(delta: Point): LayerShape.Stroke = (this as LayerShape).translated(delta) as LayerShape.Stroke

fun RegionPrimitive.translated(delta: Point): RegionPrimitive =
    when (this) {
        is RegionPrimitive.Rectangle -> copy(center = center + delta)
        is RegionPrimitive.Ellipse -> copy(center = center + delta)
        is RegionPrimitive.Lasso -> copy(points = points.map { it + delta })
        is RegionPrimitive.Polygon -> copy(points = points.map { it + delta })
    }

/**
 * The point a layer turns about: the mean of the centres of its Add parts, where a rectangle or ellipse gives its
 * centre and an outline the mean of its points, or the mean of every point of a stroke layer's brush strokes. A merged
 * layer turns about the mean of that and of where each of its parts would turn. It turns with
 * the shape, so a turn and the same turn back land where they started, which the centre of an upright box would not,
 * since the box changes as the shape turns.
 */
fun LayerShape.rotationPivot(): Point? {
    val anchors =
        when (this) {
            is LayerShape.Stroke -> merged.mapNotNull { it.shape.rotationPivot() } + listOfNotNull(painted.flatMap { it.points }.mean())
            is LayerShape.Region -> parts.filter { it.op == CombineOp.Add }.mapNotNull { it.primitive.centre() }
            is LayerShape.Framed -> listOf(frame.center)
        }
    return anchors.mean()
}

/**
 * The shape turned [degrees] clockwise in source pixels about [pivot]. Rectangles and ellipses keep their size and add
 * the turn to their rotation, each stroke path turns its brush with it, and outlines and strokes turn their
 * points.
 */
fun LayerShape.rotated(
    pivot: Point,
    degrees: Float,
): LayerShape =
    mapped(
        path = { path ->
            path.copy(
                points = path.points.map { it.turnedAbout(pivot, degrees) },
                stampDegrees = halfTurnRange(path.stampDegrees + degrees),
                stretch = path.stretch?.let { it.copy(degrees = halfTurnRange(it.degrees + degrees)) },
            )
        },
        primitive = { it.rotated(pivot, degrees) },
    )

/**
 * A turn of [degrees] counterclockwise on screen, the way ruler angles count, as a clockwise turn in source pixels. A
 * flip mirrors the image, so the same turn on screen is the other way round in the source. Quarter turns and straighten
 * keep the direction. The mapping is its own inverse, so it also takes a source turn back to the screen.
 */
fun shownTurnToSource(
    degrees: Float,
    transform: ImageTransform,
): Float = if (transform.flipHorizontal != transform.flipVertical) degrees else -degrees

private fun RegionPrimitive.rotated(
    pivot: Point,
    degrees: Float,
): RegionPrimitive =
    when (this) {
        is RegionPrimitive.Rectangle -> {
            copy(center = center.turnedAbout(pivot, degrees), rotationDegrees = halfTurnRange(rotationDegrees + degrees))
        }

        is RegionPrimitive.Ellipse -> {
            copy(center = center.turnedAbout(pivot, degrees), rotationDegrees = halfTurnRange(rotationDegrees + degrees))
        }

        is RegionPrimitive.Lasso -> {
            copy(points = points.map { it.turnedAbout(pivot, degrees) })
        }

        is RegionPrimitive.Polygon -> {
            copy(points = points.map { it.turnedAbout(pivot, degrees) })
        }
    }

private fun RegionPrimitive.centre(): Point? =
    when (this) {
        is RegionPrimitive.Rectangle -> center
        is RegionPrimitive.Ellipse -> center
        is RegionPrimitive.Lasso -> points.mean()
        is RegionPrimitive.Polygon -> points.mean()
    }

private fun List<Point>.mean(): Point? {
    if (isEmpty()) return null
    var x = 0.0
    var y = 0.0
    for (point in this) {
        x += point.x
        y += point.y
    }
    return Point((x / size).toFloat(), (y / size).toFloat())
}

/** [degrees] in -180 until 180, so turning round and round never piles up an angle that loses precision. */
fun halfTurnRange(degrees: Float): Float = (degrees + HALF_TURN).mod(FULL_TURN) - HALF_TURN

private const val HALF_TURN = 180f
private const val FULL_TURN = 360f

/**
 * The shape scaled by [factor] about [anchor], points and widths alike, so it keeps its look at the new size. The
 * factor stops where the thinnest path or area keeps [MIN_LAYER_SIZE], or at 1 when one is thinner already.
 */
fun LayerShape.scaled(
    anchor: Point,
    factor: Float,
): LayerShape {
    val by = if (factor.isFinite()) factor.coerceAtLeast(leastScale()) else 1f
    return mapped(
        path = { path -> path.copy(points = path.points.map { anchor + (it - anchor) * by }, width = held(path.width, by.toDouble())) },
        primitive = { it.scaled(anchor, by) },
    )
}

/** Scales the primitive by [factor] about [anchor] with no least size. */
internal fun RegionPrimitive.scaled(
    anchor: Point,
    factor: Float,
): RegionPrimitive {
    fun Point.scaled() = anchor + (this - anchor) * factor
    val by = factor.toDouble()
    return when (this) {
        is RegionPrimitive.Rectangle -> copy(center = center.scaled(), width = held(width, by), height = held(height, by))
        is RegionPrimitive.Ellipse -> copy(center = center.scaled(), width = held(width, by), height = held(height, by))
        is RegionPrimitive.Lasso -> copy(points = points.map { it.scaled() })
        is RegionPrimitive.Polygon -> copy(points = points.map { it.scaled() })
    }
}

fun LayerShape.Stroke.scaled(
    anchor: Point,
    factor: Float,
): LayerShape.Stroke = (this as LayerShape).scaled(anchor, factor) as LayerShape.Stroke

/** The smallest factor [scaled] takes. */
internal fun LayerShape.leastScale(): Float = leastFor(thinnest() ?: return 1f)

private fun LayerShape.thinnest(): Float? =
    when (this) {
        is LayerShape.Stroke -> {
            val beside = merged.flatMap { part -> listOfNotNull(part.shape.thinnest()) + part.erases.map { it.width } }
            (beside + paths.map { it.width }).minOrNull()
        }

        is LayerShape.Region -> {
            parts.mapNotNull { it.primitive.thinnest() }.minOrNull()
        }

        is LayerShape.Framed -> {
            frame.thinnest()
        }
    }

private fun RegionPrimitive.thinnest(): Float? =
    when (this) {
        is RegionPrimitive.Rectangle -> minOf(width, height)
        is RegionPrimitive.Ellipse -> minOf(width, height)
        is RegionPrimitive.Lasso, is RegionPrimitive.Polygon -> bounds()?.let { minOf(it.width, it.height) }
    }

internal fun LayerShape.isFinite(): Boolean =
    when (this) {
        is LayerShape.Stroke -> {
            (paths + merged.flatMap { it.erases }).all { path ->
                path.points.all { it.isFinite } && path.width.isFinite() && path.stampDegrees.isFinite() &&
                    path.stretch?.let { it.times.isFinite() && it.degrees.isFinite() } != false
            } && merged.all { it.shape.isFinite() }
        }

        is LayerShape.Region -> {
            parts.all { part ->
                when (val primitive = part.primitive) {
                    is RegionPrimitive.Rectangle -> finite(primitive.center, primitive.width, primitive.height, primitive.rotationDegrees)
                    is RegionPrimitive.Ellipse -> finite(primitive.center, primitive.width, primitive.height, primitive.rotationDegrees)
                    is RegionPrimitive.Lasso -> primitive.points.all { it.isFinite }
                    is RegionPrimitive.Polygon -> primitive.points.all { it.isFinite }
                }
            }
        }

        is LayerShape.Framed -> {
            finite(frame.center, frame.width, frame.height, frame.rotationDegrees)
        }
    }

private fun finite(
    center: Point,
    vararg numbers: Float,
): Boolean = center.isFinite && numbers.all { it.isFinite() }
