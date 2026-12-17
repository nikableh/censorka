package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * One crop and straighten session in progress, frame 12. Every button acts on the image as shown, and the result is
 * written back in [ImageTransform]'s order (flips, turns, straighten, crop).
 *
 * [frame] is the frame a ratio is cut from, in oriented image pixels: the session's start, the last drag or the last
 * turn of a ratio between landscape and portrait. Picking a ratio leaves it, so switching ratios never shrinks the
 * frame. [askedFrame] is that frame cut to the ratio, and [crop] is the asked frame shrunk about its centre until it fits
 * inside the straightened image, so the output never has empty corners, and straightening back to 0 gives the asked
 * frame again.
 */
data class CropEdit(
    val imageSize: ImageSize,
    val quarterTurns: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val straightenDegrees: Float = 0f,
    val frame: Rect = fullFrame(orientedSize(imageSize, quarterTurns)),
    val aspect: AspectPreset = AspectPreset.Free,
) {
    val orientedSize: ImageSize get() = orientedSize(imageSize, quarterTurns)

    /** [frame] cut to the aspect ratio. */
    val askedFrame: Rect get() = aspectRatio?.let { frame.centredWithRatio(it) } ?: frame

    /** The crop Apply records, in oriented image pixels. */
    val crop: Rect get() = fitCropToImage(askedFrame, orientedSize, straightenDegrees)

    /** Width over height that crop drags keep, or null for Free. */
    val aspectRatio: Float? get() = aspect.ratio(orientedSize, frame)

    /**
     * The transform Apply records. Both flips become a half turn, and a crop that keeps the whole unstraightened
     * image is null, so an Apply that changed nothing records nothing.
     */
    val transform: ImageTransform
        get() {
            val bothFlips = flipHorizontal && flipVertical
            val turns = (quarterTurns + if (bothFlips) 2 else 0).mod(4)
            val crop = crop.takeUnless { straightenDegrees == 0f && it.isWhole(orientedSize) }
            return ImageTransform(
                quarterTurns = turns,
                flipHorizontal = flipHorizontal && !bothFlips,
                flipVertical = flipVertical && !bothFlips,
                straightenDegrees = straightenDegrees + 0f,
                crop = crop,
                aspect = aspect,
            )
        }

    /** Turns the shown image 90 degrees clockwise. The frame turns with it. */
    fun turnedRight(): CropEdit {
        val h = orientedSize.height.toFloat()
        val f = turningFrame
        return copy(quarterTurns = (quarterTurns + 1).mod(4), frame = Rect(h - f.bottom, f.left, h - f.top, f.right))
    }

    /** Turns the shown image 90 degrees counterclockwise. */
    fun turnedLeft(): CropEdit {
        val w = orientedSize.width.toFloat()
        val f = turningFrame
        return copy(quarterTurns = (quarterTurns + 3).mod(4), frame = Rect(f.top, w - f.right, f.bottom, w - f.left))
    }

    /**
     * The frame a quarter turn carries. A square frame on a square image has no way of its own for a ratio to follow,
     * so it turns as cut, and a 4:3 cut lies portrait after the turn.
     */
    private val turningFrame: Rect
        get() = if (frame.width == frame.height && orientedSize.width == orientedSize.height) askedFrame else frame

    /**
     * Mirrors the shown image left to right. After an odd number of turns that is a vertical flip of the source, and
     * a mirror turns the straighten angle the other way.
     */
    fun flippedHorizontally(): CropEdit {
        val w = orientedSize.width.toFloat()
        val mirrored = Rect(w - frame.right, frame.top, w - frame.left, frame.bottom)
        return if (quarterTurns.mod(2) == 0) {
            copy(flipHorizontal = !flipHorizontal, straightenDegrees = -straightenDegrees + 0f, frame = mirrored)
        } else {
            copy(flipVertical = !flipVertical, straightenDegrees = -straightenDegrees + 0f, frame = mirrored)
        }
    }

    /** Mirrors the shown image top to bottom. */
    fun flippedVertically(): CropEdit {
        val h = orientedSize.height.toFloat()
        val mirrored = Rect(frame.left, h - frame.bottom, frame.right, h - frame.top)
        return if (quarterTurns.mod(2) == 0) {
            copy(flipVertical = !flipVertical, straightenDegrees = -straightenDegrees + 0f, frame = mirrored)
        } else {
            copy(flipHorizontal = !flipHorizontal, straightenDegrees = -straightenDegrees + 0f, frame = mirrored)
        }
    }

    /** Clamped to [ImageTransform.MAX_STRAIGHTEN_DEGREES] either way. A value that is not finite changes nothing. */
    fun straightened(degrees: Float): CropEdit {
        if (!degrees.isFinite()) return this
        val max = ImageTransform.MAX_STRAIGHTEN_DEGREES
        return copy(straightenDegrees = degrees.coerceIn(-max, max) + 0f)
    }

    /**
     * A ratio cuts the largest frame of it out of the middle of [frame], and Free keeps the frame as cut. A second tap on
     * the picked 4:3 or 16:9 turns the frame between landscape and portrait, as [turnedAspect] says.
     */
    fun withAspect(preset: AspectPreset): CropEdit =
        when {
            preset == aspect && preset.turns -> turnedAspect()
            preset == AspectPreset.Free -> copy(aspect = preset, frame = askedFrame)
            else -> copy(aspect = preset)
        }

    /**
     * The largest frame of the picked ratio lying the other way that fits in the image, about the frame's centre and
     * moved inside where it would cross an edge, so repeated taps never shrink the frame.
     */
    private fun turnedAspect(): CropEdit {
        val ratio = 1f / (aspectRatio ?: return this)
        val width = orientedSize.width.toFloat()
        val height = orientedSize.height.toFloat()
        val w = min(width, height * ratio)
        val h = min(height, width / ratio)
        val centre = askedFrame.center
        val left = max(min(centre.x - w / 2f, width - w), 0f)
        val top = max(min(centre.y - h / 2f, height - h), 0f)
        return copy(frame = Rect(left, top, left + w, top + h))
    }

    /** A crop drag ended on [rect]. A rect that is not finite or keeps no image changes nothing. */
    fun withFrame(rect: Rect): CropEdit = constrainedFrame(rect)?.let { copy(frame = it) } ?: this

    /**
     * What a drag to [rect] would crop, for drawing it live: kept inside the image, cut to the aspect ratio and fitted
     * inside the straightened image, the same as [withFrame] then [crop]. Null when [rect] keeps no image.
     */
    fun constrained(rect: Rect): Rect? = constrainedFrame(rect)?.let { copy(frame = it).crop }

    /** The image as opened: no turns, flips, straighten or crop. */
    fun reset(): CropEdit = CropEdit(imageSize)

    private fun constrainedFrame(rect: Rect): Rect? {
        if (!rect.left.isFinite() || !rect.top.isFinite() || !rect.right.isFinite() || !rect.bottom.isFinite()) return null
        val size = orientedSize
        val clamped =
            Rect(
                max(min(rect.left, rect.right), 0f),
                max(min(rect.top, rect.bottom), 0f),
                min(max(rect.left, rect.right), size.width.toFloat()),
                min(max(rect.top, rect.bottom), size.height.toFloat()),
            )
        if (clamped.width < MIN_CROP_SIZE || clamped.height < MIN_CROP_SIZE) return null
        val ratio = aspect.ratio(size, clamped) ?: return clamped
        return clamped.centredWithRatio(ratio)
    }

    companion object {
        /** Starts a session from the transform the document has now. */
        fun from(
            imageSize: ImageSize,
            transform: ImageTransform,
        ): CropEdit {
            val turns = transform.normalizedQuarterTurns
            return CropEdit(
                imageSize = imageSize,
                quarterTurns = turns,
                flipHorizontal = transform.flipHorizontal,
                flipVertical = transform.flipVertical,
                straightenDegrees = transform.straightenDegrees,
                frame = transform.crop ?: fullFrame(orientedSize(imageSize, turns)),
                aspect = transform.aspect,
            )
        }
    }
}

