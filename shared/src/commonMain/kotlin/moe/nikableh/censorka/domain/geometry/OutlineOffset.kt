package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.UnavailableReason
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.math.tan

/** Corners of a grown lasso or polygon reach at most this many times the grow amount from where they were. */
private const val MITER_LIMIT: Double = 4.0

/** Edges this close to doubling back have a normal sum too small to give the miter a direction. */
private const val SPIKE_NORMAL_SUM: Double = 1e-6

/** An offset outline closer than this to the original counts as touching it. */
private const val TOUCH_DISTANCE: Double = 1e-5

/** How many times a grow that fails the containment check is halved before the outline is left as it was. */
private const val OFFSET_TRIES: Int = 8

/** A shrink that cannot go the full amount stops on a whole multiple of this many pixels. */
private const val SHRINK_STEP: Double = 1.0 / 1024

/**
 * How much deeper [ShrinkFloor] looks. A hair under half of [MIN_LAYER_SIZE], so an outline stopped exactly at
 * [shrinkLimit], which collapses half a pixel deeper, still passes. A part may come out half of [SHRINK_STEP] short
 * of a pixel.
 */
private const val FLOOR_LOOKAHEAD: Double = MIN_LAYER_SIZE / 2.0 - SHRINK_STEP / 4

/** Radians short of a half turn within which two sides count as facing, well above the rounding of a turned outline. */
private const val FACING_TURN: Double = 1e-4

/**
 * Crossings, touches and nesting probes closer than this make a self-crossing outline too ambiguous to split. It sits
 * well above the rounding of a crossing point to float, so loops that share a crossing still keep apart elsewhere.
 */
private const val SPLIT_GAP: Double = 1e-3

/** Past this many self-crossings an outline is a scribble and is offset whole. */
private const val MAX_CROSSINGS: Int = 256

/** Adjacent edges turning back with a sine below this overlap, and a nesting probe could land on them. */
private const val FOLD_BACK_SINE: Double = 1e-9

private const val MAX_GRID_SIDE: Int = 1024

/**
 * Offsets a closed outline by [amount]. One that crosses itself is split into its outermost loops when their union is
 * exactly its nonzero fill, and each loop then moves outward on its own side and comes back as its own outline. An
 * overshoot sliver at the closure nests inside the main loop and goes with the inner loops. Any other self-crossing
 * outline is offset whole, and [offsetOutline] keeps it safe.
 */
internal fun offsetLoops(
    points: List<Point>,
    amount: Float,
): EditResult<List<List<Point>>> {
    val loops = if (amount == 0f) null else outerLoops(points)
    if (loops == null) {
        val whole = offsetOutline(points, amount)
        return EditResult(listOf(whole.value), whole.reach)
    }
    val moved = loops.map { offsetOutline(it, amount) }
    return EditResult(moved.map { it.value }, combineReaches(moved.map { it.reach }))
}

/**
 * Offsets each vertex along the miter of its two edge normals, which keeps every edge [amount] from where it was.
 * Duplicate points move with their twin. Outward is taken from the net signed area, which is wrong for a figure eight
 * lobe, so a grow is halved until [ContainmentCheck] accepts the result. A shrink also stops where [ShrinkFloor] would
 * leave a part narrower than [MIN_LAYER_SIZE]. A miter cannot fill a sharp notch on a grow or keep a sharp point on a
 * shrink, so a concave outline that falls short tries [mergingOffset] as well and keeps whichever moved further.
 */
internal fun offsetOutline(
    points: List<Point>,
    amount: Float,
): EditResult<List<Point>> {
    if (amount == 0f) return EditResult(points, EditReach.Full)
    if (points.size < 3) return EditResult(points, EditReach.None(UnavailableReason.LayerHasNoArea))
    val area = doubleSignedArea(points)
    if (!area.isFinite()) return EditResult(points, EditReach.None(UnavailableReason.LayerOutOfRange))
    if (area == 0.0) return EditResult(points, EditReach.None(UnavailableReason.LayerHasNoArea))
    val check = ContainmentCheck(points, grow = amount > 0)
    val convex = isConvex(points, area)
    val floor = if (amount < 0) ShrinkFloor(points, area, convex) else null
    val miter = miterOffset(points, amount, area, check, floor)
    if (miter.result.reach == EditReach.Full || convex) return miter.result
    val merged = mergingOffset(points, amount, check, floor) ?: return miter.result
    return if (abs(merged.shift) > abs(miter.shift)) merged.result else miter.result
}

private class Offset(
    val result: EditResult<List<Point>>,
    val shift: Double,
)

private fun miterOffset(
    points: List<Point>,
    amount: Float,
    area: Double,
    check: ContainmentCheck,
    floor: ShrinkFloor?,
): Offset {
    val outward = if (area > 0) 1.0 else -1.0
    val miters =
        points.indices.map { i ->
            val previous = distinctNeighbour(points, i, -1)
            val next = distinctNeighbour(points, i, 1)
            if (previous == null || next == null) return Offset(EditResult(points, EditReach.None(UnavailableReason.LayerHasNoArea)), 0.0)
            val (n1x, n1y) = edgeNormal(previous, points[i], outward)
            val (n2x, n2y) = edgeNormal(points[i], next, outward)
            miter(n1x, n1y, n2x, n2y, points[i].x - previous.x.toDouble(), points[i].y - previous.y.toDouble())
        }
    val move = { shift: Double -> points.indices.map { i -> points[i].offset(miters[i].first, miters[i].second, shift) } }
    return if (floor ==
        null
    ) {
        halving(points, amount, check, move)
    } else {
        shrinking(points, amount, shrinkLimit(points, miters), check, floor, move, move)
    }
}

