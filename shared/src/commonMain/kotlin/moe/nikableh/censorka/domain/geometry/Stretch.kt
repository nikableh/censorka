package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Makes everything [times] as long along an axis [degrees] clockwise from the source x axis, and leaves the size across it. */
data class Stretch(
    val times: Float,
    val degrees: Float,
) {
    private val x = cos(degrees * PI / 180.0)
    private val y = sin(degrees * PI / 180.0)

    /** Where [point] goes when the source origin stays. */
    fun map(point: Point): Point = point.along(times - 1.0)

    fun unmap(point: Point): Point = point.along(1.0 / times - 1.0)

    fun about(
        anchor: Point,
        point: Point,
    ): Point = anchor + map(point - anchor)

    private fun Point.along(by: Double): Point {
        val reach = (this.x * this@Stretch.x + this.y * this@Stretch.y) * by
        return Point((this.x + reach * this@Stretch.x).toFloat(), (this.y + reach * this@Stretch.y).toFloat())
    }
}

/**
 * The shape stretched [by] about [anchor], brush widths and letters with it. It stops where the thinnest path or area
 * keeps [MIN_LAYER_SIZE], or changes nothing when one is thinner already. A rectangle turned against the axis would
 * come out slanted, so it becomes a polygon. An ellipse stays one.
 */
fun LayerShape.stretched(
    anchor: Point,
    by: Stretch,
): LayerShape {
    val times = if (by.times.isFinite()) by.times.coerceAtLeast(leastStretch(by.degrees)) else 1f
    if (times == 1f) return this
    val held = by.copy(times = times)
    return mapped(path = { it.stretched(anchor, held) }, primitive = { it.stretched(anchor, held) })
}

/**
 * The stroke layer with the [edges] of [box], its [strokeBox] in [frame], dragged to [finger], brush widths with it. The
 * edges across from them stay, and each way stops as [stretched] says.
 */
fun LayerShape.Stroke.resized(
    box: Rect,
    frame: SnapFrame,
    edges: Set<BoxEdge>,
    finger: Point,
): LayerShape {
    val at = frame.toFrame(finger)
    val anchor =
        frame.fromFrame(Point(if (BoxEdge.Left in edges) box.right else box.left, if (BoxEdge.Top in edges) box.bottom else box.top))
    val across =
        when {
            BoxEdge.Left in edges -> (box.right - at.x) / box.width
            BoxEdge.Right in edges -> (at.x - box.left) / box.width
            else -> 1f
        }
    val down =
        when {
            BoxEdge.Top in edges -> (box.bottom - at.y) / box.height
            BoxEdge.Bottom in edges -> (at.y - box.top) / box.height
            else -> 1f
        }
    return stretched(anchor, Stretch(across, frame.degrees)).stretched(anchor, Stretch(down, frame.degrees + 90f))
}

/** The least times [stretched] makes along the axis at [degrees]. */
internal fun LayerShape.leastStretch(degrees: Float): Float =
    when (this) {
        is LayerShape.Stroke -> {
            val beside = merged.flatMap { part -> part.erases.map { it.leastStretch(degrees) } + part.shape.leastStretch(degrees) }
            (beside + paths.map { it.leastStretch(degrees) }).max()
        }

        is LayerShape.Region -> {
            parts.maxOf { it.primitive.leastStretch(degrees) }
        }

        is LayerShape.Framed -> {
            frame.leastStretch(degrees)
        }
    }

/** How far the brush reaches from its middle along the unit vector [direction], as an ellipse does. Flat corners reach further. */
internal fun StrokePath.reachAlong(direction: Point): Float {
    val along = stretch?.map(direction) ?: return width / 2f
    return width / 2f * hypot(along.x, along.y)
}

/**
 * This path before its brush was stretched: drawn with a plain brush and then stretched, it covers what this one does.
 * So whatever measures a brush by its width measures this one.
 */
internal val StrokePath.plain: StrokePath
    get() = stretch?.let { copy(points = points.map(it::unmap), stretch = null) } ?: this

