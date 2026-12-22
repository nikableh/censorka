package moe.nikableh.censorka.domain.geometry

/**
 * A map from one plane to another that keeps straight lines straight, as a photo of a flat page does. Points past the
 * line where [depth] is 0 lie behind the camera and have no place on the other plane.
 */
class Perspective private constructor(
    private val m: DoubleArray,
) {
    fun map(point: Point): Point = map(point.x.toDouble(), point.y.toDouble()).let { Point(it.x.toFloat(), it.y.toFloat()) }

    internal fun map(
        x: Double,
        y: Double,
    ): Spot {
        val w = depth(x, y)
        return Spot(mapX(x, y, w), mapY(x, y, w))
    }

    // One pass over an image maps every pixel, so these allocate nothing. The last argument is the point's [depth]

    internal fun mapX(
        x: Double,
        y: Double,
        depth: Double,
    ): Double = (m[0] * x + m[1] * y + m[2]) / depth

    internal fun mapY(
        x: Double,
        y: Double,
        depth: Double,
    ): Double = (m[3] * x + m[4] * y + m[5]) / depth

    /** Over 0 for a point in front of the camera, and the less the more the map enlarges what is there. */
    internal fun depth(
        x: Double,
        y: Double,
    ): Double = m[6] * x + m[7] * y + m[8]

    /**
     * The points with a [depth] of at least [least]. When [before] took them to this plane they are the points it started
     * from, and this is the map of both.
     */
    internal fun depthEdge(
        least: Double,
        before: Perspective? = null,
    ): Edge {
        val (g, h, i) = before?.m?.drop(6) ?: listOf(0.0, 0.0, 1.0)
        return Edge(least * g - m[6], least * h - m[7], m[8] - least * i)
    }

    /** The 3 by 3 matrix of this map, row by row, for a drawing library. */
    fun rows(): List<Double> = m.asList()

    /** This map and then [next]. */
    fun then(next: Perspective): Perspective = Perspective(product(next.m, m))

    companion object {
        /** Takes the four corners [from] to those of [to]. Each list goes round a convex shape, in the same order. */
        fun between(
            from: List<Point>,
            to: List<Point>,
        ): Perspective {
            val raw = product(fromUnitSquare(to), inverse(fromUnitSquare(from)))
            val x = from.sumOf { it.x.toDouble() } / from.size
            val y = from.sumOf { it.y.toDouble() } / from.size
            // Any factor gives the same map, and this one puts the middle of the shape at a depth of 1
            val depth = raw[6] * x + raw[7] * y + raw[8]
            return Perspective(DoubleArray(raw.size) { raw[it] / depth })
        }

        private fun fromUnitSquare(quad: List<Point>): DoubleArray {
            val (a, b, c, d) = quad.map { Spot(it.x.toDouble(), it.y.toDouble()) }
            val dx1 = b.x - c.x
            val dx2 = d.x - c.x
            val dy1 = b.y - c.y
            val dy2 = d.y - c.y
            val sx = a.x - b.x + c.x - d.x
            val sy = a.y - b.y + c.y - d.y
            val det = dx1 * dy2 - dx2 * dy1
            val g = (sx * dy2 - dx2 * sy) / det
            val h = (dx1 * sy - sx * dy1) / det
            return doubleArrayOf(
                b.x - a.x + g * b.x,
                d.x - a.x + h * d.x,
                a.x,
                b.y - a.y + g * b.y,
                d.y - a.y + h * d.y,
                a.y,
                g,
                h,
                1.0,
            )
        }

        private fun product(
            a: DoubleArray,
            b: DoubleArray,
        ) = DoubleArray(9) { i -> (0..2).sumOf { k -> a[i / 3 * 3 + k] * b[k * 3 + i % 3] } }

        /** Up to a factor, which a perspective does not notice. */
        private fun inverse(m: DoubleArray) =
            doubleArrayOf(
                m[4] * m[8] - m[5] * m[7],
                m[2] * m[7] - m[1] * m[8],
                m[1] * m[5] - m[2] * m[4],
                m[5] * m[6] - m[3] * m[8],
                m[0] * m[8] - m[2] * m[6],
                m[2] * m[3] - m[0] * m[5],
                m[3] * m[7] - m[4] * m[6],
                m[1] * m[6] - m[0] * m[7],
                m[0] * m[4] - m[1] * m[3],
            )
    }
}
