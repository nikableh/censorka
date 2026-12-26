package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.EndCaps
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.MergedPart
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.StrokePath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Takes layers from the photo flattened by some corners to the same photo flattened by others, where null corners are
 * the photo itself.
 *
 * What covers the photo still covers it after the change. A brush stroke stays a stroke with a round or square brush,
 * which in perspective covers a little more, and an erase or a Subtract part never takes off more than it did. A
 * rectangle becomes a polygon and an ellipse an outline of [RIM] points. What lies far outside the new page, towards the
 * line where the perspective ends, is cut there, since it has no place on the page.
 *
 * What has its own pixels has straight sides and keeps them. It goes where its centre goes, turned and scaled as the photo is there.
 */
class PageChange private constructor(
    private val through: Perspective,
    private val limits: List<Edge>,
    /** Set when the change only moves the image, so every shape stays what it is. */
    private val shift: Point?,
) {
    /** The shape on the new page, or null when none of it has a place there. */
    fun apply(shape: LayerShape): LayerShape? {
        if (shift != null) return shape.translated(shift)
        return when (shape) {
            is LayerShape.Stroke -> {
                val merged =
                    shape.merged.mapNotNull { part -> apply(part.shape)?.let { MergedPart(it, part.erases.flatMap(::strokes)) } }
                val paths = shape.paths.flatMap(::strokes).let { all -> if (merged.isEmpty()) all.dropWhile { it.erases } else all }
                if (paths.isEmpty() && merged.isEmpty()) null else LayerShape.Stroke(paths, merged)
            }

            is LayerShape.Region -> {
                val parts = shape.parts.mapNotNull(::part).dropWhile { it.op == CombineOp.Subtract }
                if (parts.isEmpty()) null else shape.copy(parts = parts)
            }

            is LayerShape.Framed -> {
                frame(shape.frame)?.let(shape::framedBy)
            }
        }
    }

    /** The nearest thing to the perspective at the frame's centre that keeps its corners square. */
    private fun frame(old: RegionPrimitive.Rectangle): RegionPrimitive.Rectangle? {
        if (cut(listOf(old.center), reach = 0.0, closed = false).isEmpty()) return null
        val x = old.center.x.toDouble()
        val y = old.center.y.toDouble()
        val at = through.map(x, y)
        val across = through.map(x + 1, y)
        val down = through.map(x, y + 1)
        val c = (across.x - at.x + down.y - at.y) / 2
        val s = (across.y - at.y - down.x + at.x) / 2
        val scale = hypot(c, s).toFloat()
        return old.copy(
            center = through.map(old.center),
            width = old.width * scale,
            height = old.height * scale,
            rotationDegrees = halfTurnRange(old.rotationDegrees + (atan2(s, c) * 180.0 / PI).toFloat()),
        )
    }

    private fun part(part: RegionPart): RegionPart? {
        // An added outline goes round the ellipse and a subtracted one stays inside it
        val rim = if (part.op == CombineOp.Add) 1 / cos(PI / RIM) else 1.0
        val primitive =
            when (val old = part.primitive) {
                is RegionPrimitive.Rectangle -> outline(old.corners())?.let { RegionPrimitive.Polygon(it) }
                is RegionPrimitive.Ellipse -> outline(old.outline(rim))?.let { RegionPrimitive.Lasso(it) }
                is RegionPrimitive.Lasso -> outline(old.points)?.let { RegionPrimitive.Lasso(it) }
                is RegionPrimitive.Polygon -> outline(old.points)?.let { RegionPrimitive.Polygon(it) }
            }
        return primitive?.let { part.copy(primitive = it) }
    }

    private fun outline(points: List<Point>): List<Point>? =
        cut(points, reach = 0.0, closed = true).map(through::map).takeIf { it.size >= 3 }

    /**
     * One path, or several where the perspective enlarges one end of it over [MAX_SPREAD] times as much as the other. Each
     * has the width that covers what it did at every point.
     */
    private fun strokes(path: StrokePath): List<StrokePath> {
        val points = cut(path.points, path.brush().maxOf { hypot(it.x, it.y) }, closed = false)
        if (points.isEmpty()) return emptyList()
        val sizes = points.map { path.halfWidthAt(it, path.turnAt(it)) }
        if (sizes.max() <= sizes.min() * MAX_SPREAD) return listOf(path.on(points))
        val runs = mutableListOf(mutableListOf(points.first()))
        var least = sizes.first()
        var most = least
        for (point in path.subdivided(points)) {
            val size = path.halfWidthAt(point, path.turnAt(point))
            runs.last() += point
            least = minOf(least, size)
            most = maxOf(most, size)
            if (most > least * MAX_SPREAD) {
                runs += mutableListOf(point)
                least = size
                most = size
            }
        }
        return runs.filterIndexed { i, run -> i == 0 || run.size > 1 }.map { path.on(it) }
    }

    /** The points after the first, with more between two where the brush grows much from one to the other. */
    private fun StrokePath.subdivided(points: List<Point>): List<Point> =
        points.zipWithNext().flatMap { (a, b) ->
            val from = halfWidthAt(a, turnAt(a))
            val to = halfWidthAt(b, turnAt(b))
            val pieces = if (maxOf(from, to) > minOf(from, to) * STEP_SPREAD) PIECES else 1
            (1..pieces).map { if (it == pieces) b else a + (b - a) * (it / pieces.toFloat()) }
        }

    private fun StrokePath.on(points: List<Point>): StrokePath {
        val turn = turnAt(points.first())
        val halves = points.map { halfWidthAt(it, turn) }
        return copy(
            points = points.map(through::map),
            width = (2 * if (erases) halves.min() else halves.max()).toFloat(),
            stampDegrees = halfTurnRange((stampDegrees + turn).toFloat()),
            stretch = stretch?.turned(turn),
        )
    }

    /** How far the brush turns at [point] to keep its longer side, or a side of a square, along what it lay along. A round one does not. */
    private fun StrokePath.turnAt(point: Point): Double {
        val along = stretch?.degrees ?: if (caps == EndCaps.Flat) stampDegrees else return 0.0
        val from = through.map(point)
        val to = through.map(point + Point(width * (stretch?.times ?: 1f) / 2f, 0f).turned(along))
        return atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble()) * 180.0 / PI - along
    }

    private fun Stretch.turned(by: Double): Stretch = copy(degrees = halfTurnRange((degrees + by).toFloat()))

    /**
     * Half the width of this brush turned by [turn] that covers at [point] all this one did there, or for an erase none but
     * what this one did.
     */
    private fun StrokePath.halfWidthAt(
        point: Point,
        turn: Double,
    ): Double {
        val centre = through.map(point.x.toDouble(), point.y.toDouble())
        val c = cos((stampDegrees + turn) * PI / 180.0)
        val s = sin((stampDegrees + turn) * PI / 180.0)
        val turned = stretch?.turned(turn)
        val rim =
            brush().map {
                val at = through.map(point.x + it.x, point.y + it.y)
                val away = Point((at.x - centre.x).toFloat(), (at.y - centre.y).toFloat())
                val plain = turned?.unmap(away) ?: away
                val x = plain.x.toDouble()
                val y = plain.y.toDouble()
                Spot(x * c + y * s, y * c - x * s)
            }
        val flat = caps == EndCaps.Flat
        if (!erases) return rim.maxOf { if (flat) maxOf(abs(it.x), abs(it.y)) else hypot(it.x, it.y) }
        return rim.indices.minOf { i ->
            val a = rim[i]
            val b = rim[(i + 1) % rim.size]
            val across = abs(b.x - a.x)
            val down = abs(b.y - a.y)
            abs(a.x * b.y - a.y * b.x) / if (flat) across + down else hypot(across, down)
        }
    }

    /** The brush's outline from its middle: its square, or a polygon round its circle, which for an erase is inside it, stretched as it is. */
    private fun StrokePath.brush(): List<Spot> {
        val corners = if (caps == EndCaps.Flat) 4 else BRUSH_RIM
        val radius =
            width / 2.0 *
                if (caps == EndCaps.Flat) {
                    sqrt(2.0)
                } else if (erases) {
                    1.0
                } else {
                    1 / cos(PI / BRUSH_RIM)
                }
        val start = if (caps == EndCaps.Flat) stampDegrees * PI / 180.0 + PI / 4 else 0.0
        return List(corners) { i ->
            val angle = start + 2 * PI * i / corners
            val at = Point((radius * cos(angle)).toFloat(), (radius * sin(angle)).toFloat())
            (stretch?.map(at) ?: at).let { Spot(it.x.toDouble(), it.y.toDouble()) }
        }
    }

    /** The part of a line or a [closed] outline that stays [reach] inside the limits. */
    private fun cut(
        points: List<Point>,
        reach: Double,
        closed: Boolean,
    ): List<Point> =
        limits.fold(points) { kept, edge ->
            val margin = reach * hypot(edge.nx, edge.ny)
            val rooms = kept.map { edge.room(it.x.toDouble(), it.y.toDouble()) - margin }
            if (rooms.all { it >= 0 }) return@fold kept
            buildList {
                for (i in kept.indices) {
                    if (rooms[i] >= 0) add(kept[i])
                    val next =
                        if (i < kept.lastIndex) {
                            i + 1
                        } else if (closed) {
                            0
                        } else {
                            break
                        }
                    if ((rooms[i] >= 0) != (rooms[next] >= 0)) {
                        add(kept[i] + (kept[next] - kept[i]) * (rooms[i] / (rooms[i] - rooms[next])).toFloat())
                    }
                }
            }
        }

    companion object {
        fun between(
            photoSize: ImageSize,
            from: PageCorners?,
            to: PageCorners?,
        ): PageChange {
            val toPhoto = from?.toPhoto(photoSize)
            val toPage = to?.toFlat(photoSize)
            val through =
                listOfNotNull(toPhoto, toPage).reduceOrNull(Perspective::then)
                    ?: return PageChange(identity(photoSize), emptyList(), Point.Zero)
            val oldPage = PageCorners.whole(from?.flatSize(photoSize) ?: photoSize).points
            val limits =
                listOfNotNull(
                    toPhoto?.let { it.depthEdge(it.farthest(oldPage)) },
                    toPage?.let { through.depthEdge(it.farthest(to.points), before = toPhoto) },
                )
            val moves = oldPage.map { corner -> through.map(corner) - corner }
            val shift = moves.first().takeIf { first -> moves.all { it.distanceTo(first) < SAME_PLACE } }
            return PageChange(through, limits, shift)
        }

        private fun identity(size: ImageSize) = PageCorners.whole(size).points.let { Perspective.between(it, it) }

        /** How deep a point may lie, from the nearest corner of [page]. */
        private fun Perspective.farthest(page: List<Point>): Double = page.minOf { depth(it.x.toDouble(), it.y.toDouble()) } / MAX_DEPTH

        /** An outline this many times deeper than the page's far corner lies about that many page lengths away. */
        private const val MAX_DEPTH = 16.0

        /** Pixels. */
        private const val SAME_PLACE = 1e-3f
        private const val MAX_SPREAD = 2.0
        private const val STEP_SPREAD = 1.2
        private const val PIECES = 32
        private const val RIM = 64
        private const val BRUSH_RIM = 32

        private fun RegionPrimitive.Ellipse.outline(scale: Double): List<Point> =
            List(RIM) { i ->
                val angle = 2 * PI * i / RIM
                val at = Point((width / 2 * scale * cos(angle)).toFloat(), (height / 2 * scale * sin(angle)).toFloat())
                center + at.turned(rotationDegrees)
            }
    }
}