/** 4:3 and 16:9, which a second tap turns between landscape and portrait. */
private val AspectPreset.turns: Boolean get() = this == AspectPreset.FourThree || this == AspectPreset.SixteenNine

/** A crop is at least this many pixels each way. */
const val MIN_CROP_SIZE: Float = 1f

/**
 * Width over height for [this] preset. 4:3 and 16:9 lie the way [frame] lies, so a portrait crop gets 3:4, and a square
 * frame takes the way the image lies. Original is the image as shown after turns.
 */
fun AspectPreset.ratio(
    orientedSize: ImageSize,
    frame: Rect,
): Float? {
    val landscape =
        if (frame.width == frame.height) orientedSize.width >= orientedSize.height else frame.width > frame.height
    return when (this) {
        AspectPreset.Free -> null
        AspectPreset.Original -> orientedSize.width.toFloat() / orientedSize.height
        AspectPreset.Square -> 1f
        AspectPreset.FourThree -> if (landscape) 4f / 3f else 3f / 4f
        AspectPreset.SixteenNine -> if (landscape) 16f / 9f else 9f / 16f
    }
}

/**
 * Shrinks [rect] about its centre, keeping its shape, until every corner lies inside the oriented image of [size]
 * turned clockwise by [degrees] about its centre. When it does not fit, a centre less than [MIN_CROP_SIZE] inside the
 * turned image first moves to the nearest point that far inside, so a frame dragged into an empty corner stops at the
 * edge instead of jumping to the middle.
 */
