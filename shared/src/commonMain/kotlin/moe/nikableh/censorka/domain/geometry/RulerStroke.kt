package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/*
 * The ruler angle is measured on the image as shown: after flips, quarter turns and straighten, before the view
 * rotation. Strokes and snap targets are in source pixels. These functions take source points and map them through
 * the image transform, so a flip mirrors the ruler's direction on the source the way the user sees it.
 */

/** Two match angle points closer than this on screen give no angle. Divide by the view scale for image pixels. */
const val MATCH_MIN_DISTANCE_DP: Float = 16f

/** The match angle minimum in source pixels at [viewScale] dp per pixel: [MATCH_MIN_DISTANCE_DP] on screen, never under [MIN_MATCH_DISTANCE]. */
fun matchMinDistance(viewScale: Float): Float {
    val onScreen = if (viewScale.isFinite() && viewScale > 0f) MATCH_MIN_DISTANCE_DP / viewScale else 0f
    return maxOf(onScreen, MIN_MATCH_DISTANCE)
}

/** The ruler angle of the line through two source points, or null when they are closer than [minDistance] pixels. */
fun matchRulerAngle(
    from: Point,
    to: Point,
    imageSize: ImageSize,
    transform: ImageTransform,
    minDistance: Float = MIN_MATCH_DISTANCE,
): Float? = matchAngle(sourceToOutput(from, imageSize, transform), sourceToOutput(to, imageSize, transform), minDistance)

/** The ruler's direction at [rulerDegrees] as a unit vector in source pixels. */
fun rulerDirection(
    rulerDegrees: Float,
    imageSize: ImageSize,
    transform: ImageTransform,
): Point {
    val origin = sourceToOutput(Point.Zero, imageSize, transform)
    val radians = rulerDegrees * PI / 180.0
    val ahead = Point((origin.x + DIRECTION_REACH * cos(radians)).toFloat(), (origin.y - DIRECTION_REACH * sin(radians)).toFloat())
    val (x, y) = outputToSource(ahead, imageSize, transform)
    // The output frame is the source turned and mirrored, so lengths keep and normalizing only clears rounding
    val length = hypot(x, y)
    return Point(x / length, y / length)
}

/**
 * What a stroke drawn with the ruler on becomes: its points, the snap guides to draw and whether it snapped. [finger]
 * is the finger's point on the bar, where the loupe looks: its last point projected on the bar's line, or the end it
 * is pushing further. Null with no points.
 */
data class RulerStroke(
    val points: List<Point>,
    val guides: List<Segment>,
    val snapped: Boolean,
    val finger: Point? = null,
)

/**
 * Locks a stroke to the ruler, frames 7 and 7b. The bar lies on the ruler's line through where the finger landed and
 * runs between the furthest points the finger reached back and forward along it, the landing point included, so
 * moving back over the bar never shortens it and sideways movement is dropped. With [targets], the ends snap to the
 * [SnapTargets.points] of other layers measured in the ruler's frame, frame 18. The landing point snaps along the
 * ruler while it is still an end, and across it always, each on its own, and draws no guide. An end the finger pushed
 * further only slides along the line, from the finger point furthest out on its side, so the bar never bends off the
 * ruler. Its guide runs through the snapped end and every feature lined up with it, so on screen it tilts with the
 * ruler. [tolerance] is in image pixels.
 *
 * The app calls it on every move with the whole finger path for the live bar, and the editor calls it again on the
 * finished stroke, which gives the same points for raw finger points and for points this already returned.
 */
fun rulerStroke(
    points: List<Point>,
    rulerDegrees: Float,
    imageSize: ImageSize,
    transform: ImageTransform,
    targets: SnapTargets = SnapTargets.None,
    tolerance: Float = 0f,
): RulerStroke {
    if (points.isEmpty()) return RulerStroke(emptyList(), emptyList(), false)
    val axes = RulerAxes(rulerDirection(rulerDegrees, imageSize, transform))
    val features = targets.points.map { axes.coordinates(it) to it }
    val first = axes.coordinates(points.first())
    val startAlong = nearestFeature(first.along, features, tolerance) { it.along }
    val startAcross = nearestFeature(first.across, features, tolerance) { it.across }
    val startAt = RulerCoordinates(startAlong ?: first.along, startAcross ?: first.across)
    val start = points.first() + axes.shift(startAt.along - first.along, startAt.across - first.across)
    // Frames 7 and 18 draw no guide at the start, and a start in a column of bar starts would get one on almost every bar
    if (points.size == 1) return RulerStroke(listOf(start), emptyList(), startAlong != null || startAcross != null, start)
    val alongs = points.map { axes.coordinates(it).along }
    val back = pushedEnd(alongs.min().takeIf { it < first.along }, startAt.across, features, tolerance)
    val forward = pushedEnd(alongs.max().takeIf { it > first.along }, startAt.across, features, tolerance)

    fun onLine(along: Double): Point = start + axes.shift(along - startAt.along, 0.0)
    val backPoint = back?.let { onLine(it.along) } ?: start
    val forwardPoint = forward?.let { onLine(it.along) } ?: start
    val guides =
        listOfNotNull(
            back?.feature?.let { guide(backPoint, it, features, axes.across) { c -> c.along } },
            forward?.feature?.let { guide(forwardPoint, it, features, axes.across) { c -> c.along } },
        )
    // The landing point's own snap along counts only while it is an end
    val landingSnapped = startAcross != null || (startAlong != null && (back == null || forward == null))
    val snapped = landingSnapped || back?.feature != null || forward?.feature != null
    val last = alongs.last()
    val finger =
        when {
            forward != null && last == alongs.max() -> forwardPoint
            back != null && last == alongs.min() -> backPoint
            else -> onLine(last)
        }
    val ends = if (back != null && forward == null) listOf(start, backPoint) else listOf(backPoint, forwardPoint)
    if (ends[0] == ends[1]) return RulerStroke(listOf(ends[0]), guides, snapped, finger)
    return RulerStroke(ends, guides, snapped, finger)
}

