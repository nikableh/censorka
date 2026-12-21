package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.MergedPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath

/** No edit leaves a width, height or stroke end segment below this many pixels. */
const val MIN_LAYER_SIZE: Float = 1f

internal const val SAME_POINT: Double = 1e-4

/** How much of an asked edit happened. Anything short of all of it comes with the reason. */
sealed interface EditReach {
    data object Full : EditReach

    data class Partial(
        val reason: UnavailableReason,
    ) : EditReach

    data class None(
        val reason: UnavailableReason,
    ) : EditReach
}

data class EditResult<out T>(
    val value: T,
    val reach: EditReach,
)

/** Full when every piece moved fully, None when none moved, otherwise Partial with the first piece's reason. */
internal fun combineReaches(reaches: List<EditReach>): EditReach {
    val reason =
        when (val short = reaches.firstOrNull { it != EditReach.Full }) {
            null -> return EditReach.Full
            is EditReach.Partial -> short.reason
            is EditReach.None -> short.reason
            EditReach.Full -> error("Filtered out")
        }
    return if (reaches.all { it is EditReach.None }) EditReach.None(reason) else EditReach.Partial(reason)
}

/** A move that would push a coordinate past the float range comes back unchanged. */
fun nudge(
    layer: Layer,
    dx: Float,
    dy: Float,
): EditResult<Layer> {
    val shape = layer.shape.translated(Point(dx, dy))
    return if (shape.isFinite()) {
        EditResult(layer.copy(shape = shape), EditReach.Full)
    } else {
        EditResult(layer, EditReach.None(UnavailableReason.LayerOutOfRange))
    }
}

/** The shape with every path changed by [path] and every primitive of an area by [primitive]. */
private fun LayerShape.mapped(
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
        }
    return anchors.mean()
}

/**
 * The shape turned [degrees] clockwise in source pixels about [pivot]. Rectangles and ellipses keep their size and add
 * the turn to their rotation, each stroke path turns its flat cap stamp with it, and outlines and strokes turn their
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
            )
        },
        primitive = { it.rotated(pivot, degrees) },
    )

/** Turns [layer] by [degrees] clockwise in source pixels about its [rotationPivot]. A turn past the float range comes back unchanged. */
fun rotate(
    layer: Layer,
    degrees: Float,
): EditResult<Layer> {
    val pivot = layer.shape.rotationPivot()
    if (!degrees.isFinite() || pivot == null) return EditResult(layer, EditReach.None(UnavailableReason.LayerOutOfRange))
    val shape = layer.shape.rotated(pivot, degrees)
    return if (shape.isFinite()) {
        EditResult(layer.copy(shape = shape), EditReach.Full)
    } else {
        EditResult(layer, EditReach.None(UnavailableReason.LayerOutOfRange))
    }
}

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
 * Moves every edge outward by [amount] pixels, or inward when it is negative. Subtract parts of a region shrink while
 * the region grows, so the holes move outward with the rest. A grow never uncovers a pixel the layer covered and a
 * shrink never covers one it did not, so an outline that cannot move the full amount safely moves less or stays put,
 * and the reach says so with the reason. A lasso or polygon that crosses itself, like a freehand lasso that ends past
 * its start, may come back as several parts with the same op in place of its one part.
 */
fun growShrink(
    layer: Layer,
    amount: Float,
): EditResult<Layer> {
    val grown = layer.shape.grow(amount)
    return EditResult(layer.copy(shape = grown.value), grown.reach)
}

fun LayerShape.grow(amount: Float): EditResult<LayerShape> {
    if (!amount.isFinite()) return EditResult(this, EditReach.None(UnavailableReason.LayerOutOfRange))
    return when (this) {
        is LayerShape.Stroke -> {
            if (merged.isEmpty()) grownStroke(this, amount) else grownMerged(this, amount)
        }

        is LayerShape.Region -> {
            val grown = parts.map { it.primitive.grow(if (it.op == CombineOp.Add) amount else -amount) }
            val newParts = parts.zip(grown).flatMap { (part, primitives) -> primitives.value.map { part.copy(primitive = it) } }
            EditResult(copy(parts = newParts), combineReaches(grown.map { it.reach }))
        }
    }
}

