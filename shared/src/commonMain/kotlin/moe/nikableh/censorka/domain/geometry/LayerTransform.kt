package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.area
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.round

/** What the transform menu changes. Each has a lock of its own. */
enum class TransformControl {
    X,
    Y,
    Size,
    Angle,
}

/**
 * A tab of the transform menu, with a dial and two keys of its own. [Size] keeps the layer's proportions. While its two
 * sides are not linked, [Width] and [Height] take its place. [control] is what the tab's lock holds.
 */
enum class TransformTab(
    val control: TransformControl,
) {
    X(TransformControl.X),
    Y(TransformControl.Y),
    Size(TransformControl.Size),
    Width(TransformControl.Size),
    Height(TransformControl.Size),
    Angle(TransformControl.Angle),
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
 * The change that raises [tab]'s value by [amount]: pixels of the image as shown to the right or down, pixels of the
 * layer's own width or height, or degrees clockwise on screen.
 */
fun LayerShape.changeOf(
    tab: TransformTab,
    amount: Float,
    imageSize: ImageSize,
    transform: ImageTransform,
): LayerTransform {
    fun times(side: Float?): Float = if (side != null && side > 0f) (side + amount) / side else 1f
    return when (tab) {
        TransformTab.X -> {
            LayerTransform(delta = shownDeltaToSource(Point(amount, 0f), imageSize, transform))
        }

        TransformTab.Y -> {
            LayerTransform(delta = shownDeltaToSource(Point(0f, amount), imageSize, transform))
        }

        TransformTab.Size -> {
            LayerTransform(scale = times(ownBox(imageSize, transform)?.width))
        }

        TransformTab.Width -> {
            LayerTransform(stretch = Stretch(times(ownBox(imageSize, transform)?.width), ownFrame(imageSize, transform).degrees))
        }

        TransformTab.Height -> {
            LayerTransform(stretch = Stretch(times(ownBox(imageSize, transform)?.height), ownFrame(imageSize, transform).down))
        }

        TransformTab.Angle -> {
            LayerTransform(degrees = clockwiseTurn(amount, transform))
        }
    }
}

/** [amount] for [tab], held back to where [changeOf] stops making the layer smaller. */
fun LayerShape.reachable(
    tab: TransformTab,
    amount: Float,
    imageSize: ImageSize,
    transform: ImageTransform,
): Float {
    if (tab.control != TransformControl.Size) return amount
    val box = ownBox(imageSize, transform) ?: return amount
    val least =
        when (tab) {
            TransformTab.Width -> box.width * (leastStretch(ownFrame(imageSize, transform).degrees) - 1f)
            TransformTab.Height -> box.height * (leastStretch(ownFrame(imageSize, transform).down) - 1f)
            else -> box.width * (leastScale() - 1f)
        }
    return amount.coerceAtLeast(least)
}

/**
 * How far a value of [from] goes when its dial has turned by [by]: whole pixels, or for the angle as far as the nearest
 * tenth of a degree.
 */
fun TransformTab.stepped(
    from: Float,
    by: Float,
): Float = if (this == TransformTab.Angle) round((from + by) * TENTHS) / TENTHS - from else round(by)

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
): Rect? {
    val frame = ownFrame(imageSize, transform)
    return when (this) {
        is LayerShape.Region -> regionBox(parts, frame)
        is LayerShape.Framed -> this.frame.extentIn(frame)
        is LayerShape.Stroke -> strokeBox(frame::toFrame)
    }
}

/** The axes of [ownBox]. */
fun LayerShape.ownFrame(
    imageSize: ImageSize,
    transform: ImageTransform,
): SnapFrame = SnapFrame.of(area.orEmpty(), imageSize, transform)

/** Which way the frame's own y axis goes. */
private val SnapFrame.down: Float get() = degrees + 90f

/**
 * Whether the layer keeps its proportions in a resize until the user says otherwise. A shape drawn over something gets
 * fitted to it side by side, while a stroke, an image or a text would come out distorted, and a square would stop being one.
 */
fun LayerShape.keepsRatio(): Boolean = this !is LayerShape.Region || parts.keepsSquare()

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
