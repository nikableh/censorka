package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.ImageId
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * The image [id] over the middle of the photo as it is shown, upright and the right way round there. One pixel of it lies
 * on one of the photo, so an image of the photo's size covers it exactly and a larger one reaches past its edges.
 */
fun Document.placedImage(
    id: ImageId,
    size: ImageSize,
): LayerShape.Image {
    val shown = outputSize(imageSize, transform)
    val middle = outputToSource(Point(shown.width / 2f, shown.height / 2f), imageSize, transform)
    val degrees = uprightDegrees()
    val straight = degrees % QUARTER == 0f
    val sideways = quarterTurns(degrees) % 2 != 0
    return LayerShape.Image(
        id = id,
        size = size,
        frame =
            RegionPrimitive.Rectangle(
                center =
                    if (straight) {
                        Point(
                            onPixels(middle.x, if (sideways) size.height else size.width),
                            onPixels(middle.y, if (sideways) size.width else size.height),
                        )
                    } else {
                        middle
                    },
                width = size.width.toFloat(),
                height = size.height.toFloat(),
                rotationDegrees = degrees,
            ),
        flipped = showsMirrored(),
    )
}

/** [middle] moved less than a pixel, so that [length] pixels around it lie on whole ones and none of them blurs. */
private fun onPixels(
    middle: Float,
    length: Int,
): Float = round(middle - length / 2f) + length / 2f

internal fun quarterTurns(degrees: Float): Int = (degrees / QUARTER).roundToInt()

internal const val QUARTER = 90f
internal const val STRAIGHT = 1e-3f
