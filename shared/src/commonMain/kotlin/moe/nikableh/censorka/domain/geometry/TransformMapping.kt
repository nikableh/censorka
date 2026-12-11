package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.ImageTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** [ImageTransform.quarterTurns] reduced to 0, 1, 2 or 3. */
val ImageTransform.normalizedQuarterTurns: Int get() = quarterTurns.mod(4)

/** The image size after flips and quarter turns, before straighten and crop. */
fun orientedSize(
    imageSize: ImageSize,
    transform: ImageTransform,
): ImageSize = if (transform.normalizedQuarterTurns % 2 == 0) imageSize else ImageSize(imageSize.height, imageSize.width)

/** The crop size rounded to whole pixels and at least 1, or the oriented size when there is no crop. */
fun outputSize(
    imageSize: ImageSize,
    transform: ImageTransform,
): ImageSize {
    val crop = transform.crop ?: return orientedSize(imageSize, transform)
    return ImageSize(crop.width.roundToInt().coerceAtLeast(1), crop.height.roundToInt().coerceAtLeast(1))
}

/** Maps a point in source pixels to output pixels, where (0, 0) is the top left of the crop. */
fun sourceToOutput(
    point: Point,
    imageSize: ImageSize,
    transform: ImageTransform,
): Point {
    val w = imageSize.width.toDouble()
    val h = imageSize.height.toDouble()
    var x = if (transform.flipHorizontal) w - point.x else point.x.toDouble()
    var y = if (transform.flipVertical) h - point.y else point.y.toDouble()
    when (transform.normalizedQuarterTurns) {
        1 -> {
            x = (h - y).also { y = x }
        }

        2 -> {
            x = w - x
            y = h - y
        }

        3 -> {
            x = y.also { y = w - x }
        }
    }
    val oriented = orientedSize(imageSize, transform)
    val (sx, sy) = rotateAboutCentre(x, y, oriented, transform.straightenDegrees.toDouble())
    val crop = transform.crop
    return Point((sx - (crop?.left ?: 0f)).toFloat(), (sy - (crop?.top ?: 0f)).toFloat())
}

/** The exact inverse of [sourceToOutput]. */
fun outputToSource(
    point: Point,
    imageSize: ImageSize,
    transform: ImageTransform,
): Point {
    val w = imageSize.width.toDouble()
    val h = imageSize.height.toDouble()
    val crop = transform.crop
    val oriented = orientedSize(imageSize, transform)
    var (x, y) =
        rotateAboutCentre(
            point.x.toDouble() + (crop?.left ?: 0f),
            point.y.toDouble() + (crop?.top ?: 0f),
            oriented,
            -transform.straightenDegrees.toDouble(),
        )
    when (transform.normalizedQuarterTurns) {
        1 -> {
            x = y.also { y = h - x }
        }

        2 -> {
            x = w - x
            y = h - y
        }

        3 -> {
            x = (w - y).also { y = x }
        }
    }
    if (transform.flipHorizontal) x = w - x
    if (transform.flipVertical) y = h - y
    return Point(x.toFloat(), y.toFloat())
}

/** Positive degrees turn clockwise on screen, because y points down. */
private fun rotateAboutCentre(
    x: Double,
    y: Double,
    size: ImageSize,
    degrees: Double,
): Pair<Double, Double> {
    if (degrees == 0.0) return x to y
    val cx = size.width / 2.0
    val cy = size.height / 2.0
    val radians = degrees * PI / 180.0
    val c = cos(radians)
    val s = sin(radians)
    val dx = x - cx
    val dy = y - cy
    return (cx + dx * c - dy * s) to (cy + dx * s + dy * c)
}
