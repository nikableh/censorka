package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.area
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.round

/** What the transform menu changes. Each has a dial, two keys and a lock of its own. */
enum class TransformControl {
    X,
    Y,
    Size,
    Angle,
}

/**
 * One change of a layer's place, size and angle: scaled by [scale], stretched by [stretch] and turned [degrees] clockwise in source pixels
 * about its [rotationPivot], then moved by [delta] source pixels.
 */
data class LayerTransform(
    val delta: Point = Point.Zero,
    val scale: Float = 1f,
    val degrees: Float = 0f,
    val stretch: Stretch? = null,
)

/** The shape after [change]. The scale and the stretch stop as [scaled] and [stretched] say, and a change past the float range changes nothing. */
fun LayerShape.transformed(change: LayerTransform): LayerShape {
    val pivot = rotationPivot() ?: return this
    val sized = if (change.scale == 1f) this else scaled(pivot, change.scale)
    val shaped = if (change.stretch == null) sized else sized.stretched(pivot, change.stretch)
    val turned = if (halfTurnRange(change.degrees) == 0f) shaped else shaped.rotated(pivot, change.degrees)
    val moved = if (change.delta == Point.Zero) turned else turned.translated(change.delta)
    return if (moved.isFinite()) moved else this
}

/**
 * The change that raises [control]'s value by [amount]: pixels of the image as shown to the right, down or of the
 * layer's own width, or degrees clockwise on screen.
 */
fun LayerShape.changeOf(
    control: TransformControl,
    amount: Float,
    imageSize: ImageSize,
    transform: ImageTransform,
): LayerTransform =
    when (control) {
        TransformControl.X -> {
            LayerTransform(delta = shownDeltaToSource(Point(amount, 0f), imageSize, transform))
        }

        TransformControl.Y -> {
            LayerTransform(delta = shownDeltaToSource(Point(0f, amount), imageSize, transform))
        }

        TransformControl.Size -> {
            val width = ownBox(imageSize, transform)?.width ?: 0f
            LayerTransform(scale = if (width > 0f) (width + amount) / width else 1f)
        }

        TransformControl.Angle -> {
            LayerTransform(degrees = clockwiseTurn(amount, transform))
        }
    }

/** [amount] for [control], held back to where [changeOf] stops making the layer smaller. */
fun LayerShape.reachable(
    control: TransformControl,
    amount: Float,
    imageSize: ImageSize,
    transform: ImageTransform,
): Float {
    val width = if (control == TransformControl.Size) ownBox(imageSize, transform)?.width else null
    return if (width != null) amount.coerceAtLeast(width * (leastScale() - 1f)) else amount
}

/**
 * How far a value of [from] goes when its dial has turned by [by]: whole pixels, or for the angle as far as the nearest
 * tenth of a degree.
 */
fun TransformControl.stepped(
    from: Float,
    by: Float,
): Float = if (this == TransformControl.Angle) round((from + by) * TENTHS) / TENTHS - from else round(by)

/**
 * The change two fingers make when they go from the ends of [from] to the ends of [to], in source pixels. The layer
 * grows with the distance between them and turns with the line through them, and what lay halfway between them stays
 * there. Each of [locks] is held, X and Y along the axes of [shown], the image as shown.
 */
fun LayerShape.pinched(
    from: Segment,
    to: Segment,
    locks: Set<TransformControl>,
    shown: SnapFrame,
): LayerTransform {
    val pivot = rotationPivot() ?: return LayerTransform()
    val apart = from.start.distanceTo(from.end)
    val scale =
        if (TransformControl.Size in locks || apart == 0f) 1f else (to.start.distanceTo(to.end) / apart).coerceAtLeast(leastScale())
    val degrees = if (TransformControl.Angle in locks) 0f else halfTurnRange(to.degrees() - from.degrees())
    val carried = pivot + ((from.middle() - pivot) * scale).turnedAbout(Point.Zero, degrees)
    return LayerTransform(shown.unlocked(to.middle() - carried, locks), scale, degrees)
}

/** [delta] source pixels without its part along the axes of this frame that [locks] hold. */
fun SnapFrame.unlocked(
    delta: Point,
    locks: Set<TransformControl>,
): Point {
    if (!locks.holdAnAxis()) return delta
    if (locks.holdPlace()) return Point.Zero
    val along = toFrame(delta)
    return fromFrame(
        Point(
            if (TransformControl.X in locks) 0f else along.x,
            if (TransformControl.Y in locks) 0f else along.y,
        ),
    )
}

/** The targets a layer can still reach while [locks] hold it, both in the same frame. */
fun SnapTargets.unlocked(locks: Set<TransformControl>): SnapTargets =
    SnapTargets(
        x = if (TransformControl.X in locks) emptyList() else x,
        y = if (TransformControl.Y in locks) emptyList() else y,
    )

/** One of the two directions a layer moves in is locked, or both. */
fun Set<TransformControl>.holdAnAxis(): Boolean = TransformControl.X in this || TransformControl.Y in this

/** Both directions a layer moves in are locked, so no drag moves it. */
fun Set<TransformControl>.holdPlace(): Boolean = TransformControl.X in this && TransformControl.Y in this

/**
 * The shape's box along its own sides, which is the outline drawn round it: a rectangle, ellipse or added image keeps
 * its width and height however it is turned. Anything else has the box of the image as shown.
 */
fun LayerShape.ownBox(
    imageSize: ImageSize,
    transform: ImageTransform,
): Rect? =
    when (this) {
        is LayerShape.Region -> regionBox(parts, SnapFrame.of(parts, imageSize, transform))
        is LayerShape.Framed -> frame.extentIn(SnapFrame(frame.rotationDegrees))
        is LayerShape.Stroke -> strokeBox(SnapFrame.shown(imageSize, transform)::toFrame)
    }

/**
 * How far an added image or a region's first rectangle or ellipse is turned clockwise on screen from level, or null for a shape that
 * stores no angle of its own.
 */
fun LayerShape.ownAngle(
    imageSize: ImageSize,
    transform: ImageTransform,
): Float? {
    val degrees =
        when (val primitive = area?.firstOrNull()?.primitive) {
            is RegionPrimitive.Rectangle -> primitive.rotationDegrees
            is RegionPrimitive.Ellipse -> primitive.rotationDegrees
            else -> return null
        }
    return clockwiseTurn(halfTurnRange(degrees - SnapFrame.shown(imageSize, transform).degrees), transform)
}

/** A turn of [degrees] clockwise on screen as a clockwise one in source pixels. It is its own inverse, as [shownTurnToSource]. */
fun clockwiseTurn(
    degrees: Float,
    transform: ImageTransform,
): Float = shownTurnToSource(-degrees, transform)

private fun Segment.middle(): Point = (start + end) * 0.5f

private fun Segment.degrees(): Float = (atan2(end.y.toDouble() - start.y, end.x.toDouble() - start.x) * 180.0 / PI).toFloat()

private const val TENTHS = 10f