/**
 * How thick the line reads across the way it goes, which is its width until the brush is stretched. A bend counts by
 * the length of each way, and a dot by its shorter side.
 */
internal val StrokePath.thickness: Float
    get() {
        if (stretch == null) return width
        var length = 0.0
        var area = 0.0
        for ((a, b) in points.zipWithNext()) {
            val apart = a.distanceTo(b)
            if (apart == 0f) continue
            length += apart
            area += apart.toDouble() * 2 * reachAlong(Point((a.y - b.y) / apart, (b.x - a.x) / apart))
        }
        return if (length == 0.0) width else (area / length).toFloat()
    }

/**
 * The brush of the result is what [by] makes of this one. A stretch of a stretched brush turns it too, so the two come
 * out as one stretch of a square turned a new way.
 */
private fun StrokePath.stretched(
    anchor: Point,
    by: Stretch,
): StrokePath {
    fun side(at: Point): Point = by.map(stretch?.map(at) ?: at)
    val stamp = if (caps == EndCaps.Flat) stampDegrees else 0f
    val across = side(Point(1f, 0f).turned(stamp))
    val down = side(Point(0f, 1f).turned(stamp))
    val turn = atan2(across.y.toDouble() - down.x, across.x.toDouble() + down.y)
    val c = cos(turn)
    val s = sin(turn)
    // What is left without the turn is the same mirrored along its diagonal, so its axes stand square to each other
    val xx = across.x * c - down.x * s
    val xy = across.x * s + down.x * c
    val yy = across.y * s + down.y * c
    val middle = (xx + yy) / 2
    val half = (xx - yy) / 2
    val longer = middle + hypot(half, xy)
    val shorter = (stretch?.times ?: 1f).toDouble() * by.times / longer
    val even = longer < shorter * EVEN
    return copy(
        points = points.map { by.about(anchor, it) },
        width = held(width, if (even) sqrt(longer * shorter) else shorter),
        stampDegrees = if (caps == EndCaps.Flat) halfTurnRange((turn * 180.0 / PI).toFloat()) else stampDegrees,
        stretch = if (even) null else Stretch((longer / shorter).toFloat(), (atan2(xy, half) * 90.0 / PI).toFloat()),
    )
}

/** Solves for the stretch at which the shorter side of the new brush is [MIN_LAYER_SIZE]. */
private fun StrokePath.leastStretch(degrees: Float): Float {
    val turned = (degrees - (stretch?.degrees ?: degrees)) * PI / 180.0
    val along = cos(turned) * cos(turned)
    val longer = width.toDouble() * (stretch?.times ?: 1f)

    fun part(
        share: Double,
        side: Double,
    ): Double {
        val spare = side * side - MIN_LAYER_SIZE * MIN_LAYER_SIZE
        return if (share < 1e-6) {
            0.0
        } else if (spare <= SPARE) {
            Double.POSITIVE_INFINITY
        } else {
            share / spare
        }
    }
    val taken = part(along, longer) + part(1 - along, width.toDouble())
    return if (taken == Double.POSITIVE_INFINITY) 1f else (1.0 / sqrt(1.0 + 1.0 / taken)).toFloat()
}

/** Stretches the primitive [by] about [anchor] with no least size. */
internal fun RegionPrimitive.stretched(
    anchor: Point,
    by: Stretch,
): RegionPrimitive {
    if (by.times == 1f) return this
    return when (this) {
        is RegionPrimitive.Rectangle -> {
            val center = by.about(anchor, center)
            when (quarters(rotationDegrees, by.degrees)) {
                null -> RegionPrimitive.Polygon(corners().map { by.about(anchor, it) })
                0 -> copy(center = center, width = held(width, by.times.toDouble()), square = false)
                else -> copy(center = center, height = held(height, by.times.toDouble()), square = false)
            }
        }

        is RegionPrimitive.Ellipse -> {
            val center = by.about(anchor, center)
            when (quarters(rotationDegrees, by.degrees)) {
                null -> slanted(by).copy(center = center)
                0 -> copy(center = center, width = held(width, by.times.toDouble()), square = false)
                else -> copy(center = center, height = held(height, by.times.toDouble()), square = false)
            }
        }

        is RegionPrimitive.Lasso -> {
            copy(points = points.map { by.about(anchor, it) })
        }

        is RegionPrimitive.Polygon -> {
            copy(points = points.map { by.about(anchor, it) })
        }
    }
}