fun fitCropToImage(
    rect: Rect,
    size: ImageSize,
    degrees: Float,
): Rect {
    val w = size.width.toDouble()
    val h = size.height.toDouble()
    val radians = -degrees * PI / 180.0
    val c = cos(radians)
    val s = sin(radians)
    val cx = w / 2.0
    val cy = h / 2.0

    // A point of the output frame mapped back into the oriented image, before straighten
    fun back(
        x: Double,
        y: Double,
    ): Pair<Double, Double> = (cx + x * c - y * s) to (cy + x * s + y * c)

    val halfW = rect.width / 2.0
    val halfH = rect.height / 2.0

    // How far the frame can grow about an unturned centre before a corner leaves the image
    fun scaleAt(
        ux: Double,
        uy: Double,
    ): Double {
        var scale = 1.0
        for ((dx, dy) in listOf(-halfW to -halfH, halfW to -halfH, halfW to halfH, -halfW to halfH)) {
            val vx = dx * c - dy * s
            val vy = dx * s + dy * c
            scale = min(scale, limit(ux, vx, w))
            scale = min(scale, limit(uy, vy, h))
        }
        return scale
    }

    var centreX = (rect.left + rect.right) / 2.0
    var centreY = (rect.top + rect.bottom) / 2.0
    var (ux, uy) = back(centreX - cx, centreY - cy)
    var scale = scaleAt(ux, uy)
    // A crop that already fits comes back unchanged, so reopening a straightened crop and applying records nothing
    if (scale >= 1.0 - FIT_TOLERANCE) return rect
    // The inset keeps the shrunk crop's minimum size inside the image. An image too small for it keeps its centre.
    val inset = MIN_CROP_SIZE.toDouble()
    if (ux !in inset..w - inset || uy !in inset..h - inset) {
        ux = if (w > 2 * inset) ux.coerceIn(inset, w - inset) else cx
        uy = if (h > 2 * inset) uy.coerceIn(inset, h - inset) else cy
        // Rotation keeps distances, so the nearest point in the unturned image is the nearest in the turned one
        val dx = ux - cx
        val dy = uy - cy
        centreX = cx + dx * c + dy * s
        centreY = cy - dx * s + dy * c
        scale = scaleAt(ux, uy)
    }
    val fitW = max(halfW * scale, MIN_CROP_SIZE / 2.0)
    val fitH = max(halfH * scale, MIN_CROP_SIZE / 2.0)
    return Rect((centreX - fitW).toFloat(), (centreY - fitH).toFloat(), (centreX + fitW).toFloat(), (centreY + fitH).toFloat())
}

/** The largest scale of [v] from [u] that stays within 0 to [extent]. */
private fun limit(
    u: Double,
    v: Double,
    extent: Double,
): Double =
    when {
        v > EPSILON -> (extent - u) / v
        v < -EPSILON -> -u / v
        else -> 1.0
    }.coerceAtLeast(0.0)

private fun orientedSize(
    imageSize: ImageSize,
    quarterTurns: Int,
): ImageSize = if (quarterTurns.mod(2) == 0) imageSize else ImageSize(imageSize.height, imageSize.width)

private fun fullFrame(size: ImageSize): Rect = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())

private fun Rect.isWhole(size: ImageSize): Boolean =
    abs(left) < WHOLE_TOLERANCE &&
        abs(top) < WHOLE_TOLERANCE &&
        abs(right - size.width) < WHOLE_TOLERANCE &&
        abs(bottom - size.height) < WHOLE_TOLERANCE

/** The largest rect of [ratio] centred in this one. A rect already of that ratio comes back unchanged. */
private fun Rect.centredWithRatio(ratio: Float): Rect {
    val w: Float
    val h: Float
    if (width / height > ratio) {
        h = height
        w = height * ratio
    } else {
        w = width
        h = width / ratio
    }
    if (abs(w - width) < CUT_TOLERANCE && abs(h - height) < CUT_TOLERANCE) return this
    val centre = center
    return Rect(centre.x - w / 2f, centre.y - h / 2f, centre.x + w / 2f, centre.y + h / 2f)
}

private const val EPSILON = 1e-9

/** A stored crop cut to a ratio before reads back a few float steps off it, in pixels, which is no new cut. */
private const val CUT_TOLERANCE = 1e-2f

/** Float rounding of a stored crop that was fitted before can ask for a shrink this small, which is no shrink. */
private const val FIT_TOLERANCE = 1e-4

/** Float noise from the turn and flip arithmetic is far below a pixel. */
private const val WHOLE_TOLERANCE = 1e-3f