/**
 * Moves each edge along its own normal and puts each corner where the moved edges meet. A corner where they meet past
 * [MITER_LIMIT] is bevelled, and an edge that comes out reversed is swallowed by its neighbours, so a sharp notch fills
 * in on a grow and a sharp point keeps its shape on a shrink. Repeated points are dropped and swallowed edges lose
 * their corners, so the outline may come back with fewer or more points. A shrink that swallows the end of a part
 * brings its sides together, and [ShrinkFloor] stops it half a pixel early.
 */
private fun mergingOffset(
    points: List<Point>,
    amount: Float,
    check: ContainmentCheck,
    floor: ShrinkFloor?,
): Offset? {
    val ring = withoutRepeats(points)
    if (ring.size < 3) return null
    val area = doubleSignedArea(ring)
    if (area == 0.0 || !area.isFinite()) return null
    val edges = OffsetEdges(ring, if (area > 0) 1.0 else -1.0)
    val box = Rect.of(ring)
    val limit = maxOf(0.0, (minOf(box.width, box.height) - MIN_LAYER_SIZE) / 2.0)

    fun moved(
        shift: Double,
        keepParts: Boolean,
    ) = edges.offset(shift, keepParts)?.takeIf { moved -> doubleSignedArea(moved).let { it.isFinite() && it * area > 0 } }
    val move = { shift: Double -> moved(shift, keepParts = false) }
    return if (floor == null) {
        halving(points, amount, check, move)
    } else {
        shrinking(points, amount, limit, check, floor, move) { shift -> moved(shift, keepParts = true) }
    }
}

/** Tries [amount], then halves it until [check] accepts what [move] gives. */
private fun halving(
    points: List<Point>,
    amount: Float,
    check: ContainmentCheck,
    move: (Double) -> List<Point>?,
): Offset {
    var shift = amount.toDouble()
    var failure = UnavailableReason.OutlineTooTight
    for (attempt in 0 until OFFSET_TRIES) {
        val moved = move(shift)
        if (moved != null && moved.any { !it.isFinite }) {
            failure = UnavailableReason.LayerOutOfRange
        } else if (moved != null && check.accepts(moved)) {
            val reach = if (attempt > 0) EditReach.Partial(UnavailableReason.OutlineTooTight) else EditReach.Full
            return Offset(EditResult(moved, reach), shift)
        }
        shift /= 2
    }
    return Offset(EditResult(points, EditReach.None(failure)), 0.0)
}

private enum class ShrinkTry { Accepted, TooTight, AtMinimumSize, OutOfRange }

/**
 * Shrinks by [amount] when [check] and [floor] allow it, and otherwise by the deepest multiple of [SHRINK_STEP] up to
 * [limit] that they allow. That depth is found the same way whatever was asked, so asking for more never leaves more.
 * Both checks are taken to pass up to some depth and fail past it, as they do while the shrink only moves edges inward.
 * [floor] judges what [deeper] gives a little past each depth.
 */
private fun shrinking(
    points: List<Point>,
    amount: Float,
    limit: Double,
    check: ContainmentCheck,
    floor: ShrinkFloor,
    move: (Double) -> List<Point>?,
    deeper: (Double) -> List<Point>?,
): Offset {
    // Below one step the shrink would sit within touching distance of the outline, which the check always refuses
    if (limit < SHRINK_STEP) return Offset(EditResult(points, EditReach.None(UnavailableReason.LayerAtMinimumSize)), 0.0)
    val wanted = -amount.toDouble()

    fun attempt(depth: Double): ShrinkTry {
        val moved = move(-depth) ?: return ShrinkTry.AtMinimumSize
        return when {
            moved.any { !it.isFinite } -> ShrinkTry.OutOfRange
            !check.accepts(moved) -> ShrinkTry.TooTight
            !floor.allows(deeper(-depth - FLOOR_LOOKAHEAD)) -> ShrinkTry.AtMinimumSize
            else -> ShrinkTry.Accepted
        }
    }

    fun depthAt(step: Long): Double = minOf(step * SHRINK_STEP, limit)

    var failure: ShrinkTry
    var high: Long
    if (wanted >= limit) {
        failure = attempt(limit)
        if (failure == ShrinkTry.Accepted) {
            val reach = if (wanted == limit) EditReach.Full else EditReach.Partial(UnavailableReason.LayerAtMinimumSize)
            return Offset(EditResult(move(-limit)!!, reach), -limit)
        }
        high = ceil(limit / SHRINK_STEP).toLong()
    } else {
        high = ceil(wanted / SHRINK_STEP).toLong()
        failure = attempt(wanted)
        if (failure == ShrinkTry.Accepted && depthAt(high) != wanted) failure = attempt(depthAt(high))
        if (failure == ShrinkTry.Accepted) return Offset(EditResult(move(-wanted)!!, EditReach.Full), -wanted)
    }
    var low = 0L
    while (high - low > 1) {
        val middle = (low + high) / 2
        val tried = attempt(depthAt(middle))
        if (tried == ShrinkTry.Accepted) {
            low = middle
        } else {
            high = middle
            failure = tried
        }
    }
    val reason =
        when (failure) {
            ShrinkTry.OutOfRange -> UnavailableReason.LayerOutOfRange
            ShrinkTry.TooTight -> UnavailableReason.OutlineTooTight
            else -> UnavailableReason.LayerAtMinimumSize
        }
    if (low == 0L) return Offset(EditResult(points, EditReach.None(reason)), 0.0)
    val depth = depthAt(low)
    return Offset(EditResult(move(-depth)!!, EditReach.Partial(reason)), -depth)
}