/** A rectangle or an ellipse stays one primitive. An outline that crosses itself may split into several. */
fun RegionPrimitive.grow(amount: Float): EditResult<List<RegionPrimitive>> {
    if (!amount.isFinite()) return EditResult(listOf(this), EditReach.None(UnavailableReason.LayerOutOfRange))
    return when (this) {
        is RegionPrimitive.Rectangle -> {
            val width = grownSize(width, amount)
            val height = grownSize(height, amount)
            EditResult(listOf(copy(width = width.value, height = height.value)), combineReaches(listOf(width.reach, height.reach)))
        }

        is RegionPrimitive.Ellipse -> {
            val width = grownSize(width, amount)
            val height = grownSize(height, amount)
            EditResult(listOf(copy(width = width.value, height = height.value)), combineReaches(listOf(width.reach, height.reach)))
        }

        is RegionPrimitive.Lasso -> {
            offsetLoops(points, amount).let { loops -> EditResult(loops.value.map { RegionPrimitive.Lasso(it) }, loops.reach) }
        }

        is RegionPrimitive.Polygon -> {
            offsetLoops(points, amount).let { loops -> EditResult(loops.value.map { RegionPrimitive.Polygon(it) }, loops.reach) }
        }
    }
}

/**
 * The stroke layer scaled by [factor] about [anchor], points and widths alike, so it keeps its look at the new size.
 * The factor stops where the thinnest path or area keeps [MIN_LAYER_SIZE], or at 1 when one is thinner already.
 */
fun LayerShape.Stroke.scaled(
    anchor: Point,
    factor: Float,
): LayerShape.Stroke {
    val thinnest = thinnest() ?: return this
    val least = if (thinnest > 0f) minOf(1f, MIN_LAYER_SIZE / thinnest) else 1f
    val by = if (factor.isFinite()) factor.coerceAtLeast(least) else 1f

    fun Point.scaled() = anchor + (this - anchor) * by
    return mapped(
        path = { path -> path.copy(points = path.points.map { it.scaled() }, width = path.width * by) },
        primitive = {
            when (it) {
                is RegionPrimitive.Rectangle -> it.copy(center = it.center.scaled(), width = it.width * by, height = it.height * by)
                is RegionPrimitive.Ellipse -> it.copy(center = it.center.scaled(), width = it.width * by, height = it.height * by)
                is RegionPrimitive.Lasso -> it.copy(points = it.points.map { point -> point.scaled() })
                is RegionPrimitive.Polygon -> it.copy(points = it.points.map { point -> point.scaled() })
            }
        },
    ) as LayerShape.Stroke
}

private fun LayerShape.thinnest(): Float? =
    when (this) {
        is LayerShape.Stroke -> {
            val beside = merged.flatMap { part -> listOfNotNull(part.shape.thinnest()) + part.erases.map { it.width } }
            (beside + paths.map { it.width }).minOrNull()
        }

        is LayerShape.Region -> {
            parts.mapNotNull { it.primitive.thinnest() }.minOrNull()
        }
    }

private fun RegionPrimitive.thinnest(): Float? =
    when (this) {
        is RegionPrimitive.Rectangle -> minOf(width, height)
        is RegionPrimitive.Ellipse -> minOf(width, height)
        is RegionPrimitive.Lasso, is RegionPrimitive.Polygon -> bounds()?.let { minOf(it.width, it.height) }
    }

/**
 * The widest paths take [width] exactly and the others scale by the same factor, each at least [MIN_LAYER_SIZE] unless
 * it was thinner already. Erases keep their width.
 */
private fun LayerShape.Stroke.widestSetTo(width: Float): LayerShape.Stroke {
    val widest = widest
    if (width == widest) return this
    return copy(
        paths =
            paths.map {
                if (it.erases) return@map it
                val scaled = if (it.width == widest) width else (it.width * width / widest).coerceAtLeast(minOf(it.width, MIN_LAYER_SIZE))
                it.copy(width = scaled)
            },
    )
}

/**
 * Moves the start or end of [stroke] along its end tangent to the projection of [newEnd] onto it. The end segment
 * stays at least [MIN_LAYER_SIZE] long. A stroke with no two distinct points has no tangent and comes back unchanged,
 * and so does one of several paths, which has no one end.
 */
