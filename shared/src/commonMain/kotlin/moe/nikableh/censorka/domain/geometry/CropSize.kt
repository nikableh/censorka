package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.AspectPreset

/** One of the two numbers of a crop's size. */
enum class CropSide {
    Width,
    Height,
    ;

    val other: CropSide get() = if (this == Width) Height else Width
}

fun ImageSize.side(side: CropSide): Int = if (side == CropSide.Width) width else height

/** A size with [value] on [side] and [other] on the other one. */
fun sizeOf(
    side: CropSide,
    value: Int,
    other: Int,
): ImageSize = if (side == CropSide.Width) ImageSize(value, other) else ImageSize(other, value)

/** The size with [value] on [side] whose other side is the whole pixel nearest to [ratio], width over height. */
fun sizeOfRatio(
    side: CropSide,
    value: Int,
    ratio: Float,
): ImageSize {
    val other = nearestPixel(if (side == CropSide.Width) value.toDouble() / ratio else value.toDouble() * ratio)
    return sizeOf(side, value, other.coerceAtLeast(1))
}

/**
 * Width over height that keeps the shape of [size]: the picked ratio where the size has it, so rounding to whole pixels
 * never drifts away from 4:3, and the size's own ratio elsewhere.
 */
fun CropEdit.ratioOf(size: ImageSize): Float {
    val frame = wholeRect(0, 0, size.width, size.height)
    return aspect.ratio(orientedSize, frame)?.takeIf(frame::hasRatio) ?: (size.width.toFloat() / size.height)
}

/** Whether a frame of [size] fits in the image as straightened, somewhere on its whole pixels. */
fun CropEdit.fits(size: ImageSize): Boolean = middleFrame(size) != null

/**
 * The most pixels [side] can have, and 1 at least. With a [ratio] the other side follows it, and without one the other
 * side is [other].
 */
fun CropEdit.largest(
    side: CropSide,
    other: Int,
    ratio: Float?,
): Int {
    // A smaller frame lies inside a larger one, so the sizes that fit have one end
    var fitting = 1
    var tooLarge = orientedSize.side(side) + 1
    while (tooLarge - fitting > 1) {
        val value = (fitting + tooLarge) / 2
        val size = if (ratio == null) sizeOf(side, value, other) else sizeOfRatio(side, value, ratio)
        if (fits(size)) fitting = value else tooLarge = value
    }
    return fitting
}

/**
 * The session with a crop of exactly [size] about the middle of the [CropEdit.crop] as shown, moved inside where it would
 * cross an edge. A size that the picked ratio does not have picks Free. A size that does not fit changes nothing, and
 * neither does the one the crop has.
 */
fun CropEdit.sized(size: ImageSize): CropEdit {
    val middle = middleFrame(size) ?: return this
    if (size == outputSize) return this
    val centre = crop.center
    val left = startAbout(centre.x.toDouble(), size.width)
    val top = startAbout(centre.y.toDouble(), size.height)
    val wanted = wholeRect(left, top, size.width, size.height)
    val sized = copy(frame = movedInside(wanted, orientedSize, straightenDegrees) ?: middle)
    val ratio = sized.aspectRatio
    return if (ratio == null || sized.frame.hasRatio(ratio)) sized else sized.copy(aspect = AspectPreset.Free)
}

/**
 * A frame of [size] in the middle of the image, where it has the most room, or null when it does not fit there. An odd
 * pixel left over may go to either side, since a turned image can have room on one of them alone.
 */
private fun CropEdit.middleFrame(size: ImageSize): Rect? {
    val spareX = orientedSize.width - size.width
    val spareY = orientedSize.height - size.height
    if (spareX < 0 || spareY < 0) return null
    val edges = imageEdges(orientedSize, straightenDegrees)
    return setOf(spareX / 2, (spareX + 1) / 2)
        .flatMap { left -> setOf(spareY / 2, (spareY + 1) / 2).map { top -> wholeRect(left, top, size.width, size.height) } }
        .firstOrNull(edges::hold)
}