/**
 * Keeps a shrink from leaving any part of an outline narrower than [MIN_LAYER_SIZE]. The two sides of a part close in
 * on each other as the shrink goes on, and once it goes half the part's width further they meet, or swap over and
 * cross where the part joins the rest. So a depth is allowed when the same offset half a pixel deeper still does not
 * touch itself and winds the same way. A part already narrower than that holds the whole outline where it is. An
 * outline that touches itself to begin with cannot tell a pinch from its own crossings, so it keeps only the winding.
 */
private class ShrinkFloor(
    original: List<Point>,
    private val area: Double,
    private val convex: Boolean,
) {
    private val simple = !touchesItself(withoutRepeats(original))

    fun allows(deeper: List<Point>?): Boolean {
        // shrinkLimit is already exact for a simple convex outline, and the lookahead past it can fall under float spacing
        if (convex && simple) return true
        if (deeper == null || deeper.any { !it.isFinite }) return false
        if (!(doubleSignedArea(deeper) * area > 0)) return false
        return !simple || !touchesItself(withoutRepeats(deeper))
    }
}

/** Whether two edges of [ring] that are not neighbours touch, or an edge folds back onto its neighbour. */
private fun touchesItself(ring: List<Point>): Boolean {
    if (ring.size < 3) return true
    val grid = SegmentGrid(ring, TOUCH_DISTANCE)
    return ring.indices.any { grid.touchesOther(it) }
}

/** Every corner turns the same way as the outline winds, allowing for straight runs and repeated points. */
private fun isConvex(
    points: List<Point>,
    area: Double,
): Boolean {
    val ring = withoutRepeats(points)
    return ring.indices.none { i ->
        val previous = ring[(i - 1).mod(ring.size)]
        val point = ring[i]
        val next = ring[(i + 1) % ring.size]
        val ux = point.x.toDouble() - previous.x
        val uy = point.y.toDouble() - previous.y
        val vx = next.x.toDouble() - point.x
        val vy = next.y.toDouble() - point.y
        (ux * vy - uy * vx) * area < 0 && abs(ux * vy - uy * vx) > FOLD_BACK_SINE * vectorLength(ux, uy) * vectorLength(vx, vy)
    }
}