fun extendStrokeEnd(
    stroke: LayerShape.Stroke,
    atStart: Boolean,
    newEnd: Point,
): EditResult<LayerShape.Stroke> {
    val points = stroke.onlyPath
    val end =
        points?.let { strokeEnd(it.points, atStart) } ?: return EditResult(stroke, EditReach.None(UnavailableReason.StrokeHasNoDirection))
    val wanted = (newEnd.x - end.neighbour.x) * end.ux + (newEnd.y - end.neighbour.y) * end.uy
    val along = wanted.coerceAtLeast(MIN_LAYER_SIZE.toDouble())
    val moved = end.neighbour.offset(end.ux, end.uy, along)
    val reach =
        when {
            !moved.isFinite -> return EditResult(stroke, EditReach.None(UnavailableReason.LayerOutOfRange))
            along == wanted -> EditReach.Full
            moved == end.tip -> EditReach.None(UnavailableReason.LayerAtMinimumSize)
            else -> EditReach.Partial(UnavailableReason.LayerAtMinimumSize)
        }
    return EditResult(stroke.copy(paths = listOf(stroke.paths.single().copy(points = end.replace(points.points, moved)))), reach)
}

private fun grownSize(
    size: Float,
    amount: Float,
): EditResult<Float> {
    val wanted = size + 2 * amount
    val grown = wanted.coerceAtLeast(minOf(size, MIN_LAYER_SIZE))
    return when {
        !grown.isFinite() -> EditResult(size, EditReach.None(UnavailableReason.LayerOutOfRange))
        grown == wanted -> EditResult(grown, EditReach.Full)
        grown == size -> EditResult(size, EditReach.None(UnavailableReason.LayerAtMinimumSize))
        else -> EditResult(grown, EditReach.Partial(UnavailableReason.LayerAtMinimumSize))
    }
}

/**
 * The widest path's width changes by twice [amount] and the others scale with it, and each path changes at its ends. A growing end moves out by [amount] along its end
 * direction. A shrinking end is cut back along the path, because a freehand stroke has points closer together than one
 * step, until [MIN_LAYER_SIZE] of the path is left. What is left is part of the old path, so it covers nothing new.
 * Erases shrink while the strokes grow, as the Subtract parts of a region do, and one with no width left goes.
 */
private fun grownStroke(
    stroke: LayerShape.Stroke,
    amount: Float,
): EditResult<LayerShape.Stroke> {
    val widest = stroke.widest
    val width = grownSize(widest, amount)
    val paths = stroke.paths.map { if (it.erases) GrownPath(it.points) else grownPath(it.points, amount) }
    if (paths.any { path -> path.points.any { !it.isFinite } }) return EditResult(stroke, EditReach.None(UnavailableReason.LayerOutOfRange))
    val reach = combineReaches(listOf(width.reach) + paths.mapNotNull { it.cutReach })
    val taken = width.value - widest
    val moved =
        stroke.paths.zip(paths) { path, grown ->
            path.copy(points = grown.points, width = if (path.erases) path.width - taken else path.width)
        }
    val kept = moved.filter { !it.erases || it.width >= MIN_LAYER_SIZE }
    return EditResult(stroke.copy(paths = kept).widestSetTo(width.value), reach)
}

/**
 * Every part of a merged layer grown on its own by [amount], so each edge moves as far as the others. What was erased
 * since shrinks while they grow, as in [grownStroke].
 */
private fun grownMerged(
    stroke: LayerShape.Stroke,
    amount: Float,
): EditResult<LayerShape.Stroke> {
    fun List<StrokePath>.shrunk() = map { it.copy(width = it.width - 2 * amount) }.filter { it.width >= MIN_LAYER_SIZE }
    val shapes = stroke.merged.map { it.shape.grow(amount) }
    val merged = stroke.merged.zip(shapes) { part, shape -> MergedPart(shape.value, part.erases.shrunk()) }
    val erases = stroke.paths.takeWhile { it.erases }
    val since = stroke.paths.drop(erases.size)
    val grown = if (since.isEmpty()) null else grownStroke(LayerShape.Stroke(since), amount)
    return EditResult(
        stroke.copy(paths = erases.shrunk() + grown?.value?.paths.orEmpty(), merged = merged),
        combineReaches(shapes.map { it.reach } + listOfNotNull(grown?.reach)),
    )
}

