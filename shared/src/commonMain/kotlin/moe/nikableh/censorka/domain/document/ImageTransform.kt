package moe.nikableh.censorka.domain.document

import moe.nikableh.censorka.domain.geometry.Rect

enum class AspectPreset {
    Free,
    Original,
    Square,
    FourThree,
    SixteenNine,
}

/** How a preset reads on its chip and in history. 4:3 and 16:9 read 3:4 and 9:16 on a frame that lies portrait. */
enum class AspectLabel {
    Free,
    Original,
    Square,
    FourThree,
    ThreeFour,
    SixteenNine,
    NineSixteen,
}

/** The label of this preset for a crop [frame]. Without a frame, 4:3 and 16:9 read landscape, as before a pick. */
fun AspectPreset.label(frame: Rect?): AspectLabel = label(portrait = frame != null && frame.height > frame.width)

/** The label of this preset lying [portrait] or landscape. Only 4:3 and 16:9 read differently. */
fun AspectPreset.label(portrait: Boolean): AspectLabel =
    when (this) {
        AspectPreset.Free -> AspectLabel.Free
        AspectPreset.Original -> AspectLabel.Original
        AspectPreset.Square -> AspectLabel.Square
        AspectPreset.FourThree -> if (portrait) AspectLabel.ThreeFour else AspectLabel.FourThree
        AspectPreset.SixteenNine -> if (portrait) AspectLabel.NineSixteen else AspectLabel.SixteenNine
    }

/**
 * Crop, straighten, quarter turns and flips. Layers keep source coordinates and this is applied at render, so the
 * layers move with the image.
 *
 * The steps run in this order:
 * 1. Flip the source about its centre, horizontally then vertically
 * 2. Turn it clockwise [quarterTurns] times. The result is the oriented image, with its origin at its top left
 * 3. Rotate the oriented image clockwise by [straightenDegrees] about its centre
 * 4. Cut out [crop], an axis-aligned rectangle in oriented image pixels. Null keeps the whole oriented image
 *
 * [aspect] is the preset the crop was made with, kept so history can name it.
 */
data class ImageTransform(
    val quarterTurns: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val straightenDegrees: Float = 0f,
    val crop: Rect? = null,
    val aspect: AspectPreset = AspectPreset.Free,
) {
    val isIdentity: Boolean
        get() = quarterTurns == 0 && !flipHorizontal && !flipVertical && straightenDegrees == 0f && crop == null

    companion object {
        const val MAX_STRAIGHTEN_DEGREES: Float = 45f
    }
}
