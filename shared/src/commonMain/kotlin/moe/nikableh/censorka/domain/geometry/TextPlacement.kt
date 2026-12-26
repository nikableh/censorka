package moe.nikableh.censorka.domain.geometry

import moe.nikableh.censorka.domain.document.Document
import moe.nikableh.censorka.domain.document.LayerShape
import moe.nikableh.censorka.domain.document.RegionPrimitive
import moe.nikableh.censorka.domain.document.TextAlignment
import moe.nikableh.censorka.domain.document.TextLook
import kotlin.math.abs

/** The box a text's words fill with their padding, in sizes, so it holds for every size. */
data class TextBox(
    val width: Float,
    val height: Float,
)

/** The box of this text as its font set it, before any stretch. */
val LayerShape.Text.box: TextBox get() = TextBox(frame.width / (size * stretch), frame.height / size)

/** [words] with their box round [middle], upright and the right way round in the image as it is shown. */
fun Document.placedText(
    words: String,
    look: TextLook,
    size: Float,
    box: TextBox,
    middle: Point,
): LayerShape.Text =
    LayerShape.Text(
        words = words,
        look = look,
        size = size,
        frame = RegionPrimitive.Rectangle(middle, box.width * size, box.height * size, uprightDegrees()),
        flipped = showsMirrored(),
    )

/** This text with other [words], whose first line and aligned edge stay where they are. */
fun LayerShape.Text.retyped(
    words: String,
    box: TextBox,
): LayerShape.Text {
    val width = box.width * size * stretch
    val height = box.height * size
    val across =
        when (look.alignment) {
            TextAlignment.Left -> (width - frame.width) / 2
            TextAlignment.Centre -> 0f
            TextAlignment.Right -> (frame.width - width) / 2
        }
    val down = (height - frame.height) / 2
    val shift = Point(across, if (flipped) -down else down).turned(frame.rotationDegrees)
    return copy(words = words, frame = frame.copy(center = frame.center + shift, width = width, height = height))
}

/** This text in another [look] and [size], about the middle of its box. */
fun LayerShape.Text.restyled(
    look: TextLook,
    size: Float,
    box: TextBox,
): LayerShape.Text = copy(look = look, size = size, frame = frame.copy(width = box.width * size * stretch, height = box.height * size))

/** The angle in source pixels that is level in the image as shown, a whole quarter turn when it is next to one. */
internal fun Document.uprightDegrees(): Float {
    val degrees = SnapFrame.shown(imageSize, transform).degrees
    val turned = quarterTurns(degrees) * QUARTER
    return if (abs(degrees - turned) < STRAIGHT) turned else degrees
}

internal fun Document.showsMirrored(): Boolean = transform.flipHorizontal != transform.flipVertical