/** A path after a grow. Only a cut can fall short, so [cutReach] is null when the path grew or has no ends to move. */
private class GrownPath(
    val points: List<Point>,
    val cutReach: EditReach? = null,
)

private fun grownPath(
    points: List<Point>,
    amount: Float,
): GrownPath {
    val ends = listOfNotNull(strokeEnd(points, atStart = true), strokeEnd(points, atStart = false))
    if (ends.isEmpty()) return GrownPath(points)
    if (amount >=
        0
    ) {
        return GrownPath(ends.fold(points) { moved, end -> end.replace(moved, end.tip.offset(end.ux, end.uy, amount.toDouble())) })
    }
    val wanted = -amount.toDouble()
    val length = points.zipWithNext().sumOf { (from, to) -> distance(from, to) }
    val cut = minOf(wanted, maxOf(0.0, (length - MIN_LAYER_SIZE) / 2))
    val reach =
        when (cut) {
            wanted -> EditReach.Full
            0.0 -> EditReach.None(UnavailableReason.LayerAtMinimumSize)
            else -> EditReach.Partial(UnavailableReason.LayerAtMinimumSize)
        }
    if (cut == 0.0) return GrownPath(points, reach)
    // The end is cut first, so both cuts are measured on the original path
    return GrownPath(
        points
            .keepFirst(length - cut)
            .asReversed()
            .keepFirst(length - 2 * cut)
            .reversed(),
        reach,
    )
}

/** The first [length] pixels of the path through these points. */
private fun List<Point>.keepFirst(length: Double): List<Point> {
    val kept = mutableListOf(first())
    var left = length
    for ((from, to) in zipWithNext()) {
        val step = distance(from, to)
        if (step >= left) {
            if (left > 0.0) kept += from.offset((to.x - from.x) / step, (to.y - from.y) / step, left)
            return kept
        }
        kept += to
        left -= step
    }
    return kept
}

/**
 * One end of a stroke. Points at the very end that sit on [tip] form a run that moves together. [neighbour]
 * is the first point past that run and (ux, uy) points from it to the end.
 */
private class StrokeEnd(
    val run: IntRange,
    val tip: Point,
    val neighbour: Point,
    val ux: Double,
    val uy: Double,
    val length: Double,
) {
    fun replace(
        points: List<Point>,
        point: Point,
    ): List<Point> = points.mapIndexed { index, old -> if (index in run) point else old }
}

private fun strokeEnd(
    points: List<Point>,
    atStart: Boolean,
): StrokeEnd? {
    if (points.size < 2) return null
    val order = if (atStart) points.indices else points.indices.reversed()
    val tip = points[order.first]
    val neighbourIndex = order.firstOrNull { distance(points[it], tip) > SAME_POINT } ?: return null
    val neighbour = points[neighbourIndex]
    val length = distance(tip, neighbour)
    val run = if (atStart) 0 until neighbourIndex else (neighbourIndex + 1)..points.lastIndex
    return StrokeEnd(run, tip, neighbour, (tip.x - neighbour.x) / length, (tip.y - neighbour.y) / length, length)
}

private fun LayerShape.isFinite(): Boolean =
    when (this) {
        is LayerShape.Stroke -> {
            (paths + merged.flatMap { it.erases }).all { path ->
                path.points.all { it.isFinite } && path.width.isFinite() && path.stampDegrees.isFinite()
            } && merged.all { it.shape.isFinite() }
        }

        is LayerShape.Region -> {
            parts.all { part ->
                when (val primitive = part.primitive) {
                    is RegionPrimitive.Rectangle -> primitive.center.isFinite && primitive.rotationDegrees.isFinite()
                    is RegionPrimitive.Ellipse -> primitive.center.isFinite && primitive.rotationDegrees.isFinite()
                    is RegionPrimitive.Lasso -> primitive.points.all { it.isFinite }
                    is RegionPrimitive.Polygon -> primitive.points.all { it.isFinite }
                }
            }
        }
    }