/** Where an end the finger pushed past the landing point lies along the ruler, and the feature it snapped to. */
private class PushedEnd(
    val along: Double,
    val feature: Double?,
)

/** The end at [fingerAlong], the furthest the finger reached on its side, or null when it never went that way. */
private fun pushedEnd(
    fingerAlong: Double?,
    lineAcross: Double,
    features: List<Pair<RulerCoordinates, Point>>,
    tolerance: Float,
): PushedEnd? {
    if (fingerAlong == null) return null
    val feature = endFeature(fingerAlong, lineAcross, features, tolerance)
    return PushedEnd(feature ?: fingerAlong, feature)
}

/**
 * The along coordinate the end snaps to: of the features within reach along the ruler, the one nearest the bar's line
 * across it, so frame 18's end meets the bar directly above rather than a nearer end two rows up. A feature the finger
 * already sits on wins, so a stroke this returned relocks to itself.
 */
private fun endFeature(
    fingerAlong: Double,
    lineAcross: Double,
    features: List<Pair<RulerCoordinates, Point>>,
    tolerance: Float,
): Double? {
    val inReach = features.map { it.first }.filter { abs(it.along - fingerAlong) <= tolerance }
    val onFeature = inReach.filter { abs(it.along - fingerAlong) <= ON_FEATURE_EPSILON }
    return (onFeature.ifEmpty { inReach })
        .minWithOrNull(compareBy<RulerCoordinates> { abs(it.across - lineAcross) }.thenBy { abs(it.along - fingerAlong) })
        ?.along
}

/** A source point measured along the ruler's direction and across it, in source pixels from the source origin. */
private data class RulerCoordinates(
    val along: Double,
    val across: Double,
)

private class RulerAxes(
    direction: Point,
) {
    val along = direction
    val across = Point(-direction.y, direction.x)

    fun coordinates(point: Point): RulerCoordinates = RulerCoordinates(dot(point, along), dot(point, across))

    // A shift rather than a point rebuilt from coordinates, so a point that does not snap keeps its exact value
    fun shift(
        alongBy: Double,
        acrossBy: Double,
    ): Point = Point((alongBy * along.x + acrossBy * across.x).toFloat(), (alongBy * along.y + acrossBy * across.y).toFloat())
}

private fun dot(
    a: Point,
    b: Point,
): Double = a.x.toDouble() * b.x + a.y.toDouble() * b.y

/** The feature coordinate nearest [value], if one is within [tolerance]. */
private fun nearestFeature(
    value: Double,
    features: List<Pair<RulerCoordinates, Point>>,
    tolerance: Float,
    coordinate: (RulerCoordinates) -> Double,
): Double? =
    features
        .map { coordinate(it.first) }
        .filter { abs(it - value) <= tolerance }
        .minByOrNull { abs(it - value) }

/** The segment along [running] that covers [point] and every feature whose [coordinate] is [value]. */
private fun guide(
    point: Point,
    value: Double,
    features: List<Pair<RulerCoordinates, Point>>,
    running: Point,
    coordinate: (RulerCoordinates) -> Double,
): Segment {
    val lined = features.filter { abs(coordinate(it.first) - value) <= ALIGNED_EPSILON }.map { it.second } + point
    return Segment(lined.minBy { dot(it, running) }, lined.maxBy { dot(it, running) })
}

private const val ALIGNED_EPSILON: Double = 1e-3

// Wider than ALIGNED_EPSILON because a returned end went through Float, which rounds by up to 1e-4 px at 1000 px
private const val ON_FEATURE_EPSILON: Double = 1e-2

private const val DIRECTION_REACH: Double = 1000.0
