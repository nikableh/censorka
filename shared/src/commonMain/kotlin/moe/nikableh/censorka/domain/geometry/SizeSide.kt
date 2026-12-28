package moe.nikableh.censorka.domain.geometry

/** One of the two numbers of a size. */
enum class SizeSide {
    Width,
    Height,
    ;

    val other: SizeSide get() = if (this == Width) Height else Width
}

fun ImageSize.side(side: SizeSide): Int = if (side == SizeSide.Width) width else height

/** A size with [value] on [side] and [other] on the other one. */
fun sizeOf(
    side: SizeSide,
    value: Int,
    other: Int,
): ImageSize = if (side == SizeSide.Width) ImageSize(value, other) else ImageSize(other, value)

/** The size with [value] on [side] whose other side is the whole pixel nearest to [ratio], width over height. */
fun sizeOfRatio(
    side: SizeSide,
    value: Int,
    ratio: Float,
): ImageSize {
    val other = nearestPixel(if (side == SizeSide.Width) value.toDouble() / ratio else value.toDouble() * ratio)
    return sizeOf(side, value, other.coerceAtLeast(1))
}
