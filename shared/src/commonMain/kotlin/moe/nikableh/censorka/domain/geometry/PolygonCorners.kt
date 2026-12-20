package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.CombineOp
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RedactionStyle
import moe.nikableh.censorka.domain.document.RegionPart
import moe.nikableh.censorka.domain.document.RegionPrimitive

/** A polygon has at least this many corners, so removing one stops here. */
const val MIN_POLYGON_CORNERS: Int = 3

/** Corners after a drag, with the guides of the snapped corner. */
data class CornerSnap(
    val points: List<Point>,
    val guides: List<Segment>,
)

/**
 * The polygon of a region that is one Add polygon part and nothing else, the only shape whose corners the pointer
 * edits one by one. A grown polygon can split into several parts and stops being one.
 */
fun LayerShape.singlePolygon(): RegionPrimitive.Polygon? {
    val part = (this as? LayerShape.Region)?.parts?.singleOrNull() ?: return null
    return if (part.op == CombineOp.Add) part.primitive as? RegionPrimitive.Polygon else null
}

/** A region of one Add polygon part with [points] as its corners, drawn in [style]. */
fun polygonRegion(
    points: List<Point>,
    style: RedactionStyle,
): LayerShape.Region = LayerShape.Region(listOf(RegionPart(CombineOp.Add, RegionPrimitive.Polygon(points))), style)

/** The middle of each side, the side from corner i to the next first. */
fun sideMiddles(points: List<Point>): List<Point> =
    if (points.size < 2) emptyList() else points.indices.map { i -> (points[i] + points[(i + 1) % points.size]) * 0.5f }

/**
 * Moves corner [index] to [finger], snapped in [frame] on each axis as a corner being placed is. A move that would
 * leave the polygon with no area keeps the corners as they were, so every result is one the editor keeps.
 */
fun moveCorner(
    points: List<Point>,
    index: Int,
    finger: Point,
    frame: SnapFrame,
    targets: SnapTargets? = null,
    tolerance: Float = 0f,
): CornerSnap {
    if (index !in points.indices) return CornerSnap(points, emptyList())
    val snap = snapCorner(finger, frame, targets, tolerance)
    val moved = points.toMutableList().also { it[index] = snap.point }
    return if (RegionPrimitive.Polygon(moved).hasArea()) CornerSnap(moved, snap.guides) else CornerSnap(points, emptyList())
}

/** A new corner at [at] on the side after corner [afterIndex]. */
fun insertCorner(
    points: List<Point>,
    afterIndex: Int,
    at: Point,
): List<Point> = if (afterIndex !in points.indices) points else points.toMutableList().also { it.add(afterIndex + 1, at) }

/** The polygon without corner [index], or null when it has [MIN_POLYGON_CORNERS] or the rest would have no area. */
fun removeCorner(
    points: List<Point>,
    index: Int,
): List<Point>? {
    if (points.size <= MIN_POLYGON_CORNERS || index !in points.indices) return null
    val rest = points.filterIndexed { i, _ -> i != index }
    return rest.takeIf { RegionPrimitive.Polygon(it).hasArea() }
}