/** The edges of a closed outline without repeated points, ready to be moved along their outward normals. */
private class OffsetEdges(
    ring: List<Point>,
    private val outward: Double,
) {
    private val count = ring.size
    private val startX = DoubleArray(count) { ring[it].x.toDouble() }
    private val startY = DoubleArray(count) { ring[it].y.toDouble() }
    private val endX = DoubleArray(count) { ring[(it + 1) % count].x.toDouble() }
    private val endY = DoubleArray(count) { ring[(it + 1) % count].y.toDouble() }
    private val dirX = DoubleArray(count)
    private val dirY = DoubleArray(count)
    private val length = DoubleArray(count) { vectorLength(endX[it] - startX[it], endY[it] - startY[it]) }

    init {
        for (i in 0 until count) {
            dirX[i] = (endX[i] - startX[i]) / length[i]
            dirY[i] = (endY[i] - startY[i]) / length[i]
        }
    }

    // Normals as in edgeNormal: (dy, -dx) for a positive signed area
    private fun normalX(i: Int): Double = outward * dirY[i]

    private fun normalY(i: Int): Double = -outward * dirX[i]

    /**
     * The moved outline, or null when swallowing reversed edges leaves fewer than three. Edges are swallowed in the
     * order they would vanish as the shift grows from zero, since swallowing one that only reversed because of a
     * neighbour that vanished earlier would cut away a long edge. With [keepParts] it is also null once a swallow
     * [sharpens] a corner.
     */
    fun offset(
        shift: Double,
        keepParts: Boolean = false,
    ): List<Point>? {
        val previous = IntArray(count) { (it - 1).mod(count) }
        val next = IntArray(count) { (it + 1) % count }
        val active = BooleanArray(count) { true }
        var left = count
        val out = DoubleArray(4)
        val heap = MinHeap()
        for (e in 0 until count) vanishing(e, previous[e], next[e], shift, out)?.let { heap.push(it, e) }
        while (heap.isNotEmpty()) {
            val key = heap.minKey()
            val e = heap.pop()
            if (!active[e]) continue
            val now = vanishing(e, previous[e], next[e], shift, out) ?: continue
            if (now > key) {
                heap.push(now, e)
                continue
            }
            active[e] = false
            if (--left < 3) return null
            val before = previous[e]
            val after = next[e]
            if (keepParts && sharpens(before, e, after)) return null
            next[before] = after
            previous[after] = before
            for (neighbour in intArrayOf(before, after)) {
                vanishing(neighbour, previous[neighbour], next[neighbour], shift, out)?.let { heap.push(it, neighbour) }
            }
        }
        val first = active.indexOfFirst { it }
        val moved = mutableListOf<Point>()
        var e = first
        do {
            if (corner(e, next[e], shift, out)) {
                moved += Point(out[0].toFloat(), out[1].toFloat())
                moved += Point(out[2].toFloat(), out[3].toFloat())
            } else {
                moved += Point(out[0].toFloat(), out[1].toFloat())
            }
            e = next[e]
        } while (e != first)
        return moved
    }

    /**
     * Whether swallowing edge [e] cuts through a part instead of moving a point. Sides that end up facing or parting
     * no longer meet ahead, so the part turns inside out or is eaten away however short it is. Sides that still meet
     * make a point, and that counts once the point stays narrower than [MIN_LAYER_SIZE] for a pixel further than
     * either old corner or a right angle did. The narrow run ends with the shorter side, so jitter and a point that
     * moves along a bent side barely change it, while the sides of a tapering arm stay close along its whole length.
     */
    private fun sharpens(
        before: Int,
        e: Int,
        after: Int,
    ): Boolean {
        val first = convexTurn(before, e)
        val second = convexTurn(e, after)
        if (first + second >= PI - FACING_TURN) return true
        val run = minOf(thinRun(first + second), length[before], length[after])
        return run > maxOf(thinRun(first), thinRun(second), thinRun(PI / 2)) + MIN_LAYER_SIZE
    }

    /** How far edge [b] turns from edge [a], positive at a corner a shrink meets from inside. */
    private fun convexTurn(
        a: Int,
        b: Int,
    ): Double = outward * atan2(dirX[a] * dirY[b] - dirY[a] * dirX[b], dirX[a] * dirX[b] + dirY[a] * dirY[b])

    /** How far from its tip a corner that turns by [turn] stays narrower than [MIN_LAYER_SIZE]. */
    private fun thinRun(turn: Double): Double =
        when {
            turn >= PI -> Double.POSITIVE_INFINITY
            turn <= 0.0 -> 0.0
            else -> MIN_LAYER_SIZE / 2.0 / tan((PI - turn) / 2)
        }

    /**
     * The fraction of [shift] at which edge [e] between [before] and [after] shrinks to nothing, or null when it is
     * still the right way round at the full shift. Its length changes linearly with the shift, so two samples give it.
     */
    private fun vanishing(
        e: Int,
        before: Int,
        after: Int,
        shift: Double,
        out: DoubleArray,
    ): Double? {
        val full = lengthAlong(e, before, after, shift, out)
        if (full >= 0) return null
        val half = lengthAlong(e, before, after, shift / 2, out)
        val slope = full - half
        return if (slope >= 0) 0.0 else (0.5 - half / (2 * slope)).coerceIn(0.0, 1.0)
    }

    private fun lengthAlong(
        e: Int,
        before: Int,
        after: Int,
        shift: Double,
        out: DoubleArray,
    ): Double {
        corner(before, e, shift, out)
        val fromX = out[2]
        val fromY = out[3]
        corner(e, after, shift, out)
        return (out[0] - fromX) * dirX[e] + (out[1] - fromY) * dirY[e]
    }

    /**
     * Writes where moved edge [a] ends into [out] 0 and 1 and where moved edge [b] starts into [out] 2 and 3. They are
     * the same point unless the corner is bevelled, which the return value says.
     */
    private fun corner(
        a: Int,
        b: Int,
        shift: Double,
        out: DoubleArray,
    ): Boolean {
        val ax = endX[a] + normalX(a) * shift
        val ay = endY[a] + normalY(a) * shift
        val bx = startX[b] + normalX(b) * shift
        val by = startY[b] + normalY(b) * shift
        val turn = dirX[a] * dirY[b] - dirY[a] * dirX[b]
        val apart = turn * outward * shift > 0
        val straight = abs(turn) < SPIKE_NORMAL_SUM
        if (straight && dirX[a] * dirX[b] + dirY[a] * dirY[b] >= 0) {
            out[0] = (ax + bx) / 2
            out[1] = (ay + by) / 2
            out[2] = out[0]
            out[3] = out[1]
            return false
        }
        val t = if (straight) 0.0 else ((bx - ax) * dirY[b] - (by - ay) * dirX[b]) / turn
        val px = ax + dirX[a] * t
        val py = ay + dirY[a] * t
        if (straight || (apart && vectorLength(px - endX[a], py - endY[a]) > MITER_LIMIT * abs(shift))) {
            out[0] = ax
            out[1] = ay
            out[2] = bx
            out[3] = by
            return true
        }
        out[0] = px
        out[1] = py
        out[2] = px
        out[3] = py
        return false
    }
}

