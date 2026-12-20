package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.UnavailableReason
import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.Layer
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.LogScale
import moe.nikableh.censorka.domain.document.RegionPrimitive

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

fun LayerShape.translated(delta: Point): LayerShape =
    when (this) {
        is LayerShape.Stroke -> translated(delta)
        is LayerShape.Region -> copy(parts = parts.map { it.copy(primitive = it.primitive.translated(delta)) })
    }

fun LayerShape.Stroke.translated(delta: Point): LayerShape.Stroke =
    copy(
        paths =
            paths.map { path ->
                path.copy(
                    points =
                        path.points.map {
                            it +
                                delta
                        },
                )
            },
    )

fun RegionPrimitive.translated(delta: Point): RegionPrimitive =
    when (this) {
        is RegionPrimitive.Rectangle -> copy(center = center + delta)
        is RegionPrimitive.Ellipse -> copy(center = center + delta)
        is RegionPrimitive.Lasso -> copy(points = points.map { it + delta })
        is RegionPrimitive.Polygon -> copy(points = points.map { it + delta })
    }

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
            grownStroke(this, amount)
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

/** The width slider of frame 35, in image pixels. It ends at the image's longer side, where a stroke covers everything. */
fun strokeWidthScale(imageSize: ImageSize): LogScale =
    LogScale(MIN_LAYER_SIZE, maxOf(imageSize.width, imageSize.height).toFloat().coerceAtLeast(MIN_LAYER_SIZE + 1))

/**
 * Sets the widest path to [width] and scales the others by the same factor, each staying at least [MIN_LAYER_SIZE].
 * Anything that is not a stroke comes back as it is.
 */
fun setStrokeWidth(
    layer: Layer,
    width: Float,
): EditResult<Layer> {
    val shape = layer.shape as? LayerShape.Stroke ?: return EditResult(layer, EditReach.None(UnavailableReason.LayerIsNotAStroke))
    if (!width.isFinite()) return EditResult(layer, EditReach.None(UnavailableReason.LayerOutOfRange))
    val clamped = width.coerceAtLeast(MIN_LAYER_SIZE)
    val reach =
        when (clamped) {
            width -> EditReach.Full
            shape.widest -> EditReach.None(UnavailableReason.LayerAtMinimumSize)
            else -> EditReach.Partial(UnavailableReason.LayerAtMinimumSize)
        }
    return EditResult(layer.copy(shape = shape.widestSetTo(clamped)), reach)
}

/**
 * The widest paths take [width] exactly and the others scale by the same factor, each at least [MIN_LAYER_SIZE] unless
 * it was thinner already.
 */
private fun LayerShape.Stroke.widestSetTo(width: Float): LayerShape.Stroke {
    val widest = widest
    if (width == widest) return this
    return copy(
        paths =
            paths.map {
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
 */
private fun grownStroke(
    stroke: LayerShape.Stroke,
    amount: Float,
): EditResult<LayerShape.Stroke> {
    val widest = stroke.widest
    val width = grownSize(widest, amount)
    val paths = stroke.paths.map { grownPath(it.points, amount) }
    if (paths.any { path -> path.points.any { !it.isFinite } }) return EditResult(stroke, EditReach.None(UnavailableReason.LayerOutOfRange))
    val reach = combineReaches(listOf(width.reach) + paths.mapNotNull { it.cutReach })
    val moved = stroke.copy(paths = stroke.paths.zip(paths) { path, grown -> path.copy(points = grown.points) })
    return EditResult(moved.widestSetTo(width.value), reach)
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
            paths.all { path -> path.points.all { it.isFinite } && path.width.isFinite() }
        }

        is LayerShape.Region -> {
            parts.all { part ->
                when (val primitive = part.primitive) {
                    is RegionPrimitive.Rectangle -> primitive.center.isFinite
                    is RegionPrimitive.Ellipse -> primitive.center.isFinite
                    is RegionPrimitive.Lasso -> primitive.points.all { it.isFinite }
                    is RegionPrimitive.Polygon -> primitive.points.all { it.isFinite }
                }
            }
        }
    }