/** The ellipse a stretch along none of its own axes makes. Its width stays the axis nearer to where the old one went. */
private fun RegionPrimitive.Ellipse.slanted(by: Stretch): RegionPrimitive.Ellipse {
    val across = by.map(Point(1f, 0f).turned(rotationDegrees) * (width / 2f))
    val down = by.map(Point(0f, 1f).turned(rotationDegrees) * (height / 2f))
    val xx = across.x.toDouble() * across.x + down.x.toDouble() * down.x
    val xy = across.x.toDouble() * across.y + down.x.toDouble() * down.y
    val yy = across.y.toDouble() * across.y + down.y.toDouble() * down.y
    val longer = sqrt((xx + yy) / 2 + hypot((xx - yy) / 2, xy))
    val shorter = width.toDouble() * height / 4 * by.times / longer
    val axis = atan2(xy, (xx - yy) / 2) * 90.0 / PI
    val off = (axis - atan2(across.y, across.x) * 180.0 / PI + 90.0).mod(180.0) - 90.0
    val isWidth = abs(off) <= 45.0
    val turned = if (isWidth) axis else axis + 90.0
    val nearest = (turned - rotationDegrees + 90.0).mod(180.0) - 90.0
    return copy(
        width = (2 * if (isWidth) longer else shorter).toFloat(),
        height = (2 * if (isWidth) shorter else longer).toFloat(),
        rotationDegrees = halfTurnRange((rotationDegrees + nearest).toFloat()),
        square = false,
    )
}

private fun RegionPrimitive.leastStretch(degrees: Float): Float {
    val own =
        when (this) {
            is RegionPrimitive.Rectangle -> rotationDegrees
            is RegionPrimitive.Ellipse -> rotationDegrees
            is RegionPrimitive.Lasso, is RegionPrimitive.Polygon -> 0f
        }
    if (quarters(own, degrees) != null) return leastFor(extentIn(SnapFrame(degrees))?.width ?: return 1f)
    if (!hasArea()) return 1f
    var low = 0f
    var high = 1f
    repeat(LEAST_STEPS) {
        val mid = (low + high) / 2f
        if (stretched(Point.Zero, Stretch(mid, degrees)).hasArea()) high = mid else low = mid
    }
    return high
}

/** The least times a side [length] long takes. One scaled down to the least can come out a rounding error above it. */
internal fun leastFor(length: Float): Float = if (length > MIN_LAYER_SIZE + 1e-3f) MIN_LAYER_SIZE / length else 1f

/** [size] times [by], where a rounding error does not take it below [MIN_LAYER_SIZE]. */
internal fun held(
    size: Float,
    by: Double,
): Float {
    val scaled = (size * by).toFloat()
    return if (scaled < MIN_LAYER_SIZE && scaled > MIN_LAYER_SIZE - 1e-3f) minOf(size, MIN_LAYER_SIZE) else scaled
}

/** 0 when the two angles lie along one line, 1 when they are a quarter turn apart and null in between. */
private fun quarters(
    a: Float,
    b: Float,
): Int? {
    val off = (a.toDouble() - b).mod(180.0)
    return when {
        off < SAME_LINE || off > 180.0 - SAME_LINE -> 0
        abs(off - 90.0) < SAME_LINE -> 1
        else -> null
    }
}

private const val EVEN = 1 + 1e-4
private const val SPARE = 2e-3
private const val SAME_LINE = 5e-3

/** Halvings in the search for the least stretch, about a millionth of the size. */
private const val LEAST_STEPS = 20