/**
 * Whether the nonzero fill of a moved outline contains the fill of [original] when [grow], or lies inside it
 * otherwise. Both are connected closed curves, so once they keep apart each lies in a single face of the other. A
 * bounded face of a closed curve has no holes, so a curve inside one winds zero times around everything outside it. A
 * grown outline therefore holds [original] when it winds around a point of it and sits in its outer face, and a shrunk
 * one lies inside when it sits in a filled face.
 *
 * Every try of both offsets is checked against the same original, so its grid is built once. A halved try usually
 * touches the original where the last one did, so each scan starts at the edge that failed last.
 */
private class ContainmentCheck(
    private val original: List<Point>,
    private val grow: Boolean,
) {
    private val grid by lazy { SegmentGrid(original, TOUCH_DISTANCE) }
    private var lastTouch = 0

    fun accepts(moved: List<Point>): Boolean {
        val start = if (lastTouch < moved.size) lastTouch else 0
        for (k in moved.indices) {
            val i = (start + k) % moved.size
            if (grid.touches(moved[i], moved[(i + 1) % moved.size])) {
                lastTouch = i
                return false
            }
        }
        val movedInFilledFace = windingNumber(original, moved[0]) != 0
        return if (grow) !movedInFilledFace && windingNumber(moved, original[0]) != 0 else movedInFilledFace
    }
}

/**
 * The outermost loops of an outline that crosses itself, or null when it does not cross itself or the split would be
 * unsafe. Each crossing is resolved by turning from the arriving strand onto the other strand's way out. That keeps
 * every edge and its direction, so the winding number of any point is the sum over the loops, and the loops neither
 * cross themselves nor each other, so any two are nested or apart. The outline's fill is then the union of the loops
 * exactly when every point inside some loop sums to a nonzero winding, and that union is the union of the outermost
 * loops. A figure eight gives its two lobes. A lasso that overshoots its start gives the main loop, with the overshoot
 * sliver nested inside it and dropped, or beside it and kept.
 */
private fun outerLoops(points: List<Point>): List<List<Point>>? {
    if (points.any { !it.isFinite }) return null
    val ring = withoutRepeats(points)
    val count = ring.size
    if (count < 4 || foldsBack(ring)) return null
    val grid = SegmentGrid(ring, SPLIT_GAP)
    val crossings = mutableListOf<Point>()
    val occurrences = mutableListOf<Occurrence>()
    val near = mutableListOf<Int>()
    for (i in 0 until count) {
        val a0 = ring[i]
        val a1 = ring[(i + 1) % count]
        near.clear()
        grid.collect(a0, a1, near)
        for (j in near) {
            if (j <= i || j == i + 1 || (i == 0 && j == count - 1)) continue
            val b0 = ring[j]
            val b1 = ring[(j + 1) % count]
            val d1 = cross(a0, a1, b0)
            val d2 = cross(a0, a1, b1)
            val d3 = cross(b0, b1, a0)
            val d4 = cross(b0, b1, a1)
            if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) {
                val t = d3 / (d3 - d4)
                val point = Point((a0.x + t * (a1.x.toDouble() - a0.x)).toFloat(), (a0.y + t * (a1.y.toDouble() - a0.y)).toFloat())
                if (listOf(a0, a1, b0, b1).any { distance(it, point) <= SPLIT_GAP } || crossings.size == MAX_CROSSINGS) return null
                occurrences += Occurrence(i, t, crossings.size)
                occurrences += Occurrence(j, d1 / (d1 - d2), crossings.size)
                crossings += point
            } else if (
                distanceToSegment(b0, a0, a1) <= SPLIT_GAP ||
                distanceToSegment(b1, a0, a1) <= SPLIT_GAP ||
                distanceToSegment(a0, b0, b1) <= SPLIT_GAP ||
                distanceToSegment(a1, b0, b1) <= SPLIT_GAP
            ) {
                return null
            }
        }
    }
    if (crossings.isEmpty()) return null
    val loops = splitAtCrossings(ring, crossings, occurrences) ?: return null
    return outermostIfFillIsUnion(loops)
}

private class Occurrence(
    val edge: Int,
    val t: Double,
    val crossing: Int,
)

