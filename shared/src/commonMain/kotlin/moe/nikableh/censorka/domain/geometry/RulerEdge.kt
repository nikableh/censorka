package moe.nikableh.censorka.domain.geometry

/** Where the ruler lies on the image: the middle of its band and half the band's height, in source pixels. */
data class RulerPlace(
    val centre: Point,
    val halfHeight: Float,
)

/**
 * The finger's path through [points] with a pen [halfWidth] wide to each side held against the ruler at [place], which
 * lies along x in [frame]. The pen's side never crosses the ruler's edge, so where the finger goes over the band the
 * path runs straight along that edge, and everywhere else it is the finger's own.
 *
 * The edge is the one on the side the finger lands on, or the nearer one when it lands on the band, and it stays for the
 * whole path. A finger that goes on past the band's far side still draws along the first edge.
 */
fun alongRuler(
    points: List<Point>,
    frame: SnapFrame,
    place: RulerPlace,
    halfWidth: Float,
): List<Point> {
    if (points.isEmpty()) return points
    val middle = frame.toFrame(place.centre).y
    val inFrame = points.map(frame::toFrame)
    val side = if (inFrame.first().y < middle) -1f else 1f
    val nearest = middle + side * (place.halfHeight + halfWidth)

    fun clear(point: Point) = (point.y - nearest) * side >= 0f

    fun held(index: Int) = if (clear(inFrame[index])) points[index] else frame.fromFrame(inFrame[index].copy(y = nearest))
    val path = mutableListOf(held(0))
    for (i in 1..points.lastIndex) {
        val from = inFrame[i - 1]
        val to = inFrame[i]
        if (clear(from) != clear(to)) {
            // Without the point where the finger meets the edge, two samples far apart would cut the corner
            val part = (nearest - from.y) / (to.y - from.y)
            path += frame.fromFrame(Point(from.x + (to.x - from.x) * part, nearest))
        }
        path += held(i)
    }
    return path
}
