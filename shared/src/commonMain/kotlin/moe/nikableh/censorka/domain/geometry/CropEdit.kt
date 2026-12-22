package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.AspectPreset
import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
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
 *
 * All three lie on whole pixels, so an exported pixel at 0 degrees is one source pixel and none of a pixel cut away. A
 * ratio may then be off by under a pixel.
 *
 * With [corners] the image is the flat page they mark in the photo of [photoSize], and all of the above is about that.
 */
data class CropEdit(
    val photoSize: ImageSize,
    val corners: PageCorners? = null,
    val quarterTurns: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val straightenDegrees: Float = 0f,
    val frame: Rect = fullFrame(orientedSize(corners?.flatSize(photoSize) ?: photoSize, quarterTurns)),
    val aspect: AspectPreset = AspectPreset.Free,
) {
    val imageSize: ImageSize get() = corners?.flatSize(photoSize) ?: photoSize

    val orientedSize: ImageSize get() = orientedSize(imageSize, quarterTurns)

    /** [frame] cut to the aspect ratio. */
    val askedFrame: Rect get() = aspectRatio?.let(::cutTo) ?: frame

    /** The crop Apply records, in oriented image pixels. */
    val crop: Rect
        get() {
            val asked = askedFrame
            if (asked.liesInside(orientedSize, straightenDegrees)) return asked
            val fitted = fitCropToImage(asked, orientedSize, straightenDegrees)
            val inside = fitted.pixelsInside() ?: return pixelAt(fitted.center, orientedSize, straightenDegrees)
            return aspectRatio?.let { inside.cutTo(it) } ?: inside
        }

    private fun cutTo(ratio: Float): Rect = frame.cutTo(ratio)

    /** An odd pixel left over stays on the same side of the source through turns and flips. */
    private fun Rect.cutTo(ratio: Float): Rect {
        val turns = quarterTurns.mod(4)
        val sidesSwapped = turns % 2 == 1
        val againstX = (if (sidesSwapped) flipVertical else flipHorizontal) != (turns == 1 || turns == 2)
        val againstY = (if (sidesSwapped) flipHorizontal else flipVertical) != (turns == 2 || turns == 3)
        return centredWithRatio(ratio, againstX, againstY)
    }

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
            val crop = crop.takeUnless { straightenDegrees == 0f && it == fullFrame(orientedSize) }
            return ImageTransform(
                quarterTurns = turns,
                flipHorizontal = flipHorizontal && !bothFlips,
                flipVertical = flipVertical && !bothFlips,
                straightenDegrees = straightenDegrees + 0f,
                crop = crop,
                aspect = aspect,
            )
        }

    /** The size of the file an export after Apply writes. */
    val outputSize: ImageSize get() = outputSize(imageSize, transform)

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
        val size = orientedSize
        val (w, h) = largestOfRatio(size.width, size.height, ratio)
        val centre = askedFrame.center
        val left = startAbout(centre.x.toDouble(), w).coerceIn(0, size.width - w)
        val top = startAbout(centre.y.toDouble(), h).coerceIn(0, size.height - h)
        return copy(frame = wholeRect(left, top, w, h))
    }

    /**
     * The session after a finger holding [grab] moved by [delta] in oriented image pixels, as [dragCrop] says, from the
     * [crop] as shown. The live drawing and the lift both use it. A delta that is not finite changes nothing.
     */
    fun dragged(
        grab: CropGrab,
        delta: Point,
    ): CropEdit {
        if (!delta.x.isFinite() || !delta.y.isFinite()) return this
        return dragCrop(crop, grab, delta, orientedSize, straightenDegrees, aspect)?.let { copy(frame = it) } ?: this
    }

    /**
     * The session on the page that [page] marks in the photo. Another page has nothing of the old angle and frame, but lies
     * the same way up. The photo's own corners leave it as opened.
     */
    fun withCorners(page: PageCorners): CropEdit {
        val corners = page.takeUnless { it == PageCorners.whole(photoSize) }
        return if (corners == this.corners) this else CropEdit(photoSize, corners, quarterTurns, flipHorizontal, flipVertical)
    }

    /** The whole photo the same way up, with no page, angle or crop. */
    fun wholePhoto(): CropEdit = CropEdit(photoSize, null, quarterTurns, flipHorizontal, flipVertical)

    /** The photo as opened: no corners, turns, flips, straighten or crop. */
    fun reset(): CropEdit = CropEdit(photoSize)

    companion object {
        /** Starts a session from the corners and the transform [document] has now. */
        fun from(document: Document): CropEdit {
            val transform = document.transform
            val turns = transform.normalizedQuarterTurns
            return CropEdit(
                photoSize = document.photoSize,
                corners = document.corners,
                quarterTurns = turns,
                flipHorizontal = transform.flipHorizontal,
                flipVertical = transform.flipVertical,
                straightenDegrees = transform.straightenDegrees,
                frame = transform.crop?.pixelsInside() ?: fullFrame(orientedSize(document.imageSize, turns)),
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
 * turned image first moves to the nearest point that far inside, so a frame that straightening leaves in an empty corner
 * stays at the edge instead of jumping to the middle.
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

    // The corners from the frame's centre, in the image before straighten
    val turnedCorners =
        listOf(-halfW to -halfH, halfW to -halfH, halfW to halfH, -halfW to halfH)
            .map { (dx, dy) -> (dx * c - dy * s) to (dx * s + dy * c) }

    // How far the frame can grow about an unturned centre before a corner leaves the image
    fun scaleAt(
        ux: Double,
        uy: Double,
    ): Double {
        var scale = 1.0
        for ((vx, vy) in turnedCorners) {
            scale = min(scale, limit(ux, vx, w))
            scale = min(scale, limit(uy, vy, h))
        }
        return scale
    }

    var centreX = (rect.left + rect.right) / 2.0
    var centreY = (rect.top + rect.bottom) / 2.0
    var (ux, uy) = back(centreX - cx, centreY - cy)
    var scale = scaleAt(ux, uy)
    if (scale >= 1.0) return rect
    // The inset keeps a crop of the minimum size inside the image. An image too small for it keeps its centre.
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
    val fitW = halfW * scale
    val fitH = halfH * scale
    return Rect((centreX - fitW).toFloat(), (centreY - fitH).toFloat(), (centreX + fitW).toFloat(), (centreY + fitH).toFloat())
}

/** Whether every corner of this frame lies in the oriented image of [size] turned clockwise by [degrees] about its centre. */
private fun Rect.liesInside(
    size: ImageSize,
    degrees: Float,
): Boolean = imageEdges(size, degrees).hold(this)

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

internal fun orientedSize(
    imageSize: ImageSize,
    quarterTurns: Int,
): ImageSize = if (quarterTurns.mod(2) == 0) imageSize else ImageSize(imageSize.height, imageSize.width)

private fun fullFrame(size: ImageSize): Rect = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())

/**
 * The pixel nearest to [point] that lies whole inside the oriented image of [size] turned by [degrees], looking towards
 * the image's middle, for a frame too small to hold one after straighten. A turned image a pixel or two across may hold
 * none, and then the one in its middle has to do, with an empty corner.
 */
private fun pixelAt(
    point: Point,
    size: ImageSize,
    degrees: Float,
): Rect {
    val middle = Point(size.width / 2f, size.height / 2f)
    val steps = max(1, ceil(max(abs(middle.x - point.x), abs(middle.y - point.y))).toInt())
    for (step in 0..steps) {
        val at = point + (middle - point) * (step / steps.toFloat())
        for (left in listOf(floor(at.x).toInt(), floor(at.x).toInt() - 1)) {
            for (top in listOf(floor(at.y).toInt(), floor(at.y).toInt() - 1)) {
                val pixel = wholeRect(left, top, 1, 1)
                if (pixel.liesInside(size, degrees)) return pixel
            }
        }
    }
    return wholeRect((size.width - 1) / 2, (size.height - 1) / 2, 1, 1)
}

private const val EPSILON = 1e-9

/** Pixels. A frame resting on an edge reads back a few float steps past it, and must still count as inside. */
internal const val EDGE_SLACK = 2e-3