/** Walks the outline and, at each crossing, carries on along the other strand. */
private fun splitAtCrossings(
    ring: List<Point>,
    crossings: List<Point>,
    occurrences: List<Occurrence>,
): List<List<Point>>? {
    val byEdge = occurrences.groupBy { it.edge }
    val sequence = mutableListOf<Point>()
    val crossingAt = mutableListOf<Int>()
    for (i in ring.indices) {
        sequence += ring[i]
        crossingAt += -1
        var previous: Point? = null
        for (occurrence in byEdge[i].orEmpty().sortedBy { it.t }) {
            val point = crossings[occurrence.crossing]
            if (previous != null && distance(previous, point) <= SPLIT_GAP) return null
            sequence += point
            crossingAt += occurrence.crossing
            previous = point
        }
    }
    val partner = IntArray(sequence.size) { -1 }
    val firstAt = IntArray(crossings.size) { -1 }
    for (position in sequence.indices) {
        val crossing = crossingAt[position]
        if (crossing < 0) continue
        if (firstAt[crossing] < 0) {
            firstAt[crossing] = position
        } else {
            partner[position] = firstAt[crossing]
            partner[firstAt[crossing]] = position
        }
    }
    val used = BooleanArray(sequence.size)
    val loops = mutableListOf<List<Point>>()
    for (start in sequence.indices) {
        if (crossingAt[start] < 0 || used[start]) continue
        val loop = mutableListOf<Point>()
        var at = start
        while (!used[at]) {
            used[at] = true
            loop += sequence[at]
            var next = (at + 1) % sequence.size
            while (crossingAt[next] < 0) {
                loop += sequence[next]
                next = (next + 1) % sequence.size
            }
            at = partner[next]
        }
        if (at != start || loop.size < 3) return null
        loops += loop
    }
    return loops
}

private fun outermostIfFillIsUnion(loops: List<List<Point>>): List<List<Point>>? {
    val signs =
        loops.map {
            val area = doubleSignedArea(it)
            if (area == 0.0 || !area.isFinite()) return null
            if (area > 0) 1 else -1
        }
    val boxes = loops.map { Rect.of(it) }
    val probes = loops.map { probe(it) }
    val roots = mutableListOf<List<Point>>()
    for (c in loops.indices) {
        var sum = signs[c]
        var nested = false
        for (d in loops.indices) {
            if (d == c || probes[c] !in boxes[d]) continue
            if (distanceToPolyline(probes[c], loops[d], closed = true) <= SPLIT_GAP) return null
            if (windingNumber(loops[d], probes[c]) != 0) {
                sum += signs[d]
                nested = true
            }
        }
        if (sum == 0) return null
        if (!nested) roots += loops[c]
    }
    return roots
}

/** The middle of the longest edge, which is never a crossing and sits farthest from the other loops' touch points. */
private fun probe(loop: List<Point>): Point {
    var best = 0
    var bestLength = -1.0
    for (i in loop.indices) {
        val length = distance(loop[i], loop[(i + 1) % loop.size])
        if (length > bestLength) {
            best = i
            bestLength = length
        }
    }
    val a = loop[best]
    val b = loop[(best + 1) % loop.size]
    return Point(((a.x.toDouble() + b.x) / 2).toFloat(), ((a.y.toDouble() + b.y) / 2).toFloat())
}

private fun withoutRepeats(points: List<Point>): List<Point> {
    val ring = mutableListOf<Point>()
    for (point in points) {
        if (ring.isEmpty() || distance(ring.last(), point) > SAME_POINT) ring += point
    }
    while (ring.size > 1 && distance(ring.last(), ring.first()) <= SAME_POINT) ring.removeAt(ring.lastIndex)
    return ring
}

private fun foldsBack(ring: List<Point>): Boolean =
    ring.indices.any { i ->
        val previous = ring[(i - 1).mod(ring.size)]
        val point = ring[i]
        val next = ring[(i + 1) % ring.size]
        val ux = point.x.toDouble() - previous.x
        val uy = point.y.toDouble() - previous.y
        val vx = next.x.toDouble() - point.x
        val vy = next.y.toDouble() - point.y
        ux * vx + uy * vy < 0 && abs(ux * vy - uy * vx) <= FOLD_BACK_SINE * vectorLength(ux, uy) * vectorLength(vx, vy)
    }

/**
 * Buckets the edges of a closed outline into square cells about one edge per cell, so a segment is only tested
 * against the edges near it. Edges are widened by [margin] when bucketed, so every edge within [margin] of a queried
 * segment shares a cell with it.
 */
private class SegmentGrid(
    private val ring: List<Point>,
    private val margin: Double,
) {
    private val left: Double
    private val top: Double
    private val cell: Double
    private val columns: Int
    private val rows: Int
    private val starts: IntArray
    private val entries: IntArray
    private val seen = IntArray(ring.size)
    private var query = 0

    init {
        val box = Rect.of(ring)
        left = box.left - margin
        top = box.top - margin
        val width = maxOf(box.width + 2 * margin, 1e-9)
        val height = maxOf(box.height + 2 * margin, 1e-9)
        cell = maxOf(sqrt(width * height / ring.size), width / MAX_GRID_SIDE, height / MAX_GRID_SIDE)
        columns = minOf((width / cell).toInt() + 1, MAX_GRID_SIDE + 1)
        rows = minOf((height / cell).toInt() + 1, MAX_GRID_SIDE + 1)
        starts = IntArray(columns * rows + 1)
        for (i in ring.indices) eachEdgeCell(i) { starts[it + 1]++ }
        for (c in 1 until starts.size) starts[c] += starts[c - 1]
        entries = IntArray(starts.last())
        val fill = starts.copyOf()
        for (i in ring.indices) eachEdgeCell(i) { entries[fill[it]++] = i }
    }

    /** Whether any edge touches the segment from [b0] to [b1] in the sense of [segmentsTouch]. */
    fun touches(
        b0: Point,
        b1: Point,
    ): Boolean {
        query++
        eachCell(
            minOf(b0.x, b1.x).toDouble(),
            minOf(b0.y, b1.y).toDouble(),
            maxOf(b0.x, b1.x).toDouble(),
            maxOf(b0.y, b1.y).toDouble(),
        ) { c ->
            for (k in starts[c] until starts[c + 1]) {
                val i = entries[k]
                if (seen[i] == query) continue
                seen[i] = query
                if (segmentsTouch(ring[i], ring[(i + 1) % ring.size], b0, b1)) return true
            }
        }
        return false
    }

    /** Whether edge [i] touches an edge that is not its neighbour, or a neighbour's far end comes back onto it. */
    fun touchesOther(i: Int): Boolean {
        val count = ring.size
        val a0 = ring[i]
        val a1 = ring[(i + 1) % count]
        val before = (i - 1).mod(count)
        val after = (i + 1) % count
        query++
        eachCell(
            minOf(a0.x, a1.x).toDouble(),
            minOf(a0.y, a1.y).toDouble(),
            maxOf(a0.x, a1.x).toDouble(),
            maxOf(a0.y, a1.y).toDouble(),
        ) { c ->
            for (k in starts[c] until starts[c + 1]) {
                val j = entries[k]
                if (seen[j] == query || j == i) continue
                seen[j] = query
                val b0 = ring[j]
                val b1 = ring[(j + 1) % count]
                val touching =
                    when (j) {
                        after -> squaredDistanceToSegment(b1, a0, a1) <= TOUCH_DISTANCE * TOUCH_DISTANCE
                        before -> squaredDistanceToSegment(b0, a0, a1) <= TOUCH_DISTANCE * TOUCH_DISTANCE
                        else -> segmentsTouch(a0, a1, b0, b1)
                    }
                if (touching) return true
            }
        }
        return false
    }

    /** Adds every edge whose widened bounds meet the bounds of the segment from [a0] to [a1]. */
    fun collect(
        a0: Point,
        a1: Point,
        into: MutableList<Int>,
    ) {
        query++
        eachCell(
            minOf(a0.x, a1.x).toDouble(),
            minOf(a0.y, a1.y).toDouble(),
            maxOf(a0.x, a1.x).toDouble(),
            maxOf(a0.y, a1.y).toDouble(),
        ) { c ->
            for (k in starts[c] until starts[c + 1]) {
                val i = entries[k]
                if (seen[i] == query) continue
                seen[i] = query
                into += i
            }
        }
    }

    private inline fun eachEdgeCell(
        i: Int,
        action: (Int) -> Unit,
    ) {
        val a = ring[i]
        val b = ring[(i + 1) % ring.size]
        eachCell(
            minOf(a.x, b.x) - margin,
            minOf(a.y, b.y) - margin,
            maxOf(a.x, b.x) + margin,
            maxOf(a.y, b.y) + margin,
            action,
        )
    }

    private inline fun eachCell(
        minX: Double,
        minY: Double,
        maxX: Double,
        maxY: Double,
        action: (Int) -> Unit,
    ) {
        val fromColumn = column(minX)
        val toColumn = column(maxX)
        val fromRow = row(minY)
        val toRow = row(maxY)
        for (r in fromRow..toRow) {
            for (c in fromColumn..toColumn) action(r * columns + c)
        }
    }

    private fun column(x: Double): Int = floor((x - left) / cell).toInt().coerceIn(0, columns - 1)

    private fun row(y: Double): Int = floor((y - top) / cell).toInt().coerceIn(0, rows - 1)
}

/** A binary min heap of edge indices by key. Common Kotlin has no priority queue. */
private class MinHeap {
    private var keys = DoubleArray(16)
    private var items = IntArray(16)
    private var size = 0

    fun isNotEmpty(): Boolean = size > 0

    fun minKey(): Double = keys[0]

    fun push(
        key: Double,
        item: Int,
    ) {
        if (size == keys.size) {
            keys = keys.copyOf(size * 2)
            items = items.copyOf(size * 2)
        }
        var at = size++
        while (at > 0) {
            val parent = (at - 1) / 2
            if (keys[parent] <= key) break
            keys[at] = keys[parent]
            items[at] = items[parent]
            at = parent
        }
        keys[at] = key
        items[at] = item
    }

    fun pop(): Int {
        val top = items[0]
        val key = keys[--size]
        val item = items[size]
        var at = 0
        while (true) {
            var child = 2 * at + 1
            if (child >= size) break
            if (child + 1 < size && keys[child + 1] < keys[child]) child++
            if (keys[child] >= key) break
            keys[at] = keys[child]
            items[at] = items[child]
            at = child
        }
        keys[at] = key
        items[at] = item
        return top
    }
}

private fun segmentsTouch(
    a0: Point,
    a1: Point,
    b0: Point,
    b1: Point,
): Boolean {
    val d1 = cross(a0, a1, b0)
    val d2 = cross(a0, a1, b1)
    val d3 = cross(b0, b1, a0)
    val d4 = cross(b0, b1, a1)
    val properCrossing = ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
    return properCrossing ||
        squaredDistanceToSegment(b0, a0, a1) <= TOUCH_DISTANCE * TOUCH_DISTANCE ||
        squaredDistanceToSegment(b1, a0, a1) <= TOUCH_DISTANCE * TOUCH_DISTANCE ||
        squaredDistanceToSegment(a0, b0, b1) <= TOUCH_DISTANCE * TOUCH_DISTANCE ||
        squaredDistanceToSegment(a1, b0, b1) <= TOUCH_DISTANCE * TOUCH_DISTANCE
}

private fun cross(
    origin: Point,
    a: Point,
    b: Point,
): Double = (a.x.toDouble() - origin.x) * (b.y.toDouble() - origin.y) - (a.y.toDouble() - origin.y) * (b.x.toDouble() - origin.x)

/**
 * How far an outline may shrink before it gets narrower than [MIN_LAYER_SIZE]. Each edge shortens linearly with the
 * shrink and would turn over at its own limit, so the outline stops half a pixel short of the first edge to collapse.
 * That is exact for convex outlines. A jittery freehand lasso stops at its tightest bend, which may be less than asked.
 * A concave neck can still pinch within this limit, and [ShrinkFloor] catches that.
 */
private fun shrinkLimit(
    points: List<Point>,
    miters: List<Pair<Double, Double>>,
): Double {
    val box = Rect.of(points)
    var limit = (minOf(box.width, box.height) - MIN_LAYER_SIZE) / 2.0
    for (i in points.indices) {
        val j = (i + 1) % points.size
        val length = distance(points[i], points[j])
        if (length <= SAME_POINT) continue
        val ux = (points[j].x - points[i].x.toDouble()) / length
        val uy = (points[j].y - points[i].y.toDouble()) / length
        val shortening = (miters[j].first - miters[i].first) * ux + (miters[j].second - miters[i].second) * uy
        if (shortening > 0) limit = minOf(limit, length / shortening - MIN_LAYER_SIZE / 2.0)
    }
    return maxOf(0.0, limit)
}

/**
 * The miter vector for unit normals n1 and n2, capped at [MITER_LIMIT]. [ex], [ey] is the incoming edge. The length
 * is 2 / |n1 + n2|, the same as sqrt(2 / (1 + n1.n2)) for unit normals, but it cannot go negative under the root when
 * the normals are nearly opposite.
 */
private fun miter(
    n1x: Double,
    n1y: Double,
    n2x: Double,
    n2y: Double,
    ex: Double,
    ey: Double,
): Pair<Double, Double> {
    val sumX = n1x + n2x
    val sumY = n1y + n2y
    val sumLength = vectorLength(sumX, sumY)
    // A spike that doubles back has opposite normals and a sum made of rounding error, so the miter runs on along the incoming edge
    if (sumLength < SPIKE_NORMAL_SUM) {
        val length = vectorLength(ex, ey)
        return (ex / length * MITER_LIMIT) to (ey / length * MITER_LIMIT)
    }
    val miterLength = minOf(2.0 / sumLength, MITER_LIMIT)
    return (sumX / sumLength * miterLength) to (sumY / sumLength * miterLength)
}

/** With y down, a positive [doubleSignedArea] means the outward normal of edge (dx, dy) is (dy, -dx). */
private fun edgeNormal(
    from: Point,
    to: Point,
    outward: Double,
): Pair<Double, Double> {
    val dx = to.x.toDouble() - from.x
    val dy = to.y.toDouble() - from.y
    val length = vectorLength(dx, dy)
    return (outward * dy / length) to (outward * -dx / length)
}

private fun distinctNeighbour(
    points: List<Point>,
    index: Int,
    direction: Int,
): Point? {
    for (step in 1 until points.size) {
        val candidate = points[(index + direction * step).mod(points.size)]
        if (distance(candidate, points[index]) > SAME_POINT) return candidate
    }
    return null
}

internal fun doubleSignedArea(points: List<Point>): Double {
    var sum = 0.0
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        sum += a.x.toDouble() * b.y - b.x.toDouble() * a.y
    }
    return sum
}

internal fun distance(
    a: Point,
    b: Point,
): Double = vectorLength(a.x.toDouble() - b.x, a.y.toDouble() - b.y)

internal fun Point.offset(
    ux: Double,
    uy: Double,
    distance: Double,
): Point = Point((x + ux * distance).toFloat(), (y + uy * distance).toFloat())

/** Plain sqrt, since kotlin.math.hypot guards against overflow that pixel coordinates never reach and costs far more. */
private fun vectorLength(
    x: Double,
    y: Double,
): Double = sqrt(x * x + y * y)

private fun squaredDistanceToSegment(
    point: Point,
    a: Point,
    b: Point,
): Double {
    val dx = b.x.toDouble() - a.x
    val dy = b.y.toDouble() - a.y
    val px = point.x.toDouble() - a.x
    val py = point.y.toDouble() - a.y
    val lengthSquared = dx * dx + dy * dy
    val t = if (lengthSquared == 0.0) 0.0 else ((px * dx + py * dy) / lengthSquared).coerceIn(0.0, 1.0)
    val ox = px - t * dx
    val oy = py - t * dy
    return ox * ox + oy * oy
}
